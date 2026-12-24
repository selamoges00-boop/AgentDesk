"""AgentDesk starter API. Configure a real OTP/email provider before production."""
from __future__ import annotations
import os
import smtplib
from email.message import EmailMessage
from datetime import datetime, timedelta, timezone
from typing import Optional

import jwt
from argon2 import PasswordHasher
from argon2.exceptions import VerifyMismatchError
from fastapi import Depends, FastAPI, HTTPException, Query, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from pydantic import BaseModel, EmailStr, Field
from sqlalchemy import Boolean, DateTime, ForeignKey, Integer, String, Text, create_engine, or_
from sqlalchemy.orm import DeclarativeBase, Mapped, Session, mapped_column, sessionmaker

DATABASE_URL = os.getenv("DATABASE_URL", "sqlite:///./agentdesk.db")
# Render may provide postgres:// or postgresql://. Use psycopg 3 explicitly.
if DATABASE_URL.startswith("postgres://"):
    DATABASE_URL = DATABASE_URL.replace("postgres://", "postgresql+psycopg://", 1)
elif DATABASE_URL.startswith("postgresql://"):
    DATABASE_URL = DATABASE_URL.replace("postgresql://", "postgresql+psycopg://", 1)
JWT_SECRET = os.getenv("AGENTDESK_JWT_SECRET", "")
JWT_ISSUER = "agentdesk"
TOKEN_MINUTES = int(os.getenv("ACCESS_TOKEN_MINUTES", "15"))
if not JWT_SECRET and os.getenv("ENVIRONMENT", "development") == "production":
    raise RuntimeError("AGENTDESK_JWT_SECRET must be set in production")
if not JWT_SECRET:
    JWT_SECRET = "local-development-only-change-this-secret"

engine = create_engine(DATABASE_URL, connect_args={"check_same_thread": False} if DATABASE_URL.startswith("sqlite") else {})
SessionLocal = sessionmaker(bind=engine, autoflush=False, expire_on_commit=False)
ph = PasswordHasher()
bearer = HTTPBearer(auto_error=False)
app = FastAPI(title="AgentDesk API", version="0.1.0")

class Base(DeclarativeBase): pass

class Account(Base):
    __tablename__ = "accounts"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    username: Mapped[str] = mapped_column(String(80), unique=True, index=True)
    phone: Mapped[str] = mapped_column(String(32), unique=True, index=True)
    email: Mapped[str] = mapped_column(String(255), unique=True, index=True)
    password_hash: Mapped[str] = mapped_column(String(255))
    role: Mapped[str] = mapped_column(String(16), default="AGENT")
    state: Mapped[str] = mapped_column(String(24), default="PENDING")
    phone_verified: Mapped[bool] = mapped_column(Boolean, default=False)
    email_verified: Mapped[bool] = mapped_column(Boolean, default=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=lambda: datetime.now(timezone.utc))
    approved_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)
    last_login_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), nullable=True)

class Audit(Base):
    __tablename__ = "audit_events"
    id: Mapped[int] = mapped_column(Integer, primary_key=True)
    actor_id: Mapped[Optional[int]] = mapped_column(ForeignKey("accounts.id"), nullable=True)
    target_id: Mapped[Optional[int]] = mapped_column(Integer, nullable=True)
    action: Mapped[str] = mapped_column(String(64))
    detail: Mapped[str] = mapped_column(Text, default="")
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=lambda: datetime.now(timezone.utc))

Base.metadata.create_all(engine)

def db_session():
    db = SessionLocal()
    try: yield db
    finally: db.close()

class RegisterIn(BaseModel):
    username: str = Field(min_length=3, max_length=80)
    phone: str = Field(min_length=7, max_length=32)
    email: EmailStr
    password: str = Field(min_length=10, max_length=128)

class LoginIn(BaseModel):
    username: str
    password: str

class AgentOut(BaseModel):
    id: int; username: str; phone: str; email: EmailStr; state: str
    phone_verified: bool; email_verified: bool
    created_at: datetime; approved_at: Optional[datetime]; last_login_at: Optional[datetime]
    model_config = {"from_attributes": True}

class StateChange(BaseModel): reason: str = Field(default="", max_length=500)

class ContactChange(BaseModel):
    phone: Optional[str] = Field(default=None, min_length=7, max_length=32)
    email: Optional[EmailStr] = None

class TokenOut(BaseModel): access_token: str; token_type: str = "bearer"; expires_in: int

def audit(db: Session, actor: Optional[int], target: Optional[int], action: str, detail: str = ""):
    db.add(Audit(actor_id=actor, target_id=target, action=action, detail=detail[:500]))

def issue_token(account: Account) -> str:
    now = datetime.now(timezone.utc)
    return jwt.encode({"sub": str(account.id), "role": account.role, "iss": JWT_ISSUER,
                       "iat": now, "exp": now + timedelta(minutes=TOKEN_MINUTES)}, JWT_SECRET, algorithm="HS256")
def send_verification_email(account: Account):
    now = datetime.now(timezone.utc)

    token = jwt.encode(
        {
            "sub": str(account.id),
            "purpose": "email_verification",
            "iss": JWT_ISSUER,
            "iat": now,
            "exp": now + timedelta(hours=24)
        },
        JWT_SECRET,
        algorithm="HS256"
    )

    verification_url = (
        "https://agentdesk-api-og6t.onrender.com"
        "/v1/auth/verify-email?token=" + token
    )

    message = EmailMessage()
    message["Subject"] = "Verify your AgentDesk email"
    message["From"] = os.getenv("SMTP_USER")
    message["To"] = account.email
    message.set_content(
        "Welcome to AgentDesk!\n\n"
        "Click this link to verify your email:\n"
        f"{verification_url}\n\n"
        "This link expires in 24 hours."
    )

    with smtplib.SMTP(
        os.getenv("SMTP_HOST"),
        int(os.getenv("SMTP_PORT", "587"))
    ) as server:
        server.starttls()
        server.login(
            os.getenv("SMTP_USER"),
            os.getenv("SMTP_PASSWORD").replace(" ", "")
        )
        server.send_message(message)
@app.get("/v1/auth/verify-email")
def verify_email(token: str, db: Session = Depends(db_session)):
    try:
        payload = jwt.decode(
            token,
            JWT_SECRET,
            algorithms=["HS256"],
            issuer=JWT_ISSUER
        )

        if payload.get("purpose") != "email_verification":
            raise HTTPException(400, "Invalid verification link")

        account_id = int(payload["sub"])

    except jwt.ExpiredSignatureError:
        raise HTTPException(400, "Verification link has expired")
    except (jwt.PyJWTError, ValueError, KeyError):
        raise HTTPException(400, "Invalid verification link")

    account = db.get(Account, account_id)

    if not account:
        raise HTTPException(404, "Account not found")

    if account.email_verified:
        return {"message": "Email already verified"}

    account.email_verified = True
    audit(db, None, account.id, "EMAIL_VERIFIED", "Email confirmed")
    db.commit()

    return {"message": "Email successfully verified. Await administrator approval."}
def current_account(creds: HTTPAuthorizationCredentials = Depends(bearer), db: Session = Depends(db_session)) -> Account:
    if not creds: raise HTTPException(401, "Authentication required")
    try: payload = jwt.decode(creds.credentials, JWT_SECRET, algorithms=["HS256"], issuer=JWT_ISSUER)
    except jwt.PyJWTError: raise HTTPException(401, "Invalid or expired session")
    account = db.get(Account, int(payload["sub"]))
    if not account or account.state != "APPROVED": raise HTTPException(401, "Account is not active")
    return account

def admin_account(account: Account = Depends(current_account)) -> Account:
    if account.role != "ADMIN": raise HTTPException(403, "Administrator access required")
    return account

@app.get("/health")
def health(): return {"status": "ok", "service": "agentdesk-api"}


@app.post("/v1/auth/register")
def register(body: RegisterIn, db: Session = Depends(db_session)):
    username = body.username.strip()
    phone = body.phone.strip()
    email = str(body.email).strip().lower()

    if db.query(Account).filter(
        or_(
            Account.username.ilike(username),
            Account.phone == phone,
            Account.email == email
        )
    ).first():
        raise HTTPException(
            409,
            "Username, phone number, or email is already registered"
        )

    row = Account(
        username=username,
        phone=phone,
        email=email,
        password_hash=ph.hash(body.password),
        role="AGENT",
        state="PENDING",
        phone_verified=False,
        email_verified=False
    )

    db.add(row)
    db.commit()
    db.refresh(row)

    audit(db, None, row.id, "AGENT_REGISTERED", "Awaiting email verification")
    db.commit()

    try:
        send_verification_email(row)
        message = "Registration received. Check your email to verify your account. Administrator approval is also required."
    except Exception:
        message = "Registration received, but the verification email could not be sent. Please contact the administrator."

    return {
        "agent_id": row.id,
        "state": row.state,
        "message": message
    }

@app.post("/v1/auth/login", response_model=TokenOut)
def login(body: LoginIn, db: Session = Depends(db_session)):
    row = db.query(Account).filter(Account.username.ilike(body.username.strip())).first()
    if not row:
        raise HTTPException(401, "Invalid username or password")
    try: ph.verify(row.password_hash, body.password)
    except VerifyMismatchError: raise HTTPException(401, "Invalid username or password")
    if row.role == "AGENT" and not row.email_verified:
        raise HTTPException(403, "Verify your email before administrator approval")
    if row.state != "APPROVED": raise HTTPException(403, f"Account is {row.state.lower()}")
    row.last_login_at = datetime.now(timezone.utc); audit(db, row.id, row.id, "LOGIN"); db.commit()
    return TokenOut(access_token=issue_token(row), expires_in=TOKEN_MINUTES * 60)

@app.get("/v1/me", response_model=AgentOut)
def me(account: Account = Depends(current_account)): return account

@app.get("/v1/admin/agents", response_model=list[AgentOut])
def list_agents(status_filter: Optional[str] = Query(default=None, alias="status"),
                search: Optional[str] = None, offset: int = 0, limit: int = Query(default=30, ge=1, le=100),
                admin: Account = Depends(admin_account), db: Session = Depends(db_session)):
    q = db.query(Account).filter(Account.role == "AGENT")
    if status_filter: q = q.filter(Account.state == status_filter.upper())
    if search:
        term = f"%{search.strip()}%"
        q = q.filter(or_(Account.username.ilike(term), Account.phone.ilike(term), Account.email.ilike(term)))
    audit(db, admin.id, None, "ADMIN_AGENT_DIRECTORY_VIEWED"); db.commit()
    return q.order_by(Account.created_at.desc()).offset(offset).limit(limit).all()

@app.get("/v1/admin/agents/{agent_id}", response_model=AgentOut)
def agent_detail(agent_id: int, admin: Account = Depends(admin_account), db: Session = Depends(db_session)):
    row = db.get(Account, agent_id)
    if not row or row.role != "AGENT": raise HTTPException(404, "Agent not found")
    audit(db, admin.id, row.id, "ADMIN_AGENT_DETAIL_VIEWED"); db.commit()
    return row

@app.get("/v1/admin/agents/{agent_id}/activity")
def agent_activity(agent_id: int, offset: int = 0, limit: int = Query(default=50, ge=1, le=100),
                   admin: Account = Depends(admin_account), db: Session = Depends(db_session)):
    if not db.get(Account, agent_id): raise HTTPException(404, "Agent not found")
    events = db.query(Audit).filter(Audit.target_id == agent_id).order_by(Audit.created_at.desc()).offset(offset).limit(limit).all()
    audit(db, admin.id, agent_id, "ADMIN_AGENT_ACTIVITY_VIEWED"); db.commit()
    return [{"action": e.action, "detail": e.detail, "created_at": e.created_at} for e in events]

def change_state(agent_id: int, target_state: str, action: str, reason: str, admin: Account, db: Session):
    row = db.get(Account, agent_id)
    if not row or row.role != "AGENT": raise HTTPException(404, "Agent not found")
    if target_state == "APPROVED" and not row.email_verified:
        raise HTTPException(409, "Cannot approve until email confirmation is verified")
    if target_state == "REACTIVATED":
        if row.state != "SUSPENDED": raise HTTPException(409, "Only suspended agents can be reactivated")
        row.state = "APPROVED"
    else: row.state = target_state
    if target_state == "APPROVED": row.approved_at = datetime.now(timezone.utc)
    audit(db, admin.id, row.id, action, reason); db.commit(); db.refresh(row)
    return {"agent_id": row.id, "state": row.state}

@app.post("/v1/admin/agents/{agent_id}/approve")
def approve(agent_id: int, body: StateChange, admin: Account = Depends(admin_account), db: Session = Depends(db_session)):
    return change_state(agent_id, "APPROVED", "AGENT_APPROVED", body.reason, admin, db)

@app.post("/v1/admin/agents/{agent_id}/reject")
def reject(agent_id: int, body: StateChange, admin: Account = Depends(admin_account), db: Session = Depends(db_session)):
    return change_state(agent_id, "REJECTED", "AGENT_REJECTED", body.reason, admin, db)

@app.post("/v1/admin/agents/{agent_id}/suspend")
def suspend(agent_id: int, body: StateChange, admin: Account = Depends(admin_account), db: Session = Depends(db_session)):
    return change_state(agent_id, "SUSPENDED", "AGENT_SUSPENDED", body.reason, admin, db)

@app.post("/v1/admin/agents/{agent_id}/reactivate")
def reactivate(agent_id: int, body: StateChange, admin: Account = Depends(admin_account), db: Session = Depends(db_session)):
    return change_state(agent_id, "REACTIVATED", "AGENT_REACTIVATED", body.reason, admin, db)

@app.patch("/v1/admin/agents/{agent_id}/contact")
def update_contact(agent_id: int, body: ContactChange, admin: Account = Depends(admin_account), db: Session = Depends(db_session)):
    row = db.get(Account, agent_id)
    if not row or row.role != "AGENT": raise HTTPException(404, "Agent not found")
    if body.phone is None and body.email is None: raise HTTPException(400, "Provide a phone number or email")
    # Deliberately fail closed until OTP and email-confirmation providers are configured.
    raise HTTPException(501, "Contact updates are locked until replacement phone OTP and email confirmation are integrated")

@app.get("/v1/admin/audit-events")
def audit_events(offset: int = 0, limit: int = Query(default=50, ge=1, le=100),
                 admin: Account = Depends(admin_account), db: Session = Depends(db_session)):
    rows = db.query(Audit).order_by(Audit.created_at.desc()).offset(offset).limit(limit).all()
    return [{"actor_id": x.actor_id, "target_id": x.target_id, "action": x.action,
             "detail": x.detail, "created_at": x.created_at} for x in rows]
