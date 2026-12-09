# CampusEvent — Universiti Malaya Venue Booking & Event Platform

FOP Project — Java backend + web frontend.

## How to run

### Easiest: double-click `run.bat`
Compiles the Java backend and starts the server, then opens http://localhost:8080 automatically.

### Manual (VS Code terminal)
```
javac -d bin CampusEvent.java
java -cp bin CampusEvent
```
Then open http://localhost:8080

## Project layout
- `CampusEvent.java` — ALL Java code in ONE file (backend, business logic, AI chatbot, payments, teams)
- `web/` — frontend (index.html, app.js, styles.css, manifest.json, icon)
- Event posters support PNG, JPG/JPEG, GIF, WebP, BMP, and AVIF up to 5 MiB per file. Expiry checks use Asia/Kuala_Lumpur time, and completed events remain in history.
- `data/campusevent.txt` — database file (auto-created, loaded on every start)
- `data/campusevent.txt.bak` — previous data file retained before replacement
- `report.txt` — generated daily booking report
- AI chatbot key setup (required for the AI assistant):
  1. Get a free key at https://aistudio.google.com/apikey
  2. Create a file named `config.txt` in this folder with ONE line:
     `GEMINI_API_KEY=your-key-here`
     (the file is git-ignored; on Render the key is set as the
      GEMINI_API_KEY environment variable instead - never commit it)
  3. The AIHelper class reads the key from the environment variable first,
     then config.txt. Without a key or internet the app catches
     AIServiceException and uses the rule-based fallback - everything
     else keeps working.
  4. Every AI reply shown to a user is logged to `ai_log.txt` with a
     [SOURCE: ...] tag (Gemini / rule-based fallback / rejected AI answer).
  5. To test the AI fallback: rename config.txt temporarily and ask the
     chatbot a venue question - answers still appear, tagged as rule-based.
     The fallback checks venue activity, capacity, rental budget and date
     availability; it accepts comma-separated headcounts and common English
     month-name dates, and provides basic booking and paid-event guidance.

## Text data formats

`data/campusevent.txt` is UTF-8, one record per line, with comma-separated
fields and a record type in the first field. This is a simple delimiter format,
not quoted CSV: user-entered commas are stored as semicolons and line breaks as
spaces. Activities and slot lists use `|`.

| Record | Field order |
|---|---|
| `STUDENT` | type, email, name, matricNo, contact, course, organizerStatus, passwordHash |
| `ADMIN` | type, email, name, matricNo, contact, passwordHash |
| `VENUE` | type, id, name, capacity, facilities, activities, availableSlots, rentRequired, rentFee, rentInfo |
| `BOOKING` | type, id, venueId, date, slot, eventName, activity, headcount, paxLimit, organizer, contact, requesterEmail, reason, status, createdAt, poster, teamEvent, teamSize, paymentRequired, fee, paymentInfo, rentRequired, rentFee, rentInfo, rentStatus, rentNote, rentReceipt, rentRejectedAt, rentAttempts |
| `PARTICIPATION` | type, email, bookingId, name, course, joinedAt, reminded, paymentStatus, paymentNote, receipt, paymentRejectedAt, teamCode, year, contact |
| `LEAVEREQ` | type, id, bookingId, email, name, reason, status, createdAt |
| `TEAM` | type, id, bookingId, code, teamName, captainEmail, captainName, maxSize |
| `BROADCAST` | type, text, at, bookingId |
| `CHAT` | type, bookingId, from, text, at |

Student records from older files without a password hash continue to load.
Records written by the previous student-field-order bug are recognized and
loaded with their course, organizer status, and hash in the correct fields.
Password hashes are salted PBKDF2 values; legacy SHA-256 values are verified
once and upgraded on successful login. Saves are written to a temporary file
and replaced atomically when supported; the previous file is copied to `.bak`.
Malformed record lines are reported to the console and skipped so startup can
continue. Back up the data file and its `.bak` before manual edits.

## Authentication and receipt privacy

Successful login, registration, and first-time password setup issue a random
12-hour server-side session in an `HttpOnly`, `SameSite=Strict` cookie. Sessions
are held in a fixed-size Java array, are not persisted, and are invalidated on
logout or password changes. Protected API operations use the authenticated
account and server-side role checks; client-supplied email and role values are
not accepted as identity proof. Authenticated POSTs must be same-origin.

New participant and venue-rental receipts are stored outside `web/`, in a
`private-receipts/` directory beside the configured data file when possible.
If the data file is placed under `web/`, storage is forced outside that public
root. On startup, referenced legacy receipt files are migrated from
`web/uploads/`; direct `/uploads/...`
access is restricted to public event posters. Receipt images are served only
through authenticated endpoints: participants can view their own, organizers
can view participant receipts for their own events and their own rental
receipts, and administrators can review submitted receipts. Keep the data
directory, its `private-receipts/` subdirectory, and `web/uploads/` on
persistent storage when deploying.

## Evaluator setup and deployment storage

Use Java 17 or newer. From the project root, run `javac -d bin CampusEvent.java`
and then `java -cp bin CampusEvent`; the scanner menu can be exited with EOF
while the web server continues running. Java classes are nested in
`CampusEvent.java`; compare the concepts documented in the FOP checklist below
against the course's actual Week 1–10 syllabus during evaluator review.

For deployments, supply a persistent disk and point the Java data-file argument
to its mounted path (the second command-line argument). Without a mounted
persistent disk, container-local data can be lost when a service is recreated.
Public poster uploads use `web/uploads`; private receipts are stored beside the
configured data file. Preserve both locations on persistent storage.
Do not copy `config.txt` or API credentials into the Docker image.

## Testing the AI quickly
- Compile and run: `javac -d bin CampusEvent.java` then `java -cp bin CampusEvent`
- Open http://localhost:8080 and ask the chatbot e.g.
  "where can I hold a workshop for 35 students?"
- Expected: venue recommendations validated against the real venue records;
  a capacity check (a 120-person swimming event suggests split sessions).

## Deploy to Render.com (permanent public website)
1. Push this repo to GitHub
2. Go to https://dashboard.render.com -> New -> Web Service
3. Connect your GitHub repo
4. Settings:
   - Runtime: Java (or use Docker-less build command)
   - Build Command: `./build.sh`
   - Start Command: `java -cp bin CampusEvent`
5. Add Environment Variable: `JAVA_VERSION` = 17 (Render detects system.properties automatically)
6. Deploy — you get a permanent URL like https://campusevent-xxxx.onrender.com
7. Add the AI key: Environment -> `GEMINI_API_KEY` = your key from aistudio.google.com/apikey
   (the server reads GEMINI_API_KEY automatically — no gemini-key.txt needed on the cloud)

## Login
- Students: Sign up first (Student tab) with your @siswa.um.edu.my email
- Staff/admin accounts must already exist in the data file; public staff self-registration is disabled.

## FOP requirements checklist
| # | Requirement | Where |
|---|---|---|
| 1 | Java backend | `CampusEvent.java` (all logic in Java) |
| 2 | GUI frontend connected to backend | `web/index.html` calls the Java HTTP API |
| 3 | Plain arrays + counters, no Collections | array holder classes inside CampusEvent.java |
| 4 | Inheritance and polymorphism | abstract User -> Student, Admin (overridden methods) |
| 5 | Custom exceptions thrown and caught | EventFullException, SlotTakenException, RentUnpaidException, TeamFullException, InvalidInputException, NotFoundException, NotParticipatingException |
| 6 | Data saved to and reloaded from files | FileManager inside CampusEvent.java -> data/campusevent.txt |
| 7 | AI feature | Gemini-powered chatbot (prompt engineering + venue context) with rule-based fallback, plus rule-based venue recommendation engine |
| 8 | Scanner text menu and generated report | `runTextMenu()`; daily report written to `report.txt` |
| 9 | Class count | 28 named Java classes and 1 interface in `CampusEvent.java` |

Concepts visible in the implementation include primitive/reference types,
variables, operators, conditionals, loops, arrays and counters, methods and
parameters, classes/objects/constructors, encapsulation, inheritance,
overriding, polymorphism, custom exceptions, Scanner input, text-file I/O,
string processing, date/time handling, and HTTP networking. The exact Week
1–10 syllabus was not supplied; verify the mapping against the instructor's
course outline before claiming week-by-week coverage.
