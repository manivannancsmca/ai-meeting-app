# API

All addresses are listed in the [blueprint, section 8](../../PROJECT_DEVELOPMENT_REQUIREMENTS.md#8-api-specification).
The exact fields are at http://localhost:8090/swagger-ui.html, which is only on when `API_DOCS_ENABLED=true`.

## Sign in

```powershell
$body = '{"email":"you@example.com","password":"..."}'
$login = Invoke-RestMethod http://localhost:8090/api/v1/auth/login -Method Post -ContentType application/json -Body $body
Invoke-RestMethod http://localhost:8090/api/v1/meetings -Headers @{ Authorization = "Bearer $($login.accessToken)" }
```

The access token is valid for 15 minutes. `POST /auth/refresh` gives a new one, using a cookie that is valid for 7 days.

## Rules

- Lists have pages: `?page=0`, answer `{items, page, totalPages, totalItems}`.
- Work that takes long is a job. The upload answers `202`, and the state is in `job` of the file or of the summary.
- Dates are `2026-12-31`, times are UTC.
- A transcript correction sends `baseVersion`. If somebody else was faster, the answer is `409`.

## Errors

All errors have the same form (RFC 9457). `detail` is written for users. `errors` names the wrong fields.

```json
{ "status": 400, "title": "Bad Request", "detail": "Please check the highlighted fields.", "errors": { "email": "must be a well-formed email address" } }
```

| Status | Meaning |
|---|---|
| 400 | Something in the request is wrong |
| 401 | Not signed in, or the token is too old |
| 403 | You can see this, but not change it |
| 404 | It does not exist, **or you have no access**. The API does not say which |
| 409 | Conflict, such as a file that is already there |
| 413 | The file is larger than 500 MB |
| 429 | Too many sign-in attempts, the last question is still being answered, or the daily AI budget is used up. `detail` says which and how long to wait |
| 503 | The language model is not available |
