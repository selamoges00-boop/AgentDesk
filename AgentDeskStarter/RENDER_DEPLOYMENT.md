# Deploy AgentDesk API on Render

Create a Python Web Service from this repository. Set Root Directory to `AgentDeskStarter/backend/server`.

- Build command: `pip install -r requirements.txt`
- Start command: `uvicorn app:app --host 0.0.0.0 --port $PORT`
- Health check path: `/health`

Create a Render PostgreSQL database in the same region as the web service and set `DATABASE_URL` to its **Internal Database URL**. Also set `ENVIRONMENT=production`, `AGENTDESK_JWT_SECRET` to a newly generated long random secret, and `ACCESS_TOKEN_MINUTES=15`. Never commit secret values or `.env` files.

This is a development starter, not production-ready: phone OTP and email verification providers, secure session/token revocation, rate limiting, account recovery, migrations, production security review, and Android API integration remain incomplete. Do not onboard real agents or handle money until those items are implemented and tested.
