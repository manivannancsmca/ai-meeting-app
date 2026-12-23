# Phase 1: Foundation

**Result:** you can register, sign in, stay signed in after a reload, and sign out.

## Built in this order

1. **Settings.** One `.env` file feeds Docker Compose, the backend and the frontend, so nothing is configured twice.
2. **Database.** [V1__users_workspaces_audit.sql](../../backend/src/main/resources/db/migration/V1__users_workspaces_audit.sql)
   creates the tables. Flyway runs it at startup; Hibernate only checks that the entities match.
3. **Backend.** Packages are grouped by feature: `auth`, `user`, `workspace`, `audit`. Shared code is in `common` and `config`.
4. **Frontend.** `api/client.js` is the only file that calls the server. `auth/` holds the session, `pages/` the screens.
5. **Tests**, then a check in a real browser.

## How signing in works

```mermaid
sequenceDiagram
  participant B as Browser
  participant S as Backend
  B->>S: Email and password
  S-->>B: Access token (15 min) and refresh cookie (7 days)
  B->>S: Request with access token
  Note over B,S: After 15 minutes
  S-->>B: 401
  B->>S: Refresh cookie
  S-->>B: New access token and new cookie
  B->>S: Repeats the request
```

- The access token is kept in memory only. The cookie cannot be read by JavaScript.
- Each refresh token works once. If an old one is used again it may be stolen, so all sessions of that user end.

## Read the code in this order

1. [SecurityConfig.java](../../backend/src/main/java/com/nibe/meeting/config/SecurityConfig.java): what is public and what is protected
2. [AuthController.java](../../backend/src/main/java/com/nibe/meeting/auth/AuthController.java) and [AuthService.java](../../backend/src/main/java/com/nibe/meeting/auth/AuthService.java): the sign-in rules
3. [AuthFlowIT.java](../../backend/src/test/java/com/nibe/meeting/auth/AuthFlowIT.java): the same rules as tests
4. [client.js](../../frontend/src/api/client.js) and [App.jsx](../../frontend/src/App.jsx): the browser side

## Problem found and fixed

Windows reports the Indian time zone as `Asia/Calcutta`, which this PostgreSQL image rejects.
The backend now always works in UTC (see `MeetingApplication.java`).

## Not included yet

- Limit on repeated failed logins (phase 8; required before any public release)
- Email verification and password reset (not in the requirement)
- Screens for creating or switching workspaces
- Swagger is public; it must be switched off in production (phase 8)
