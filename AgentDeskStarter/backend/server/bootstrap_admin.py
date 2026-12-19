"""One-time server-side first-admin bootstrap. Never run from the Android client."""
import os
from app import Account, SessionLocal, ph

username = os.environ.get("AGENTDESK_ADMIN_USERNAME", "").strip()
phone = os.environ.get("AGENTDESK_ADMIN_PHONE", "").strip()
email = os.environ.get("AGENTDESK_ADMIN_EMAIL", "").strip().lower()
password = os.environ.get("AGENTDESK_ADMIN_PASSWORD", "")
if not all([username, phone, email, password]) or len(password) < 16:
    raise SystemExit("Set AGENTDESK_ADMIN_USERNAME/PHONE/EMAIL and a 16+ character AGENTDESK_ADMIN_PASSWORD")
db = SessionLocal()
try:
    if db.query(Account).filter(Account.role == "ADMIN").first():
        raise SystemExit("An administrator already exists; bootstrap is disabled")
    if db.query(Account).filter((Account.username == username) | (Account.phone == phone) | (Account.email == email)).first():
        raise SystemExit("Username, phone or email already exists")
    db.add(Account(username=username, phone=phone, email=email, password_hash=ph.hash(password),
                   role="ADMIN", state="APPROVED", phone_verified=True, email_verified=True))
    db.commit()
    print("First administrator created. Remove bootstrap credentials from the environment and secure them.")
finally:
    db.close()
