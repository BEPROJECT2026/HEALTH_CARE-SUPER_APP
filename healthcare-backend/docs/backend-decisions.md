# Backend decisions and API contract

This file records how the backend was reconciled with the repository, which client contracts it serves, which routes were added, and what is intentionally not integrated. Update it whenever a contract changes.

## 1. Source reconciliation

Inspected on 2026-12-05:

| Ref | Commit | Relevant content |
| --- | --- | --- |
| `main-atharv` (checked out locally) | `ea0faef` | Web client, phase documents, Android client, iOS client. No `healthcare-backend/` (it was deleted in `2c838b2`). |
| `main-neha` | `409c016` | Backend starter V1 to V8: Firebase filter, users/patients, doctors and weekly availability, hospitals, consent/NFC/insurance entities, NFC access service that checked consent. |
| `integration` | `7687357` | `main-neha` plus one commit: `user_hospitals` mapping, NFC credential service that checked facility membership but not consent, expiry scheduler. |

The backend here starts from `integration` (a strict superset of `main-neha`) and keeps its V1 to V8 migrations untouched. The NFC scan path combines both earlier rules: facility membership (from `integration`) and patient consent (from `main-neha`), plus card status, provider role and scope checks. The local checkout had one uncommitted change outside the backend (`Frontend/healthconnect-source/.env.example`); it was left alone. No client code was modified.

Primary contract: the active `src/api/*.ts` calls and phase documents in the web client. Android README routes and the iOS `APIService` routes are served as additive compatibility routes on the same services.

## 2. Conventions

- Base path `/api/v1`, JSON, `Authorization: Bearer <Firebase ID token>`.
- Success: `{ "success": true, "data": ..., "message": "...", "timestamp": "2026-12-05T08:00:00Z" }`. `data` is always present on success and may be `null` (for example, no active SOS).
- Error: `{ "success": false, "error": { "code": "...", "message": "...", "details": { "field": "reason" } }, "timestamp": "..." }`. `details` appears for validation errors and is keyed by request field.
- Status codes: 400 malformed or invalid input, 401 missing/invalid/expired/revoked identity, 403 authenticated but not allowed, 404 missing or not yours, 409 state conflicts (double booking, idempotency key reuse, illegal transitions), 413 upload too large at the servlet limit, 415 wrong content type, 422 well-formed but not processable (unsupported payment method, file type, stale GPS), 503 a required server capability is not configured.
- Resources owned by another account return 404, not 403, so IDs cannot be probed.
- IDs are serialized as strings. Money is `BigDecimal` with an explicit `currency` (`INR` or `USD`); nothing is converted.
- Instants are UTC ISO-8601. Client calendar dates (`YYYY-MM-DD`) and display times (`"10:00 AM"`, `"14:30"` also accepted) are interpreted in `APP_TIMEZONE` (default `Asia/Kolkata`); responses use `"hh:mm AM"`. Appointments also return `startsAt` (UTC) and `timezone`.
- Retry-sensitive POSTs accept `Idempotency-Key` (8 to 128 of `A-Z a-z 0-9 . _ : -`): appointments, diagnostic bookings, pharmacy orders and SOS. Same key and same payload returns the original resource; same key with a different payload is `409 IDEMPOTENCY_KEY_REUSED`. Keys are scoped per account and per operation and stored in `idempotency_keys` inside the business transaction.

## 3. Identity and roles

- The token is verified with Firebase Admin, including revocation (`APP_FIREBASE_CHECK_REVOKED=true`). Any present but bad token ends the request with 401; nothing is swallowed into an authenticated state.
- First valid request: a PATIENT user and patient profile are created in one transaction. Email is required and lower-cased. If the email already belongs to another Firebase UID the request fails with `409 ACCOUNT_LINK_REQUIRED`; accounts are never linked silently. Concurrent first requests are handled by the unique index and a re-read.
- The role always comes from the database. Profile PATCH bodies may contain `id`, `email`, `role`, `firebaseUid`; they are ignored.
- Roles and facility memberships change only through `/api/v1/admin/**` (ADMIN only, audited). The first admin comes from `APP_BOOTSTRAP_ADMIN_UIDS`.
- Facility trust: hospital staff and doctors need an active `user_hospitals` row; pharmacy, diagnostic and blood-bank staff need an active `facility_memberships` row. A role alone never grants facility access.
- Email verification is not required, because the web registration flow creates unverified email/password accounts. Tighten this in `IdentityService` if the product requires verified email.
- The legacy `src/api/authApi.ts` routes (`/auth/login`, `/register`, `/refresh`, `/logout`, `/auth/me`) and the iOS `/auth/login` and `/auth/register` calls are not implemented: sign-in belongs to Firebase and the backend does not store passwords. Those calls return 404 (`ROUTE_NOT_FOUND`).

## 4. Endpoints

Routes marked "added" did not exist in the clients' active calls; they are the smallest live contract for workflows that were browser-only demos.

### Identity
| Method | Path | Who | Notes |
| --- | --- | --- | --- |
| GET/PATCH | `/users/me` | any | Web `User` shape. PATCH accepts `fullName`, `phoneNumber`, `avatarUrl` (https), and for patients `dateOfBirth`, `gender`, `bloodGroup`, `allergies[]`, `chronicConditions[]`, `emergencyContact{name,relationship,phone}`, `address{street,city,state,postalCode}` |
| GET/PATCH | `/patients/me` | PATIENT | Same shape and fields |

### Doctors and appointments
| Method | Path | Who | Notes |
| --- | --- | --- | --- |
| GET | `/doctors` | any | Filters: `specialization`, `location`, `consultationType`, `minRating`, `maxFee`, `experienceYears`, `availableToday`, `searchQuery`/`search` |
| GET | `/doctors/{id}` | any | Includes `timeSlots` for the next 7 days derived from weekly availability minus held slots |
| POST/GET/PATCH | `/doctor/profile` | DOCTOR | Existing singular routes kept. POST needs an admin-granted hospital membership |
| POST/GET | `/doctor/availability`, PATCH `/doctor/availability/{id}/deactivate` | DOCTOR | Existing routes, now wrapped in the envelope |
| GET | `/appointments?status=` | PATIENT, DOCTOR | Patients see their own; doctors see appointments assigned to them |
| GET | `/appointments/{id}` | owner or assigned doctor | |
| POST | `/appointments` | PATIENT | `{doctorId, slotDate, slotTime, consultationType, reasonForVisit}` |
| PATCH | `/appointments/{id}` | owning PATIENT | Reschedule `{slotDate, slotTime}`; returns to BOOKED for re-confirmation |
| DELETE | `/appointments/{id}` | owning PATIENT | Optional `{reason}`; BOOKED or CONFIRMED and not started |
| POST | `/appointments/{id}/confirm`, `/start`, `/no-show`, `/provider-cancel {reason}`, `/complete {notes?, prescription?}` | assigned DOCTOR | added |
| PUT | `/appointments/{id}/consultation {notes, prescription}` | assigned DOCTOR | added; only while IN_PROGRESS |
| GET | `/prescriptions?status=`, `/prescriptions/{id}` | PATIENT, prescribing DOCTOR | |
| POST | `/prescriptions` | assigned DOCTOR | added; `{appointmentId, diagnosis, notes, validUntil, medications[]}` |

Provider transitions follow `providerRules.ts`: BOOKED to CONFIRMED or CANCELLED; CONFIRMED to IN_PROGRESS, CANCELLED or NO_SHOW (no-show only after the start time); IN_PROGRESS to COMPLETED (needs notes of 10 to 10,000 characters). Completed consultations are read-only. Patients see the consultation summary only once COMPLETED. Unconfirmed BOOKED appointments whose start has passed become EXPIRED.

Double booking: the doctor row is locked (`SELECT ... FOR UPDATE`) for the booking transaction, held slots are checked, and partial unique indexes on `(doctor_id, slot_date, slot_time)` and `(patient_id, slot_date, slot_time)` for live statuses reject anything that slips through. Every case is a 409 (`SLOT_UNAVAILABLE` or `PATIENT_DOUBLE_BOOKED`). Only times generated from the doctor's availability can be booked; browser slot validation is not trusted.

No review system exists, so doctors return `rating: null` and `reviewCount: 0`. `meetingLink` and `roomNumber` are never invented. Languages, location, photo, bio, fee and consultation types come from the doctor's profile and are null or empty when not set.

### Records, consent, NFC
| Method | Path | Who | Notes |
| --- | --- | --- | --- |
| GET | `/medical-records?type=` | PATIENT | Own records |
| GET | `/medical-records/{id}` | owner | Audited as RECORD_VIEWED |
| POST | `/medical-records` | PATIENT | JSON metadata, or multipart with `metadata` (application/json) and `file` parts |
| GET | `/medical-records/{id}/file` | owner | Streams the private file with `Content-Disposition: attachment`, `no-store`, `nosniff`. Audited |
| POST | `/medical-records/{id}/archive`, `/restore` | owner | Keeps the attachment and the original verification state |
| GET | `/medical-records/activity` | PATIENT | Server audit events about the caller's documents, including provider summary views |
| GET | `/medical-records/consents`, POST `/medical-records/consents/{id}/revoke` | PATIENT | Existing web routes |
| GET/POST | `/consents`, POST `/consents/{id}/revoke`, DELETE `/consents/{id}` | PATIENT | added (iOS uses GET) |
| GET | `/nfc/credentials`, `/nfc/credentials/me` | PATIENT | |
| POST | `/nfc/credentials` | PATIENT | added body optional `{label?, tagUid?, expiresAt?}`; returns the card token once |
| POST | `/nfc/credentials/{id}/revoke`, DELETE `/nfc/credentials/{id}` | PATIENT | DELETE is the iOS alias; rows are kept for audit |
| GET | `/nfc/access-log` | PATIENT | added; granted and denied scans |
| POST | `/nfc/access/scan` (alias `/nfc/access/verify`) | DOCTOR, HOSPITAL | added `{payload, hospitalId, emergency?, reason?}` |
| GET | `/nfc/grants`, `/nfc/grants/{id}` | grant holder | added; grant-scoped patient summary |

Uploads: PDF, JPEG and PNG only, at most 10 MB, decided by file signature. Names are reduced to a safe base name with an extension that matches the detected type. Files go to private storage through the `FileStorage` interface (local filesystem adapter shipped); PostgreSQL holds metadata and a SHA-256. Patient uploads are always `PENDING` and never shown as clinician-verified. Records created from clinician prescriptions and diagnostic-center reports are `VERIFIED` because an authenticated, facility-linked provider created them.

Consent model: one consent row grants a set of scopes to one verified hospital, optionally limited to one clinician (`providerUserId`). Labels map as Basic Profile to BASIC_PROFILE, Medical Summary to MEDICAL_SUMMARY, Diagnostic Reports to DIAGNOSTIC_REPORTS, Prescriptions to PRESCRIPTIONS, Insurance to INSURANCE_INFORMATION; the starter's MEDICAL_RECORDS is read as MEDICAL_SUMMARY. Basic Profile is required, expiry is required and at most one year away. V11 copies every existing `consents.scope` into the new `consent_scopes` table.

NFC: a card carries an opaque server-issued token `HCNFC1:<43 random characters>` (compatible with the Android demo's prefix rule). Only its SHA-256 is stored; the token is shown once at issue. Issuing a new card revokes the previous one. A physical tag UID can be stored as metadata but a UID alone is refused (`TAG_UID_NOT_ACCEPTED`). Web demo identifiers (`HC-NFC:...`) are recognized as a format but never match a server card (`UNKNOWN_CARD`). Legacy rows created from raw tag UIDs keep `token_hash` NULL and cannot authorize. A standard scan needs: DOCTOR or HOSPITAL role, active membership of the verified hospital, an active unexpired card, and a granted, unexpired, unrevoked consent for that hospital (and clinician, if named) that includes Basic Profile. The grant lasts 5 minutes. Emergency scans need a reason of at least 10 characters, last 15 minutes and expose only basic profile, blood group, allergies, current medications from active clinician prescriptions, and the emergency contact; never records or insurance. Every summary read re-checks the grant, membership and consent (a narrowed or revoked consent takes effect immediately). Archived, RESTRICTED and CONFIDENTIAL records and all attachments are excluded. Every scan attempt is written to `nfc_access_audits`; denials are written in a separate transaction so they persist.

### Diagnostics, pharmacy, directories
| Method | Path | Who | Notes |
| --- | --- | --- | --- |
| GET | `/diagnostics/centers?search=`, `/diagnostics/tests?category=&query=` | any | Verified active centers only |
| GET/POST | `/diagnostics/bookings` | PATIENT | `{centerId, testId, collectionType, scheduledDate, scheduledTime, patientAddress?}` |
| POST | `/diagnostics/bookings/{id}/cancel` | owner | Only while BOOKED |
| GET | `/diagnostics/centers/{id}/bookings` | center staff | added |
| POST | `/diagnostics/bookings/{id}/status {status}` | center staff | added; BOOKED to SAMPLE_COLLECTION or CANCELLED, then PROCESSING, REPORT_READY, DELIVERED |
| POST | `/diagnostics/bookings/{id}/report` (multipart `file`, `summary?`) | center staff | added; PROCESSING to REPORT_READY, creates the patient's LAB_REPORT record |
| GET | `/pharmacy/medicines?category=&query=`, `/pharmacy/medicines/{id}` | any | Verified active pharmacies only |
| GET/POST | `/pharmacy/orders` | PATIENT | Accepts the web cart shape `items[].medicine.id` or `items[].medicineId`, `quantity`, `deliveryAddress`, `paymentMethod`, `prescriptionRecordId?` |
| POST | `/pharmacy/orders/{id}/cancel` | owner | CREATED, PAYMENT_PENDING, CONFIRMED or PHARMACY_PROCESSING |
| GET | `/pharmacy/pharmacies/{id}/orders` | pharmacy staff | added |
| POST | `/pharmacy/orders/{id}/prescription-review {decision}`, `/pharmacy/orders/{id}/status {status}` | pharmacy staff | added |
| PATCH | `/pharmacy/medicines/{id}/stock` | pharmacy staff | added |
| GET | `/hospitals` (`specialization`, `emergencyOnly`, `icuOnly`, `search`/`searchQuery`), `/hospitals/{id}` | any | Verified active hospitals |
| POST | `/hospitals` | HOSPITAL, ADMIN | Registers an unverified hospital |
| PUT | `/hospitals/{id}/beds`, PATCH `/hospitals/{id}/profile` | hospital staff | added; manual counts |
| GET | `/blood-banks` (`bloodGroup`, `openOnly`, `searchQuery`), `/blood-banks/{id}` | any | |
| PUT | `/blood-banks/{id}/inventory` | blood-bank staff | added; manual counts |

Diagnostic collection times and per-slot capacity come from the center record; the demo's times are not authoritative. Home collection needs the center, the offering and the test to allow it, plus an address of at least 10 characters. The center row is locked while capacity is checked, and a partial unique index blocks duplicate patient bookings.

Pharmacy orders are repriced from the catalog; client prices, totals, stock and `prescriptionUploaded` are ignored. All items must come from one pharmacy and one currency. Stock is reserved by conditional `UPDATE ... WHERE stock_quantity >= :qty` in ascending ID order; any shortfall rolls back every reservation (`409 INSUFFICIENT_STOCK`). Cancellation releases stock. Delivery fee: 4.99 unless the subtotal is zero or above 30.00 (configurable, same rule as `quoteCart`). Prescription items need the patient's own non-archived PRESCRIPTION record; a clinician prescription must still be active and list each Rx medicine by name or generic name; a patient-uploaded document must be at most 180 days old and is marked `PENDING_REVIEW` until pharmacy staff approve it. Staff cannot confirm an order with a pending review.

Payment decision: no payment processor or insurer is configured. Only `CASH_ON_DELIVERY` and its alias `COD` are accepted (`APP` setting `app.pharmacy.enabled-payment-methods`). CARD, UPI and INSURANCE return `422 PAYMENT_METHOD_UNAVAILABLE`. `paymentStatus` is `DUE_ON_DELIVERY`, `NOT_COLLECTED` after cancellation, and `COLLECTED_ON_DELIVERY` only when pharmacy staff mark the order delivered. Nothing reports a charge, refund or insurer approval. `estimatedDeliveryTime` is null.

Directories return `distanceKm: null` and `rating: null` because no location source or review system is configured; there is no nearby filter. Bed and blood counts are staff-reported snapshots with `lastUpdatedAt` and `source: FACILITY_REPORTED`; they are not live availability, reservations or compatibility decisions. `bedAvailability` is null until staff report counts.

### SOS and notifications
| Method | Path | Who | Notes |
| --- | --- | --- | --- |
| POST | `/emergency/sos` | PATIENT | Header `Idempotency-Key` must equal `clientRequestId`. 201 new, 200 exact replay |
| GET | `/emergency/active`, `/emergency/history` | PATIENT | `data: null` when nothing is open |
| POST | `/emergency/{id}/cancel {reason}` | owner | Only PENDING |
| GET | `/notifications` | any | Newest first, at most 200 |
| PATCH | `/notifications/{id}/read`, POST `/notifications/mark-all-read` | owner | |
| POST/DELETE | `/notifications/devices {token, platform}` | any | added; optional push registration |

SOS: GPS requests need finite coordinates, accuracy and a capture time at most 120 seconds old and not in the future; MANUAL requests store only the address. One open request per patient (partial unique index). Responses always carry `dispatchIntegrated: false`, `directCallNumber: "112"`, empty `nearbyHospitals`, and never `etaMinutes` or `ambulance`. No responder, ambulance, emergency contact or bed is contacted. There is no provider dispatch endpoint because no integrated emergency provider exists; the client must keep its direct-call fallback.

Notifications: business changes write the inbox row and an `outbox_events` row in the same transaction. After commit (and every 15 seconds as a sweep) the outbox processor tries push. With push disabled the event is marked `SKIPPED/PUSH_DISABLED`; the inbox is the source of truth either way. Push text is always generic ("You have a new update. Open the app to view it."). FCM is used only when `APP_FCM_ENABLED=true` and Firebase Admin is initialized; invalid tokens are deleted. The web client has no VAPID key, service worker or token registration yet, so nothing is delivered to browsers today.

### Insurance
| Method | Path | Who | Notes |
| --- | --- | --- | --- |
| GET/POST | `/insurance/policies` | PATIENT | `{provider, plan, policyNumber, memberId, coverage, currency, status, startDate, endDate, coverageNotes?, coverages[]?}` |
| GET/PUT/DELETE | `/insurance/policies/{id}` | owner | Currency locked and delete refused once claims exist |
| GET | `/insurance/policies/{id}/identifiers` | owner | Full numbers, decrypted on demand, audited |
| POST | `/insurance/policies/{id}/documents` (multipart `file`) | owner | At most 10 |
| GET/POST | `/insurance/claims` | PATIENT | `{policyId, hospital, amount, date, type, description}`; creates a DRAFT |
| GET/PUT/DELETE | `/insurance/claims/{id}` | owner | Edit and delete only while DRAFT |
| POST | `/insurance/claims/{id}/submit` | owner | DRAFT to SUBMITTED |
| POST | `/insurance/claims/{id}/documents` | owner | DRAFT only, at most 10 |
| GET/DELETE | `/insurance/documents/{id}` | owner | Private download |
| POST | `/admin/insurance/claims/{id}/status {status, approvedAmount?, reason?}` | ADMIN | Internal workflow: UNDER_REVIEW, APPROVED, PARTIALLY_APPROVED, REJECTED, SETTLED |

Policy and member numbers are AES-256-GCM encrypted with `APP_DATA_ENCRYPTION_KEY`; a keyed HMAC enforces "one policy number per patient" without plaintext; responses show `••••-1234`. Without the key, saving a policy returns `503 ENCRYPTION_NOT_CONFIGURED` instead of storing plaintext. Rows from the starter schema stay readable (`identifiers_encrypted = false`). Validation follows `insuranceRules.ts`: positive amounts with two decimals, claim amount within the sum insured, service date not in the future and inside the policy period, and no claims on CANCELLED or PENDING policies. Every claim response has `insurerVerified: false` and `decisionSource: INTERNAL_WORKFLOW`, and every decision note says no insurer was involved. Patients cannot move their own claims past SUBMITTED. Providers with a live NFC grant that includes Insurance see only active policies with masked identifiers.

### Admin (all ADMIN only, all audited)
`GET /admin/users?email=`, `PATCH /admin/users/{id}/role`, `PATCH /admin/users/{id}/status`, `POST|DELETE /admin/hospitals/{id}/members[/{userId}]`, `POST|DELETE /admin/facilities/{type}/{id}/members[/{userId}]`, `PATCH /admin/facilities/{type}/{id}?verified=&active=`, `POST /admin/diagnostic-centers`, `POST /admin/diagnostic-tests`, `PUT /admin/diagnostic-centers/{centerId}/tests/{testId}`, `POST /admin/pharmacies`, `POST /admin/pharmacies/{id}/medicines`, `POST /admin/blood-banks`, plus the existing `/admin/hospitals/pending`, `/admin/hospitals/{id}/verify`, `/admin/hospitals/{id}/deactivate`.

## 5. Audit

`audit_events` records actor, role, action, resource, patient, outcome (SUCCESS, DENIED, FAILURE), a stable reason code and IP. It never stores tokens, file contents, clinical text or free-text reasons. Successful mutations are written in the same transaction as the change; denials use a separate transaction so they survive the rollback. Sensitive reads (record view and download, identifier view, grant summaries) are audited. The patient-visible activity feed is built from these rows.

## 6. Schema

Forward-only migrations V9 to V15 were added; V1 to V8 are unchanged. They were run against PostgreSQL 16 on a fresh database and on a V8 database containing starter data (users, patients, hospitals, memberships, NFC credential, consent, insurance policy and claim). Highlights: CHECK constraints for every status, partial unique indexes for live appointment slots, patient slots, duplicate diagnostic bookings and one open SOS, unique `(user, scope, key)` for idempotency, `NUMERIC` money with currency columns, `TIMESTAMPTZ` for all new time columns (legacy `TIMESTAMP` columns hold UTC), and no file bytes in PostgreSQL. Constraints added to tables that may already hold data use `NOT VALID` so an upgrade cannot fail on legacy rows. `R__dev_fixtures.sql` lives in a separate location that only the `dev` profile loads.

## 7. Client compatibility notes

- Doctor `rating`, directory `distanceKm` and `rating`, and appointment `meetingLink` are null by design; the web UI may need to hide those fields rather than show "null".
- Patient profiles are returned in the web `User` shape from both `/users/me` and `/patients/me`.
- The iOS `POST /insurance/claims` body has no `policyId`, so the server answers 400 with `details.policyId`. The iOS client also falls back to mock data when a live call fails; the server does not copy that behaviour, and those mock values are not server results.
- The iOS NFC model expects the card token in `id`; the server returns its own `id` plus `credentialId` and, once, `token`.
- Android demo cards (`HCNFC1:` generated on the device) and web demo cards (`HC-NFC:`) are not server cards. Real cards must be issued by `POST /nfc/credentials`.
- Live web NFC, consent creation, insurance, provider actions and record activity are not wired in the current web client (they run as browser demos). The routes above are ready for that wiring.

## 8. Not integrated (and not claimed)

Payment gateway, insurer eligibility or claim transmission, pharmacist systems, couriers, diagnostic lab systems, ambulance dispatch or tracking, emergency-contact SMS, hospital bed reservations, blood reservations, video visits, digital prescription signatures, browser push (no VAPID/service worker), cloud object storage (only the `FileStorage` interface and a local adapter). Optional Phase 9 technology (Redis, message brokers, WebSockets, search engines, Kubernetes, advanced monitoring) was not added.

## 9. Open assumptions

- `Asia/Kolkata` as the default business timezone (configurable).
- Default currency INR; doctors, offerings and medicines carry their own currency.
- Pharmacy delivery fee and free-delivery threshold copied from the web demo (4.99 above 30.00), even though those look like USD-scale values. Set real values per deployment.
- Consent may name a whole hospital or one clinician; the web demo only modelled provider plus hospital.
- Uploaded prescriptions older than 180 days are refused for pharmacy orders.
