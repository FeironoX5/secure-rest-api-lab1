# Secure REST API — Lab 1

A small Spring Boot REST API built as a demonstration of secure backend practices and an
automated security pipeline. The service authenticates users with JWT, stores data in SQLite,
and is scanned on every change by CodeQL (SAST) and OWASP Dependency-Check (SCA).

Java 17 · Spring Boot 3.5.6 · Gradle 9.8.0 · SQLite · GitHub Actions

## What it does

| Method | Path | Auth | Purpose |
| --- | --- | --- | --- |
| `POST` | `/auth/login` | public | Exchange username + password for a short-lived JWT. |
| `GET` | `/api/data` | Bearer token | Return a small protected dataset (OWASP topics). |
| `POST` | `/api/messages` | Bearer token | Store a sanitized message and return the created record. |
| `GET` | `/api/messages` | Bearer token | List previously stored, sanitized messages. |

`POST /api/messages` and `GET /api/messages` are the custom endpoints; the first two are the
required ones (`/auth/login`, `/api/data`). `/api/data` and both message endpoints are guarded by
the JWT interceptor; `/auth/login` is the only public route.

At the first start the app creates `secure-api.db` and seeds a demonstration account:

```
username: student
password: correct-horse-battery-staple   (demo only — do not reuse)
```

## Run

```sh
export JWT_SECRET="$(head -c 40 /dev/urandom | base64 | tr -d '\n')"   # ≥ 32 bytes
./gradlew :app:build
java -jar app/build/libs/app.jar                                        # listens on :8080
```

`JWT_SECRET` is mandatory — the app refuses to start with a secret shorter than 32 bytes
(`IllegalStateException` at startup). It is read from the environment and never committed.

## Test

```sh
T=$(curl -s -X POST localhost:8080/auth/login -H 'Content-Type: application/json' \
      -d '{"username":"student","password":"correct-horse-battery-staple"}' \
    | python3 -c 'import sys,json;print(json.load(sys.stdin)["accessToken"])')

curl -i localhost:8080/api/data                                   # 401 — no token
curl -i localhost:8080/api/data -H "Authorization: Bearer $T"     # 200 — token required
curl -i -X POST localhost:8080/api/messages -H "Authorization: Bearer $T" \
     -H 'Content-Type: application/json' \
     -d '{"content":"<script>alert(1)</script>Safe lab message"}' # 201, script stripped
```

The same four calls exist as a Bruno workspace in `requests/` — open that directory in Bruno and
run the collection top to bottom (login stores the token as `accessToken` for the later requests).

## Security measures

### SQL injection (A03:2021 — Injection)
All database access goes through Spring's `JdbcClient` with **named parameters**
(`:username`, `:content`, …). No SQL string is ever assembled from user input, so quotes and SQL
keywords in a username or message are treated as data by the driver, not as code.

### Cross-site scripting (XSS)
Every user-supplied string is passed through **OWASP Java HTML Sanitizer** with an empty allow-list
policy (`HtmlPolicyBuilder().toFactory()`), both before it is written and again before it is returned
from the API. `<script>alert('xss')</script>` becomes empty; only plain text survives, so stored
content can never be served back as executable markup.

### Broken authentication (A07:2021)
- Passwords are hashed with **BCrypt** (`BCryptPasswordEncoder`, strength 12) and only the hash is
  stored; the plaintext never touches the database.
- `POST /auth/login` returns a **JWT** signed with HMAC-SHA (HS384) carrying `sub`, `iss`, `iat`,
  `exp`. Lifetime is 30 minutes and the signing key is the `JWT_SECRET` environment variable.
- `JwtAuthenticationInterceptor` runs on every `/api/**` route: it requires a `Bearer` header,
  verifies signature, issuer and expiry, and rejects missing / tampered / expired tokens with
  `401`. There is no fallback path that skips the check.
- Login failures are indistinguishable: unknown user and wrong password both return the same
  `401 Invalid username or password`, so the endpoint does not leak which accounts exist.

### Additional hardening
- The server error page is configured to never include messages or stack traces
  (`server.error.include-message=never`).
- Request bodies are validated (`@NotBlank`, `@Size`) before reaching business logic.

## CI / security pipeline

`.github/workflows/ci.yml` runs on every `push` and `pull_request`:

1. **Build and dependency scan** — builds the app with `./gradlew build`, then runs
   `./gradlew dependencyCheckAnalyze` (OWASP Dependency-Check, NVD feed) and uploads the HTML report
   as the `dependency-check-report` artifact.
2. **CodeQL SAST** — GitHub CodeQL analyzes the Java sources and publishes results to the
   repository's Security tab.

Both jobs must be green for a change to be considered good. See the "Actions" tab for the latest run.

### Known limitations of the SCA toolchain
Dependency-Check here is **report-only**: it publishes findings but does not fail the build on CVEs
that live in transitive dependencies this project cannot patch. Findings are reviewed from the
uploaded report. Two upstream issues shaped this configuration:

- **Dependency-Check 12.1.x could not finish the NVD feed update.** Long reference URLs added by
  recent CVE entries (e.g. `CVE-2026-6785`, `CVE-2026-6786`) overflowed its internal
  `URL CHARACTER VARYING(1000)` column and aborted `dependencyCheckAnalyze` with
  `Value too long for column "URL …"`. Fixed by using 12.2.2+ (this repo uses 13.0.0), which widens
  the column. An `NVD_API_KEY` secret is set so the feed update is not rate-limited.
- **The Sonatype OSS Index analyzer is not a reliable gate.** Its anonymous quota intermittently
  returns `Failed to request component-reports` and fails the whole job. NVD is the authoritative
  feed used for the scan; OSS Index is treated as an optional extra, not a blocker.

## Layout

```
app/src/main/java/ru/itmo/cybersec/api/
  controller/   AuthController, DataController, MessageController, ApiExceptionHandler
  service/      AuthenticationService, MessageService
  repository/   UserRepository, MessageRepository (JdbcClient)
  security/     JwtService, JwtAuthenticationInterceptor
  config/       SecurityConfiguration (BCrypt), WebConfiguration (interceptor), DatabaseInitializer
  dto/          request/response records with validation
app/src/main/resources/  application.yml, schema.sql
requests/      Bruno workspace (login, protected data, create/list messages)
report/        report source (Typst) for the PDF deliverable
```
