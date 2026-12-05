# HealthConnect backend

Java 21, Spring Boot 3.4, PostgreSQL 15 and Flyway. One deployable modular monolith that serves the web client in `Frontend/healthconnect-source`, the Android client in `android/` and the iOS client in `ios/` through `/api/v1`.

Design decisions, the reconciled API contract and the list of things that are deliberately not integrated are in [docs/backend-decisions.md](docs/backend-decisions.md). Read that before changing a contract.

## Requirements

- JDK 21 and Maven 3.9+
- Docker (for PostgreSQL locally and for the Testcontainers test suite)
- A Firebase project with a service account, if you want real sign-in

## Run locally

```bash
cd healthcare-backend
cp .env.example .env            # set POSTGRES_PASSWORD and DATABASE_PASSWORD to the same local value
docker compose up -d postgres   # PostgreSQL 15 on 127.0.0.1:5432
set -a; . ./.env; set +a        # export the variables into this shell
mvn spring-boot:run
```

The app also reads `healthcare-backend/.env` by itself, so running `HealthcareBackendApplication` from IntelliJ works without exporting variables. Real environment variables take precedence.

Flyway creates or upgrades the schema on start and Hibernate only validates it (`ddl-auto=validate`).

With `SPRING_PROFILES_ACTIVE=dev`, Flyway also loads `db/devdata/R__dev_fixtures.sql`: two hospitals, a diagnostic center with three tests, a pharmacy with three medicines and a blood bank. Every fixture name ends in "(Sample)" so it is never mistaken for a real facility, price, stock level or bed count. Leave the dev profile off in any shared environment.

To run the backend in a container as well: `docker compose --profile app up --build`.

Useful URLs while running:

- Health: `GET http://localhost:8080/actuator/health`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`
- Swagger UI: `http://localhost:8080/swagger-ui.html` (disabled under the `prod` profile unless `OPENAPI_ENABLED=true`)

## Sign-in and first admin

Clients sign in with Firebase and send `Authorization: Bearer <Firebase ID token>`. The first valid request from a new Firebase user creates a PATIENT account and its patient profile. Nobody can choose their own role.

Without Firebase Admin credentials the server still starts, but every bearer token is rejected with 401. Configure one of `FIREBASE_SERVICE_ACCOUNT_JSON`, `FIREBASE_SERVICE_ACCOUNT_PATH` or `FIREBASE_USE_ADC=true`. The `prod` profile refuses to start without Firebase.

To get the first administrator, put that person's Firebase UID in `APP_BOOTSTRAP_ADMIN_UIDS` before they sign in for the first time. Administrators then onboard providers through `/api/v1/admin/**`: assign a role, link the account to a verified facility, create diagnostic centers, pharmacies, medicines and blood banks, and verify facilities. Every one of those actions is written to `audit_events`.

Typical doctor onboarding:

1. Doctor signs in once (becomes PATIENT).
2. Admin: `PATCH /api/v1/admin/users/{id}/role` with `{"role":"DOCTOR"}`.
3. Admin: `POST /api/v1/admin/hospitals/{hospitalId}/members` with `{"userId":"{id}"}` (the hospital must be verified).
4. Doctor: `POST /api/v1/doctor/profile`, then `POST /api/v1/doctor/availability` for each weekly window.

## Configuration

All configuration comes from environment variables; see `.env.example` for the full list with safe placeholders. The ones that matter most:

| Variable | Purpose |
| --- | --- |
| `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD` | PostgreSQL connection |
| `FIREBASE_SERVICE_ACCOUNT_JSON` / `_PATH` / `FIREBASE_USE_ADC` | Firebase Admin credentials (server only) |
| `APP_CORS_ALLOWED_ORIGINS` | Exact web origins, comma-separated. Wildcards are refused at startup |
| `APP_TIMEZONE` | Zone used to read client dates and times (default `Asia/Kolkata`) |
| `APP_STORAGE_LOCAL_PATH` | Private directory for uploaded documents |
| `APP_DATA_ENCRYPTION_KEY` | base64 of 32 bytes; required to save insurance policies |
| `APP_FCM_ENABLED` | Turns on push delivery when Firebase Admin is configured |
| `APP_BOOTSTRAP_ADMIN_UIDS` | Firebase UIDs that become ADMIN on first sign-in |

Never put Firebase Admin credentials, the encryption key or database passwords into the web or mobile apps, and never commit `.env`.

## Tests

```bash
mvn verify
```

- Unit tests (Mockito) cover file signature checks, time parsing, field encryption, scope mapping, identity bootstrap, insurance and diagnostic rules, SOS validation and the outbox.
- `SecurityIntegrationTest` runs the real filter chain against H2: missing, malformed and revoked tokens, account bootstrap, email collisions, disabled accounts, role escalation attempts, admin routes and CORS.
- Classes extending `PostgresIntegrationTest` run against PostgreSQL 15 in Testcontainers: fresh migration with Hibernate validation, upgrade from the starter's V8 schema with data, concurrent double booking, idempotent retries, stock races, SOS replay and one-open-request rules, outbox atomicity, inbox isolation, NFC facility and consent checks, record privacy and archive/restore.

The PostgreSQL tests are skipped only when no Docker daemon is reachable. CI (`.github/workflows/backend.yml`) has Docker and fails the build if they were skipped.

## Module map

| Package | Responsibility |
| --- | --- |
| `security`, `user`, `patient`, `admin`, `membership` | Firebase principal, accounts, profiles, roles and facility membership |
| `doctor`, `appointment`, `prescription` | Directory, weekly availability, slot booking, provider lifecycle, prescriptions |
| `medicalrecord`, `consent`, `nfc` | Records and private files, consent grants, NFC cards and grant-scoped summaries |
| `diagnostics`, `pharmacy`, `hospital`, `bloodbank` | Bookings, orders, directories and staff-reported inventory |
| `emergency`, `notification` | SOS records, inbox, outbox and optional FCM |
| `insurance` | Patient-owned policies, claims and documents |
| `common` | Envelope and errors, audit, idempotency, storage, encryption, time helpers |
