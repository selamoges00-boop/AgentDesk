# AgentDesk — independent multi-agent Android starter

This is an independent Kotlin + Jetpack Compose Android starter. It is not recovered source code from QuickPanel and does not connect to the private services behind the existing agent portal.

## Option C: two separate paths

### 1. Independent AgentDesk accounts (prototype implemented)
- Create a separate AgentDesk username and password on the device.
- Sign in and switch between multiple local AgentDesk accounts.
- Passwords are not retained in plaintext; this prototype derives a salted PBKDF2-HMAC-SHA256 verifier.
- Profiles are stored locally on this device. There is no central account server, cloud sync, or multi-device identity management.

**Security boundary:** this local prototype is for UI/flow testing, not production authentication for financial or agent operations. Android app-local preferences are not a substitute for a hardened backend. Before production, use a server-side identity provider, TLS, rate limiting, account recovery, audit logging, role-based authorization, and Keystore-backed session-token protection. Do not use AgentDesk local accounts as proof of identity in the existing agent system.

### 2. Existing agent-system account (portal link implemented; API integration pending)
- The sign-in screen has a button to open `https://agentsystem.admindigi.com/login` in the device browser.
- The browser login is deliberately separate from AgentDesk local authentication. Signing in to the website does not sign the user into AgentDesk and does not give the app API access.
- No existing portal password is collected or stored by AgentDesk.

To connect existing agent accounts inside the app, obtain the service owner's written authorization and official OAuth/OIDC, SDK, or API integration documentation. A web login URL and strings found inside an APK do not establish a supported or authorized mobile authentication contract. Do not scrape credentials, extract private tokens, or call undocumented endpoints.

## Screens included
- AgentDesk sign-in / create-account modes
- Existing agent-system portal browser link
- Multi-agent profile list and account switching
- Overview dashboard
- Player lookup UI placeholder
- Deposit / withdrawal UI placeholder
- Settings and sign-out

Player lookup and wallet actions do not call a service and do not move money. Live operations require authorized API access, server-side role checks, transaction limits, explicit confirmation, idempotency, audit logs, and reconciliation.

## Build
1. Open this folder in Android Studio (JDK 17 recommended).
2. Allow Gradle sync; install Android SDK 35 if prompted.
3. Run the `app` configuration on an emulator/device.
4. Build an APK using **Build → Build Bundle(s) / APK(s) → Build APK(s)**.

The project is a starter source scaffold, not a production-ready application or recovered original source.

## Registration and administrator policy (selected)

Agents self-register, but every new account starts as `PENDING` and cannot sign in until approved by an administrator. The platform owner is the first administrator, provisioned privately on the server using a one-time bootstrap process; administrator credentials are never embedded in the APK. See `backend/ADMIN_BOOTSTRAP.md` and `backend/API_CONTRACT.md` for the planned secure setup and approval endpoints.

The current Android prototype still creates local test profiles immediately and has no real administrator approval workflow. It must not be used as a production account system until the central backend and approval flow are implemented.

## Multi-device direction (Option C selected)

The current prototype is single-device. To support the same AgentDesk account on several phones, deploy a central backend using the proposed contract in `backend/API_CONTRACT.md`, then replace local-only account storage with HTTPS authentication and server-issued sessions. Until this backend exists, accounts created on one phone will not appear on another phone. Existing agent-system credentials must not be collected by the independent login form; use the portal link or a future authorized integration only.

### Agent registration contact details (selected)

Agent self-registration requires both a phone number and an email address, plus username and password. The planned production backend verifies the phone by OTP and email by confirmation link. Both must be verified before the registration enters the administrator approval queue. New accounts remain pending until the main administrator approves them. The current local Android prototype does not yet implement these verification or approval steps.

### Administrator controls (selected; backend implementation pending)

The main administrator can temporarily suspend an approved agent and later reactivate the same account. Suspension blocks sign-in and invalidates active sessions; reactivation allows the agent to sign in again. Agents cannot change their own registered phone number or email address: only the administrator can request a change, and the replacement phone/email must be verified before it takes effect. All these actions must be enforced by the backend and recorded in an audit log. These are specified backend requirements, not features implemented in the current local-only Android prototype.


### Administrator dashboard (selected; not yet implemented)

The planned administrator dashboard will list all agents and show their username/ID, phone number, email address, registration date, account status, last login, and recent activity. It will support search, status/date filters, pagination, and an agent detail/activity view. Only the main administrator (and any explicitly authorized administrator) can access it. Passwords, hashes, OTPs, and authentication tokens must never be displayed. See `backend/API_CONTRACT.md` for the proposed API contract. This dashboard is a requirement for the next implementation stage; it is not present in the current Android prototype.


## Administrator dashboard preview

The Android app now includes a clearly labelled **Preview administrator dashboard** entry on the sign-in screen. It demonstrates the intended agent list, summary counts, search, status filters, and agent detail view using sample records only. It is not an authenticated or connected admin console: no real agents are loaded, and no approve/reject/suspend/reactivate action is performed.

The production administrator console must be connected to the backend API described in `backend/API_CONTRACT.md`. The server must enforce administrator role checks for every admin endpoint; hiding a screen in the Android client is not a security boundary. Until that backend is deployed, this remains a UI prototype.

## Backend starter added

A FastAPI backend scaffold is available under `backend/server/`. It provides a development SQLite data store, Argon2id password hashing, administrator bootstrap, signed access-token login, and administrator endpoints for searching/listing agents, viewing details/activity/audit events, and approving, rejecting, suspending, or reactivating accounts. See `backend/API_CONTRACT.md` for setup instructions and the current security/integration limitations.

This backend is not yet connected to the Android UI. SMS OTP and email confirmation delivery are not configured, so new agents remain unverified and cannot be approved. Do not deploy for real agents until provider integrations and the production hardening checklist in the API contract are completed.
