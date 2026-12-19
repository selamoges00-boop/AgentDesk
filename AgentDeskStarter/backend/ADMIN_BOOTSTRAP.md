# First administrator setup

**Selected policy:** the platform owner is the first administrator. Agents self-register, but their accounts remain pending until an administrator approves them.

## Non-negotiable security rules

- Never ship an admin username/password, bootstrap token, signing key, or database credential in the APK.
- Never create an admin role through the public registration endpoint.
- Never trust a role or account status sent by the Android client.
- Hash passwords on the server using Argon2id (or an independently reviewed equivalent).
- Use HTTPS, rate limiting, MFA for administrators, audit logs, and server-side authorization.

## Deployment bootstrap procedure

1. Deploy the backend with public admin creation disabled.
2. Use a private server-side one-time command to create the first admin. Supply the initial secret through a deployment secret manager or protected environment variable; do not commit it to source control.
3. Require the owner to change the initial password and enroll MFA on first sign-in.
4. Revoke/delete the one-time bootstrap secret and disable the bootstrap command.
5. Keep a documented recovery process that requires infrastructure-level owner verification.

This starter repository does not yet include a deployed backend, administrator console, or live approval endpoints. The procedure and endpoint contract are implementation specifications, not a claim that these features are already operational.
