# CampusEvent — FOP Project (Track 2: Campus Life & Student Services)

Venue booking + event participation platform for Universiti Malaya.

- **Backend:** Java only (all business rules, data storage, file I/O, exceptions)
- **Frontend:** HTML/CSS/JavaScript (allowed by the rules: "Frontend: any tool")
- **Connection:** the frontend calls the Java HTTP backend; ALL processing happens in Java

## How to run (short instructions for the report/zip)

1. Compile:
   ```
   javac -d out src/campusevent/CampusEvent.java
   ```
2. Run (from the `fop-project` folder so it finds `web/` and `data/`):
   ```
   java -cp out campusevent.CampusEvent 8080
   ```
3. Open `http://localhost:8080` in any browser.

Data is stored in `data/campusevent.txt` (created and seeded on first run,
reloaded on every restart — delete the file to reset to seed data).

Login: any `...@siswa.um.edu.my` email. Admin: `admin@um.edu.my`.

## Requirement mapping (report checklist)

| # | Requirement | Where |
|---|---|---|
| 1 | Java backend | `src/campusevent/CampusEvent.java` (single file, all classes inside as static inner classes) |
| 2 | GUI frontend connected to backend | `web/index.html` calls `/api/...` endpoints |
| 3 | Plain arrays + counters, no Collections | `DataStore.java` (Venue[], Booking[], ... with int counters) |
| 4 | Inheritance & polymorphism | `User` (abstract) → `Student`, `Admin`; overridden `describeRole()`, `toFileString()`, `typeCode()` |
| 5 | Custom exceptions | `CampusEventException` + `EventFullException`, `SlotTakenException`, `InvalidInputException`, `NotFoundException`, `NotParticipatingException` — thrown in `CampusEventService`, caught in `Server.handlePost` |
| 6 | File I/O, reload on restart | `FileManager.save()/load()`, `data/campusevent.txt` |
| 7 | AI feature | `CampusEventService.recommend()` — rule-based scoring engine (activity fit 40 + capacity fit 35 + free schedule 25), ranked results with reasons |

## Business rules

- Booking: venue must fit headcount; slot+venue+date unique unless earlier request rejected; admin approves → broadcast to all students.
- Participate: name + course required; limited to organizer's `paxLimit`; full → `EventFullException` ("Sorry, we are full!").
- Leave: requires a reason; only takes effect when the organizer approves.
- Data file format: one record per line, TYPE first field (`VENUE,` `BOOKING,` `STUDENT,` `ADMIN,` `PARTICIPATION,` `LEAVEREQ,` `CHAT,` `BROADCAST,`).
