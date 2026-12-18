# ParcelTrack Lite

A secure parcel tracking system built with Java Spring Boot and MySQL for **STTCK3033 Secure Software Development** (Group 6).

## Team and modules

| Module | Owner | Scope | Package |
|---|---|---|---|
| M1 | Muhammad Ammar Zikri bin Amran | Login and user management | `com.parceltrack.user` |
| M2 | Wan Norsiddiqin bin Wan Sharima Azman | Parcel registration and public tracking | `com.parceltrack.parcel` |
| M3 | Muhammad Hamzi Hariri bin Bahar | Delivery update and Admin dashboard | `com.parceltrack.delivery` |

Shared code lives in `config`, `audit` and `common`.

## Tech stack

Java 17+, Spring Boot 4, Spring MVC, Spring Security, Spring Data JPA, Bean Validation, Thymeleaf, Bootstrap 5, MySQL 8, Flyway, Maven (via the included wrapper).

## Setup

You need **JDK 17 or newer** and **MySQL 8**. You do not need to install Maven: use `mvnw` / `mvnw.cmd`.

1. Create the database and a user (MySQL Workbench or the `mysql` shell):

   ```sql
   CREATE DATABASE parceltrack CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
   CREATE USER 'parceltrack'@'localhost' IDENTIFIED BY 'choose-a-password';
   GRANT ALL PRIVILEGES ON parceltrack.* TO 'parceltrack'@'localhost';
   ```

2. Copy `application-local.properties.example` to `application-local.properties` in the project root and put your password in it. That file is git-ignored. **Never commit passwords.**

   Demo accounts are disabled by default. To use them only on your local machine, set `app.seed-demo-users=true` in `application-local.properties`. Do not enable demo accounts in deployed environments.

3. Run the app:

   ```bash
   ./mvnw spring-boot:run        # macOS / Linux / Git Bash
   mvnw.cmd spring-boot:run      # Windows cmd / PowerShell
   ```

4. Open <http://localhost:8080>.

Flyway creates the tables automatically from `src/main/resources/db/migration` on startup.

**No Docker/MySQL?** For a quick local look only, run on in-memory H2 with the demo accounts:

```bash
run-h2.cmd      # Windows (or double-click it)
./run-h2.sh     # macOS / Linux / Git Bash
```

Both scripts run `./mvnw spring-boot:run -Plocal-h2 -Dspring-boot.run.profiles=h2 -Dspring-boot.run.jvmArguments=-DSEED_DEMO_USERS=true`. Data is wiped when the app stops.

H2 is test-scoped by default so it never ships in the production jar. This mode skips Flyway, so it does not prove the MySQL schema: rerun the demo against MySQL before sign-off.

### Local demo accounts

Demo accounts are synthetic and exist only when `app.seed-demo-users=true`. They must change their password after the first login.

| Role | Email | Initial password |
|---|---|---|
| Seller | `seller@parceltrack.local` | `Seller12345!` |
| Rider | `rider@parceltrack.local` | `Rider12345!` |
| Admin | `admin@parceltrack.local` | `Admin12345!` |

After seeding, use `Change password` immediately after login. The demo passwords above are for first login only.

### Week 3 demo script

1. Start ParcelTrack and open `http://localhost:8080`.
2. Log in as the Seller, change the initial password, and register a parcel with synthetic recipient data.
3. Open the created parcel and record its tracking number.
4. Log out and log in as the Admin. Change the initial password, open `Assign parcels to Riders`, and assign the parcel to the demo Rider.
5. Log out and log in as the Rider. Change the initial password, open `My deliveries`, and set the parcel to `Out for delivery`, then `Delivered` with a proof-of-delivery photo (JPG or PNG, up to 2 MB; it can be removed until you click `Confirm delivered`).
6. Log out and repeat the rejected actions:
   - Seller opens `/admin/dashboard` and receives `403 Forbidden`;
   - Rider opens `/seller/parcels` and receives `403 Forbidden`;
   - five wrong passwords for one account trigger lockout.
7. Rehearse recovery: use the temporary Rider account flow, reject an incorrect current password, reject reusing the temporary password as the new one, change it successfully, and confirm normal role access afterward.

### Browser rehearsal

With the app running on port 8080:

```bash
npm install
npx playwright install chromium
npm run test:e2e
```

## Database

Flyway builds the schema from `src/main/resources/db/migration` when the app starts. Never edit a migration that has been pushed; add a new one.

| Migration | Owner | Creates |
|---|---|---|
| `V1__create_users.sql` | M1 | `users` (BCrypt password hash, role) |
| `V2__create_delivery_tables.sql` | M3 | `parcel_assignments`, `delivery_history`, `delivery_proofs` |
| `V3__create_parcels.sql` | M2 | `parcels` (`tracking_number` UNIQUE, weight > 0, status check, FK to `users`) |
| `V4__add_parcel_foreign_keys.sql` | M2 | Foreign keys from the three M3 tables to `parcels` |
| `V5__create_audit_logs.sql` | M2 / M1 | `audit_logs` (ids and event type only, never personal data) |
| `V6__add_login_lockout.sql` | M1 | Login lockout columns on `users` |

Privacy rules for the data:

- A Seller can only see their own parcels (another Seller's parcel gives the same 404 as a missing one). Public tracking shows the tracking number and status history only.
- Tracking numbers are random (`SecureRandom`, `PT-XXXX-XXXX-XXXX`), never the database id.
- Test and demo data must be synthetic.

To start again from a clean database (local only, this deletes all data):

```sql
DROP DATABASE parceltrack;
CREATE DATABASE parceltrack CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
GRANT ALL PRIVILEGES ON parceltrack.* TO 'parceltrack'@'localhost';
```

Then start the app; Flyway runs V1 to V6 again.

## Team rules

- Pull the latest `main` before you start work. Work on a branch (`m1/login`, `m2/tracking`, `m3/upload`, …) and open a pull request into `main`.
- Commit at least once a day, under your own name, with a clear message.
- Never change the database schema alone. Propose it to the group, then add a **new** Flyway migration (`V2__...sql`). Never edit a migration that has been pushed.
- Never commit passwords, keys or real personal data. Use synthetic test data only.
- Rider accounts created by an Admin use a temporary password and must change it before accessing other pages.
- Always print user data with `th:text`, never `th:utext`.
- Check authorization (role, parcel ownership, current Rider assignment) in the **service**, not only in the page.
- Save screenshots of every security test: input, expected result, actual result.

## Project structure

```
src/main/java/com/parceltrack/
├── config/     SecurityConfig (M1)
├── user/       M1
├── parcel/     M2
├── delivery/   M3
├── audit/      shared audit logging
└── common/     GlobalExceptionHandler, HomeController
src/main/resources/
├── templates/  fragments/layout.html, auth/, seller/, rider/, admin/, tracking/, error/
├── static/     css/, js/, vendor/bootstrap/
├── db/migration/   Flyway SQL migrations (M2)
└── application.properties
```
