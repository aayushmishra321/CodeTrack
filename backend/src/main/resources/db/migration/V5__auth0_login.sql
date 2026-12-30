-- Sign in with Google through Auth0 (Phase 8). Accounts created that way have no usable password.
ALTER TABLE users ADD COLUMN auth_provider VARCHAR(16) NOT NULL DEFAULT 'LOCAL' CHECK (auth_provider IN ('LOCAL', 'AUTH0'));
ALTER TABLE users ADD COLUMN auth0_subject VARCHAR(128);          -- the Auth0 "sub", e.g. google-oauth2|1234567890
CREATE UNIQUE INDEX ux_users_auth0_subject ON users (auth0_subject) WHERE auth0_subject IS NOT NULL;

-- one-time code that hands a finished Auth0 login from the callback redirect to the SPA (60 s, single use)
ALTER TABLE auth_tokens DROP CONSTRAINT IF EXISTS auth_tokens_kind_check;
ALTER TABLE auth_tokens ADD CONSTRAINT auth_tokens_kind_check CHECK (kind IN ('EMAIL_VERIFY','PASSWORD_RESET','REFRESH','SOCIAL_LOGIN'));
