# AgentDesk central backend — planned API contract

This document defines the next implementation stage for Option C (one or many phones). The Android prototype currently stores AgentDesk accounts locally; it does **not** implement these endpoints or synchronize accounts across devices.

## Proposed endpoints

- `POST /v1/auth/register` — create an AgentDesk agent account (only if public registration is enabled by the owner). Required fields: username, phone number, email address, and password. Both contact channels must be verified before the account can be submitted for administrator approval.
- `POST /v1/auth/login` — verify AgentDesk credentials and issue short-lived access and rotating refresh tokens.
- `POST /v1/auth/refresh` — rotate a refresh token.
- `POST /v1/auth/logout` — revoke the current refresh-token session.
- `GET /v1/me` — return the authenticated AgentDesk profile.
- `GET /v1/sessions` — list this user's active devices/sessions.
- `DELETE /v1/sessions/{sessionId}` — revoke a selected device session.

## Data and security rules

- Store passwords only as Argon2id (or a reviewed password-hashing equivalent) hashes; never store plaintext passwords.
- Require a username, phone number, email address, and password at agent registration. Enforce unique normalized usernames, phone numbers, and email addresses. Verify the phone by OTP and the email by a confirmation link; do not treat either as verified merely because it was submitted. Rate-limit registration, OTP delivery/verification, email confirmation, login, and recovery. Store contact-verification timestamps and never expose OTPs or confirmation tokens in logs.
- Use HTTPS only. Keep signing keys and database credentials on the server, never in the APK.
- Access tokens should be short-lived; refresh tokens should be random, hashed at rest, rotated on use, and revocable.
- Use per-user authorization on every endpoint; never trust a username supplied by the client to select another user's data.
- Store audit events for authentication and sensitive actions, without logging passwords or tokens.
- Add account recovery, device/session management, backups, monitoring, and abuse controls before production.

## Existing agent-system integration boundary

The existing portal at `https://agentsystem.admindigi.com/login` remains a separate browser link. Do not proxy, scrape, automate, or call undocumented services. Integration requires written authorization and official API/OAuth/SDK documentation from the service owner. Until then, player lookup and wallet screens remain non-operational UI placeholders.

## Deployment required for multi-device use

A backend must be deployed to a domain with a valid TLS certificate and a persistent database. The Android app must then be configured with that backend's base URL and implement the endpoints above. Merely installing the APK on several phones does not create shared accounts or synchronized sessions.

## Administrator bootstrap and approval policy (selected)

The first administrator is the platform owner and is provisioned privately during server deployment. There is no public administrator sign-up and no administrator password or secret is hard-coded into the Android APK or source repository.

Recommended one-time bootstrap:
1. Deploy the backend and database with public admin creation disabled.
2. Run a server-side, one-time bootstrap command using secrets supplied through the deployment secret manager or protected environment variables.
3. Create the first admin with a verified owner identity and a strong password; store only an Argon2id password hash.
4. Require password change and preferably MFA at first sign-in; invalidate the bootstrap secret immediately.
5. Disable the bootstrap command after the first admin exists. Additional admins can only be invited by an existing authorized admin and must be audited.

### Agent registration and approval

- `POST /v1/auth/register` requires username, phone number, email address, and password. After both phone and email are verified, create the account with status `PENDING`; do not issue an authenticated agent session before administrator approval. Unverified registrations cannot enter the approval queue.
- `POST /v1/auth/login` rejects `PENDING`, `REJECTED`, and `SUSPENDED` accounts with a safe status response; only `APPROVED` accounts can receive a session.
- `GET /v1/admin/registrations?status=PENDING` lists pending registrations for an authenticated administrator.
- `POST /v1/admin/agents/{agentId}/approve` approves an agent.
- `POST /v1/admin/agents/{agentId}/reject` rejects an agent and records an optional reason.
- `POST /v1/admin/agents/{agentId}/suspend` suspends an approved agent.
- `POST /v1/admin/agents/{agentId}/reactivate` reactivates a suspended agent, subject to policy.
- `PATCH /v1/admin/agents/{agentId}/contact` updates an agent phone number and/or email address; administrator-only, with fresh OTP/email verification before the new details become active.

Every `/v1/admin/*` route must enforce server-side administrator role authorization and record an immutable audit event. The client must never be allowed to set its own role or approval status. Approval/rejection actions should require an explicit confirmation and use idempotency protection.

Suggested account states: `PENDING`, `APPROVED`, `REJECTED`, `SUSPENDED`. Public registration is for agent accounts only. The first administrator is provisioned separately as described above.

### Required registration fields (selected)

Every self-registering agent must provide both a phone number and an email address, in addition to a username and password. Verify the phone number with an OTP and the email address with a one-time confirmation link. Normalize and enforce uniqueness for both contact fields. The admin approval queue should show verification status and the verified contact details; only the administrator can approve or reject the pending account.

### Administrator-only contact changes and account suspension (selected)

- Agents cannot edit their registered phone number or email address themselves. Only an authenticated administrator may request a change through `PATCH /v1/admin/agents/{agentId}/contact`.
- A changed phone number must pass OTP verification and a changed email address must pass confirmation-link verification. Keep the existing verified contact details active until the replacement contact is verified; then atomically apply the change. Enforce uniqueness and audit the actor, target agent, changed fields, verification outcome, and timestamp without logging OTPs or tokens.
- The administrator can suspend an approved agent temporarily and later reactivate that same account. Suspension immediately blocks new sessions and revokes or invalidates active refresh sessions; reactivation restores eligibility to sign in without requiring a new registration, subject to any required security checks.
- Suspension, reactivation, and contact-change operations are administrator-only, require server-side role checks, and must create immutable audit events. Agents cannot change their own account status or contact details.


### Administrator agent dashboard (selected; implementation pending)

The administrator console must provide a searchable, paginated directory of all agents and a detail/activity view. Only authenticated administrators may access these endpoints.

Proposed endpoints:
- `GET /v1/admin/agents` — list agents with pagination and optional filters: `status`, registration date range, and search over username, verified phone number, or verified email address.
- `GET /v1/admin/agents/{agentId}` — view one agent's profile and account state.
- `GET /v1/admin/agents/{agentId}/activity` — view a paginated, read-only activity timeline for that agent.
- `GET /v1/admin/audit-events` — view administrator and security audit events, with filters for actor, target agent, action, and date range.

The directory should show, where available: username/agent ID, verified phone number, verified email address, account status (`PENDING`, `APPROVED`, `REJECTED`, `SUSPENDED`), registration date, last successful login, and a concise recent-activity summary. The detail view should show contact-verification state and timestamps, account creation/approval dates, recent login/session activity, and relevant administrative actions. Use pagination and server-side filtering; do not load the entire agent database onto a phone.

Never display passwords, password hashes, OTPs, confirmation tokens, access/refresh tokens, or secret values in the dashboard or activity log. Mask contact details where full display is not necessary, protect all responses with server-side administrator authorization, and audit access to sensitive profile details. Dashboard activity is read-only except for separately confirmed admin actions such as approve, reject, suspend, reactivate, or contact update.

## Backend starter implementation (added)

A runnable FastAPI backend scaffold is in `backend/server/`:

- `app.py` implements SQLite development persistence, Argon2id password hashing, short-lived signed access tokens, admin-only agent directory/detail/activity/audit endpoints, and approve/reject/suspend/reactivate actions.
- `bootstrap_admin.py` provisions the first administrator from protected environment variables and refuses to run if an administrator already exists.
- `Dockerfile`, `requirements.txt`, and `.env.example` are included.

Run locally:

```bash
cd backend/server
python -m venv .venv
# Windows: .venv\\Scripts\\activate
# macOS/Linux: source .venv/bin/activate
pip install -r requirements.txt
# Set AGENTDESK_JWT_SECRET and AGENTDESK_ADMIN_* environment variables securely.
python bootstrap_admin.py
uvicorn app:app --reload
```

Open `http://127.0.0.1:8000/docs` for the API reference. The bootstrap admin can sign in at `POST /v1/auth/login`; use the returned bearer token for `/v1/admin/*` endpoints.

**Not production-ready yet:** SMS OTP and email-confirmation delivery/providers are not integrated. Agent registrations are deliberately unverified and cannot be approved until both verification flags are set by a future provider-backed verification flow. Contact changes fail closed until replacement-contact verification is implemented. The Android dashboard is still a preview and is not yet connected to these APIs. SQLite is for local development; deploy with PostgreSQL, TLS, managed secrets, backups, monitoring, refresh-token/session revocation, MFA, rate limiting, and security review before real use. This starter does not connect to the existing third-party agent portal.
