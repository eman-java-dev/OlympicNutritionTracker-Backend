# Olympic Nutrition Tracker Backend

Olympic Nutrition Tracker helps athletes and coaches track nutrition and consultations. This Spring Boot REST API manages athlete profiles, coach assignments, consultation schedules, and nutrition entries for the [Angular application](https://github.com/eman-java-dev/olympic-nutrition-tracker-frontend).

[Live frontend](https://olympic-nutrition-tracker-frontend.onrender.com) · [Live API health check](https://olympicnutritiontracker-backend.onrender.com/healthz)

## Architecture

```mermaid
flowchart LR
    Browser["User browser"]
    Frontend["Angular static site on Render"]
    API["Spring Boot REST API on Render"]
    DB["MySQL on Railway"]
    Browser -->|"HTTPS for Angular assets"| Frontend
    Browser -->|"HTTPS for JSON and bearer tokens"| API
    API -->|"Connector/J over TLS"| DB
```

The API uses Java 21, Spring Boot 4.1.2, Spring Security 7.1.2, and Spring Data JPA with Hibernate. MySQL is the application database and MySQL Connector/J 9.7.0 is the JDBC driver. Authentication uses BCrypt password hashing and signed JWTs via JJWT 0.13.0. The build uses Maven Wrapper with Maven 3.9.11. The [Maven manifest](pom.xml) declares Spring Boot’s dependency management and springdoc OpenAPI 3.2.0.

## Authentication and authorization

Send `username` and `password` to `POST /api/auth/login`. On success the API returns `token`, `username`, and `role`. For protected requests, send `Authorization: Bearer <token>`. Spring Security validates the token’s signature and expiry and reloads the account and its authorities from the database on each authenticated request.

Public registration always creates an `ATHLETE` account. A trusted operator provisions privileged accounts and links accounts to their profiles. `ATHLETE` accounts require a matching athlete profile link to access athlete-scoped records. `COACH` accounts require a matching coach profile link to access the records of their assigned athletes. `ADMIN` access requires no profile link.

| Role | Access |
| --- | --- |
| `ADMIN` | Create, read, update, and delete athletes, coaches, consultations, and nutrition entries. Assign coaches to athletes. |
| `COACH` | Read the coach directory, assigned athletes, and their nutrition entries. Create and update nutrition entries for assigned athletes. Read, create, and update consultations for assigned athletes under the coach’s own profile. |
| `ATHLETE` | Register meals for the linked athlete. Read that profile, its nutrition entries and consultations, and the coach directory. |

A missing or invalid bearer token yields HTTP `401` on protected routes. An authenticated request can receive `403` if an operation is forbidden or `404` if a record is unavailable within the caller’s scope.

## US-01 – Register a meal

An authenticated ATHLETE with a linked profile can send the following JSON to `POST /api/nutrition-entries/meals`. The API returns the created entry with HTTP 201.

```json
{"date":"2026-12-22","notes":"Rice and chicken","protein":20,"carbs":50,"fat":10}
```

Use a calendar date, nonblank notes (up to 300 characters) and whole, nonnegative grams. The server derives the athlete from the account and computes energy as 4 kcal/g for protein and carbohydrates and 9 kcal/g for fat (370 kcal here). The total must be positive and fit a signed 32-bit integer. Omit `athleteId` and `calories`. Multiple meals can share a date. Read them through `GET /api/nutrition-entries`. The general creation route remains restricted to ADMIN and COACH.

## SEC-01 · Session lifecycle

Before starting this revision with MySQL, review and apply [the revocation table migration](deploy/add-revoked-sessions.sql) in the intended environment. H2 tests create it automatically. Tokens issued before this revision have no session ID and require a fresh login. Each new JWT has its own ID. Logout stores only this ID and its expiration time. Expired records are purged during subsequent logouts.

## API reference

| Resource | Methods and routes |
| --- | --- |
| Session (Bearer) | `GET /api/auth/session` checks identity and role (200), `POST /api/auth/logout` revokes the current token (204). Missing or invalid tokens return 401. |
| Authentication | `POST /api/auth/register`, `POST /api/auth/login` |
| Athletes | `GET /api/athletes`, `POST /api/athletes`, `GET /api/athletes/{id}`, `PUT /api/athletes/{id}`, `DELETE /api/athletes/{id}` |
| Coach assignment | `PUT /api/athletes/{athleteId}/assign-coach/{coachId}` |
| Coaches | `GET /api/coaches`, `POST /api/coaches`, `GET /api/coaches/{id}`, `PUT /api/coaches/{id}`, `DELETE /api/coaches/{id}`, `GET /api/coaches/{coachId}/athletes` |
| Consultations | `GET /api/consultations`, `POST /api/consultations`, `GET /api/consultations/{id}`, `PUT /api/consultations/{id}`, `DELETE /api/consultations/{id}` |
| Nutrition entries | `GET /api/nutrition-entries`, `POST /api/nutrition-entries`, `GET /api/nutrition-entries/{id}`, `PUT /api/nutrition-entries/{id}`, `DELETE /api/nutrition-entries/{id}` |
| Diagnostics | `GET /api/db-check` requires `ADMIN` and is available outside the `prod` profile. |
| Health on the deployed branch | `GET /healthz` and `GET /health` are public liveness checks at `7380bcd`. They return HTTP `200` without querying MySQL. |

Paginated collections accept Spring Data’s `page`, `size`, and `sort` parameters. Add `?search=<name>` to search coaches by name, or `?athleteId=<id>` to filter nutrition entries within the caller’s scope. Swagger UI is available locally at `http://localhost:8080/swagger-ui/index.html`. Swagger UI and OpenAPI are disabled under `prod`.

## Local development

Install a Java 21 JDK and MySQL 8. Prepare a local schema with the application tables before starting Spring Boot. Hibernate validates the existing schema and automatic SQL initialization is disabled. The [isolated demo runbook](deploy/exam-demo/README.md) prepares a local schema and synthetic accounts. The [deployment runbook](deploy/README.md) explains when an older schema needs the account-profile migration.

Set these variables in the process environment or IDE run configuration. Keep credentials and signing material outside Git.

| Variable | Local value or purpose |
| --- | --- |
| `SPRING_DATASOURCE_URL` | `jdbc:mysql://127.0.0.1:3306/<LOCAL_SCHEMA>` |
| `SPRING_DATASOURCE_USERNAME` | `<LOCAL_DB_USER>` |
| `SPRING_DATASOURCE_PASSWORD` | `<LOCAL_DB_PASSWORD>` |
| `JWT_SECRET` | `<BASE64_SIGNING_KEY>`, generated from at least 32 random bytes |
| `JWT_EXPIRATION_MS` | Optional token lifetime in milliseconds. The default is 24 hours. |
| `CORS_ALLOWED_ORIGINS` | Comma-separated exact origins. The local defaults are `http://localhost:4200` and `http://127.0.0.1:4200`. |
| `PORT` | HTTP port, default `8080`. |

Start the API from the repository root:

```powershell
.\mvnw.cmd spring-boot:run
```

On macOS or Linux, use `sh ./mvnw spring-boot:run`. The shell reads the wrapper directly, so this works with the non-executable permissions Git currently tracks for `mvnw`. Follow the [frontend installation instructions](https://github.com/eman-java-dev/olympic-nutrition-tracker-frontend) to start Angular.

## Tests

```powershell
.\mvnw.cmd verify
```

On macOS or Linux, run `sh ./mvnw verify` with Java 21. JUnit and Spring tests cover services, validation, HTTP mappings, authentication, CORS and record permissions. Embedded H2 tests use synthetic data, including repeated meals and rejected attempts to specify another athlete or supply calories. The Phase 5 baseline has 31 tests. Maven Surefire writes XML to `target/surefire-reports/`. JaCoCo enforces at least 80% line coverage during verify and writes `target/site/jacoco/index.html` and `jacoco.xml`. GitHub Actions runs verification for develop and publishes test reports through the coverage workflow.

## Render and Railway

The [Dockerfile](Dockerfile) runs Maven verification in a Java 21 build stage and launches the JAR as a non-root user with the `prod` profile. Render supplies `PORT`. Set the exact frontend HTTPS origin in `CORS_ALLOWED_ORIGINS` and keep database credentials and the JWT signing key in the backend service configuration.

The production TLS settings are branch-specific:

| Revision | JDBC and TLS configuration |
| --- | --- |
| `master` at `58443be` | Set `SPRING_DATASOURCE_URL` to `jdbc:mysql://<HOST>:<PORT>/<SCHEMA>`. The profile uses `VERIFY_IDENTITY`. The MySQL server certificate must chain to a trusted CA and identify `<HOST>`. See the [master deployment runbook](deploy/README.md). |
| Render deployment at `7380bcd` | The deployment branch builds the JDBC URL from `MYSQL_HOST`, `MYSQL_PORT`, and `MYSQL_DATABASE`. It uses `VERIFY_CA` with a dedicated PKCS#12 truststore supplied through `MYSQL_TLS_TRUST_STORE_BASE64` and `MYSQL_TLS_TRUST_STORE_PASSWORD`. Use `/healthz` for the HTTP liveness probe. See the [deployed revision’s runbook](https://github.com/eman-java-dev/OlympicNutritionTracker-Backend/blob/7380bcde0eae979d5ad2bc1cce1e5d9cd3aeaa34/deploy/README.md). |

Railway’s TCP proxy forwards the MySQL connection. The deployment branch verifies the server’s certificate chain without verifying the proxy hostname. Moving to `VERIFY_IDENTITY` requires a trusted MySQL certificate that covers the hostname used in the JDBC URL. [Connector/J TLS modes](https://dev.mysql.com/doc/connector-j/en/connector-j-connp-props-security.html)

## Current limits

Account provisioning and profile linking require an operator. The API has no refresh-token, password-reset, or email-verification flow. MySQL integration testing, browser end-to-end coverage, and hostname verification for the deployed MySQL connection remain separate follow-up work.

## Git workflow

The stable branch is `master`. Start each change from the latest `develop` revision and open a focused pull request back into `develop`. Use a separate reviewed pull request from `develop` to `master` for a release.

Use lowercase English words separated by hyphens. Include the real issue or story identifier when one exists. The following names are examples.

| Branch | Purpose |
| --- | --- |
| `feature/athlete-registration` | Deliver a user story |
| `fix/browser-storage-unavailable` | Correct a reproducible defect |
| `test/coach-permissions` | Extend automated coverage |
| `ci/develop-checks` | Change continuous integration |
| `docs/git-workflow` | Update documentation |
| `chore/redundant-comments` | Maintain code without changing behavior |

From a clean checkout, run `git fetch origin`, then `git switch -c feature/athlete-registration origin/develop`. Commit only the files for that change and publish with `git push -u origin feature/athlete-registration`.

Write commits as `type(scope): short imperative summary`. The scope is optional. Use `feat`, `fix`, `test`, `ci`, `docs`, `refactor` or `chore`. For example, `test(auth): cover expired sessions`.

Describe the user impact, acceptance criteria and verification results in the pull request. For fixes, include reproduction steps and a regression check. Review the diff and CI results before integration. Keep credentials, private backups and local data out of Git. Preserve authorship and published history.
