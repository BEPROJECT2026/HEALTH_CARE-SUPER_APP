# Endpoint test report (6 Dec 2026)

Run against the local backend (`dev` profile, PostgreSQL on 5433) with real Firebase sign-in tokens.
Test accounts: `hc.test.patient@example.com`, `hc.test.doctor@example.com` (DOCTOR), `hc.test.admin@example.com` (ADMIN via `APP_BOOTSTRAP_ADMIN_UIDS`), and `hc.test.staff@example.com`, which was switched between PHARMACY, DIAGNOSTIC_CENTER, BLOOD_BANK and HOSPITAL during the run.
All sample data is labelled "(Sample)".

**Result: all 122 API operations covered by 283 checks, all passing** (patient 165, doctor 50, admin 37, facility staff 27, no token 4). 87 frontend unit tests also pass, and `tsc` and `vite build` are clean.

| Area | Checks | What was covered |
| --- | --- | --- |
| Account & profile | 8 | Missing and invalid tokens get 401; first sign-in creates a patient; profile read and update |
| Hospitals, blood banks, doctors | 12 | Directory lists and details, unknown IDs get 404 |
| Diagnostics | 11 | Home and center bookings, cancel, center-only test refused for home collection, past date refused |
| Pharmacy | 11 | Medicine list and detail, place, list and cancel orders, quantity limit |
| Medical records | 14 | JSON and PDF uploads, download, archive, restore, activity, `.exe` upload refused |
| Consent | 11 | Grant, list, revoke (POST and DELETE), past or more-than-one-year expiry refused |
| NFC card | 14 | Issue (token shown once), replace, revoke, access log; patients cannot scan |
| Insurance | 24 | Policy CRUD, masked and full identifiers, documents, duplicates refused, draft claims, submit, edit locked after submit, over-limit refused |
| Emergency SOS | 10 | Send, active, cancel, history; a repeated request ID returns the same SOS |
| Notifications | 5 | List, mark read, mark all read, device token register and remove |
| Appointments, prescriptions | 7 | Lists; unknown doctor, appointment and prescription get 404 |
| Access control | 16 | A patient gets 403 on every doctor and admin route tried; a second account gets 404 on the first account's records, policy, claim, card and file |
| Public | 2 | Health check and OpenAPI docs |
| Doctor (second run) | 50 | Profile, availability, directory listing, booking with double-booking blocked, reschedule, confirm, start, notes, complete, prescription, no-show rule, doctor and patient cancel; NFC scan, grants, summary, emergency access, wrong hospital and revoked cards refused |
| Admin (second run) | 37 | User lookup, role changes, disable and enable, hospital approval flow, facility create and edit, memberships, test pricing, claim review, partial approval and settlement |
| Facility staff (second run) | 27 | Pharmacy order pipeline and prescription review, lab status and report upload, blood stock, hospital beds and profile; each refused for other facilities and after removal |

## Bugs found and fixed

1. `/v3/api-docs` returned 500 (Swagger UI broken): springdoc 2.5.0 does not work with Spring Boot 3.4. Upgraded to 2.7.0 in `pom.xml`.
2. Sample data never loaded: `SPRING_PROFILES_ACTIVE=dev` in `.env` was ignored because Spring reads `.env` as a properties file. `application.properties` now maps it with `spring.profiles.active=${SPRING_PROFILES_ACTIVE:}`.
3. Uploaded files are saved under `data/private-files` in the repo root, which git did not ignore. Added `data/` to `.gitignore`.
4. The NFC Card, Consent and Insurance pages only worked in demo mode. They now call the backend when `VITE_DEMO_MODE=false`.
5. Frontend validation errors showed only "Invalid request payload". They now show the field reason (for example "Consent can last at most one year").

6. `GET`/`PATCH /api/v1/doctor/profile` and `GET /api/v1/doctor/hospital/{id}` returned 500 (`LazyInitializationException`). `DoctorRepository` now loads the user and hospital with the doctor.
7. When a patient had several active consents for one hospital, an NFC scan used whichever one the database returned first, so a doctor could get fewer (or more) scopes than the patient's latest choice. The most recent consent now wins.
8. A trailing space after `FIREBASE_SERVICE_ACCOUNT_PATH` in `.env` silently turned off sign-in ("Authentication is not configured"). The path is now trimmed in `FirebaseConfig`.

## Open question (not changed)

A doctor can start and complete an appointment at any time, even a day early. Only no-show has a time check. Decide whether start should be limited to around the slot time.

## Not covered yet (first run)

This section is from the first run. The second run covered all of these.

There are 122 operations in total; 41 need a doctor or admin account to run. These include booking an appointment (no doctors exist until an admin gives a user the DOCTOR role), the doctor's consultation steps, writing prescriptions, provider NFC scans and summaries, pharmacy and lab staff actions, and all `/admin` actions. Each of these routes was checked to refuse a patient.

To cover them, put the admin test account's UID in `APP_BOOTSTRAP_ADMIN_UIDS` before that account's first request, then use it to give the doctor test account the DOCTOR role and a hospital membership.
