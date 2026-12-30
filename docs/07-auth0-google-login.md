# 07 · Sign in with Google (Auth0)

CodeTrack keeps its own email/password accounts. "Continue with Google" is an **additional** way in, using Auth0 Universal Login. Nothing existing was removed.

## How it works

1. The "Continue with Google" button is a plain link to `GET /api/auth/auth0/login?next=/path`.
2. The **backend** (a confidential Auth0 "Regular Web Application") redirects to Auth0 `/authorize` with PKCE (S256), `state` and `nonce`. These live in a signed, HttpOnly, SameSite=Lax cookie (`ct_oauth`, 10 min).
3. Auth0 shows Universal Login (Google account chooser) and redirects to `/api/auth/auth0/callback`.
4. The backend verifies state, exchanges the code (client secret stays server-side), validates the ID token (RS256 via JWKS, issuer, audience, nonce, `email_verified`), finds or creates the local user, and redirects to `/auth/callback?code=<one-time code>`.
5. The SPA page `/auth/callback` posts the code to `/api/auth/auth0/exchange` and receives the **same session as password login** (access token in memory, rotating HttpOnly refresh cookie). A refresh therefore keeps you signed in; private routes use the existing `RequireAuth`.
6. Sign out clears the CodeTrack session and, for Google sign-ins, also ends the Auth0 SSO session via `/api/auth/auth0/logout` → Auth0 `/v2/logout` → `/login`.

The exchange code is single-use and valid for 60 s. No Auth0 secret or token ever reaches the browser.

## Auth0 Dashboard setup

1. Sign up at <https://auth0.com> and create a tenant (e.g. `codetrack-dev`). Note its domain, e.g. `codetrack-dev.us.auth0.com`.
2. **Applications → Applications → Create Application** → type **Regular Web Applications** (not Single Page Application — the backend holds the secret).
3. On the application's **Settings** tab set (local development):

   | Field | Value |
   |---|---|
   | Allowed Callback URLs | `http://localhost:3000/api/auth/auth0/callback` |
   | Allowed Logout URLs | `http://localhost:3000/login` |
   | Allowed Web Origins | `http://localhost:3000` |

   For production add the same three with your HTTPS origin (e.g. `https://app.example.com/...`). Save changes.
4. **Authentication → Social → Create Connection → Google / Gmail**. For quick tests Auth0's development keys work (the consent screen will say "Auth0 dev keys"; they are not for production). For real use create an OAuth client in Google Cloud Console (APIs & Services → Credentials → OAuth client ID → Web application) with authorized redirect URI `https://<your-tenant-domain>/login/callback`, then paste its Client ID/Secret into the Auth0 connection. Keep scopes at `email` and `profile`.
5. Open the connection's **Applications** tab and enable it for your application.
6. Copy **Domain**, **Client ID** and **Client Secret** from the application's Settings.

## Environment variables (root `.env`, git-ignored)

```
AUTH0_DOMAIN=codetrack-dev.us.auth0.com
AUTH0_CLIENT_ID=...
AUTH0_CLIENT_SECRET=...
AUTH0_APP_BASE_URL=http://localhost:3000     # the origin users see (frontend / nginx)
AUTH0_CONNECTION=google-oauth2               # optional: skip the Auth0 chooser, go straight to Google
```

With the domain, id or secret empty the feature is off: the button is disabled with a hint and everything else works. Restart the backend after editing (`powershell -File scripts\start-backend.ps1`, or `docker compose up -d backend`). No new packages are needed (backend uses the existing Spring Security JOSE; frontend none).

## Test locally

1. Start Docker Desktop, Postgres, the backend and `npm run dev` in `frontend/` as usual.
2. Open <http://localhost:3000/login> → **Continue with Google** → choose your Google account → you land on the page you came from (default `/overview`). The top-bar avatar menu shows your name, email and Google picture; `/profile` says "Signed in with Google".
3. Reload the page: you stay signed in. Open `/profile` in a private window: you are sent to `/login?next=/profile`.
4. Account menu → **Sign out**: you return to `/login`; clicking Google again asks Auth0 afresh (SSO session ended).
5. Cancel on the Google screen → the login page shows "Google sign-in was cancelled."

## Account rules

- Only Google accounts with a **verified email** are accepted.
- If an account with that email already exists it is linked. If that local account was never email-verified (it could belong to someone who merely typed your address), its password is reset, all its sessions are revoked, and it is then linked.
- Disabled accounts are refused. New Google accounts get an unusable random password; Settings hides "change password" for them and account deletion asks for the email address.
- `next` is only honoured for same-site paths (no open redirect).

## Production notes

Serve over HTTPS, set `AUTH0_APP_BASE_URL` to the public origin, set `FORWARD_HEADERS_STRATEGY=framework` behind nginx (already in `docker-compose.prod.yml`), and register the production callback/logout/origin URLs in Auth0. Rotate the client secret in the dashboard if it is ever exposed.

## Verification status

Tested: 13 backend integration tests against a **fake Auth0** (real RS256-signed ID tokens, PKCE/secret/redirect checks, tamper, expiry, linking, takeover, disabled, single-use code), Vitest, and Playwright with stubbed callbacks. **Not tested:** a real Auth0 tenant / real Google login — that needs your tenant credentials.
