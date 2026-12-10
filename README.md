# CampusEvent — Universiti Malaya Venue Booking & Event Platform

**WIX1002 Fundamentals of Programming (FOP) | Group 70-DS4 | Track 2: Campus Life & Student Services**

CampusEvent is a centralised platform for discovering campus events, reserving venues and managing student participation. It combines a Java backend, a web-based graphical user interface and a Scanner-based console menu. The project supports SDG 4 (Quality Education) and SDG 11 (Sustainable Cities and Communities).

**Live website:** https://campusevent-av8y.onrender.com/

## 1. Quick start for evaluators

### Requirements

- Java Development Kit (JDK) 17 or newer, with `java` and `javac` available in the terminal.
- A modern web browser.
- Internet access and a Gemini API key for live AI responses (optional for the rule-based fallback).

Extract the submitted ZIP and keep its folder structure, including the supplied `data/campusevent.txt` demonstration data file.

### Windows: easiest method

Double-click `run.bat`. It compiles the Java source, opens the browser and starts the application. Refresh the browser if it opens before the server is ready. Keep the terminal running while using the website.

### Manual execution (VS Code or another terminal)

From the project root:

```bash
javac --release 17 -d bin CampusEvent.java
java -cp bin CampusEvent
```

Open **http://localhost:8080**.

On Linux/macOS, `bash run.sh` is another option. No external Java libraries, database server or npm installation are required to run the application.

To select a different port and local data file, for example for isolated testing:

```bash
java -cp bin CampusEvent 8081 data/demo_test.txt
```

Open http://localhost:8081 for this instance. A newly created data file has default seed records rather than the bundled demonstration account.

### Demonstration accounts

| Role | How to access |
|---|---|
| Student / Participant | Select **Student**, sign up using an `@siswa.um.edu.my` email address and set a password. |
| Event Organiser | Log in as a student and submit a venue booking request through the Venues tab. |
| Administrator | Select **Staff / Admin** and log in using email `admindemo@um.edu.my` and password `hihihi` with the bundled local demonstration data file. |

**Local demonstration credentials — private evaluator submission only.** Public administrator self-registration is disabled. The online deployment has its own application data and may use different credentials; obtain its password privately from the group.

Use fictional student details and dummy payment receipts during testing. Do not publish this evaluator copy of the README, administrator passwords, API keys or private user records. Keep the bundled data file for the evaluator demonstration; deleting it creates a different default administrator account.

## 2. Main features

| User | Functionality |
|---|---|
| Student / Participant | Browse and filter events and venues, register for events, create or join teams, view calendar reminders, submit payment receipts and request withdrawal. |
| Event Organiser | Book venues, configure event details and participant limits, upload posters, manage participants and teams, verify payments, process withdrawal requests and communicate with administrators. |
| Administrator | Review and approve or reject booking requests, add or edit venues, configure available slots and rental fees, verify venue rental payments and communicate with organisers. |
| AI Assistant | Recommend suitable venues using actual venue records, event requirements and booking availability; provide basic booking and paid-event guidance. |

Business rules include booking conflict checks, venue capacity validation, prevention of duplicate registrations, team capacity checks and rejection of disabled or expired booking slots. Booking time checks use the Asia/Kuala_Lumpur time zone. Completed events remain accessible in history.

The web interface is the primary interface for authenticated student, organiser and administrator workflows.

## 3. Scanner-based console menu

The console menu and web server share the same `DataStore` and `CampusEventService` instances.

| Option | Function |
|---|---|
| 1 | List all venues. |
| 2 | Search venues by minimum capacity. |
| 3 | Submit a sample venue booking request. |
| 4 | Retrieve bookings by requester email. |
| 5 | Ask the AI venue assistant. |
| 6 | Generate today's booking report in `report.txt`. |
| 0 | Close the console menu while the web server continues running. |

The console is a simplified academic demonstration. Option 3 uses tomorrow's date and a predefined time slot and activity type. Full booking configuration and authenticated user-role operations are available through the web interface. The console does not implement the same account authentication as the website and should be accessible only to trusted local evaluators or operators.

Option 6 lists bookings scheduled for the current Malaysian date, including event name, time slot, booking status and participant count. A report with zero bookings is valid if no bookings are scheduled for today.

## 4. AI assistant setup and testing

### Enable live Gemini responses

1. Obtain a Gemini API key from [Google AI Studio](https://aistudio.google.com/apikey).
2. Create a file named `config.txt` in the project root.
3. Add the following line, replacing the placeholder with your own key:

```text
GEMINI_API_KEY=YOUR_API_KEY
```

4. Start or restart CampusEvent, log in as a student and open the website chatbot. Alternatively, use console option 5.

`AIHelper` checks the `GEMINI_API_KEY` environment variable first and then reads `config.txt`. The configuration file is excluded from GitHub by `.gitignore`. Never commit or distribute real API credentials.

### AI implementation

- `AIHelper.ask(String prompt)` communicates with Google Gemini using Java's `HttpURLConnection`.
- JSON requests and responses are handled using String-based construction and parsing without external JSON libraries.
- The system prompt and venue context provide current venue information to the AI service.
- `geminiAnswerIsValid()` checks venue recommendations against actual records. Unsuitable answers can be replaced with rule-based suggestions.
- `AIServiceException` is caught when the AI service is unavailable, and `ruleFallback()` provides alternative responses without stopping other application features.
- The fallback considers activity suitability, participant capacity, rental budget and date availability. It supports comma-separated headcounts, common English month-name dates and basic procedural guidance.

### Suggested AI test questions

| Question | Expected behaviour |
|---|---|
| Recommend a venue for a workshop with 35 students. | Recommend suitable venues with sufficient capacity, based on existing records. |
| Where can five students hold a meeting? | Interpret the participant count and suggest suitable venues. |
| Recommend a venue within a rental budget of RM50. | Consider the rental budget when recommending venues. |
| How do I book a venue? | Provide booking guidance. |
| Recommend a swimming venue for 10,000 participants. | Avoid recommending an unsuitable or undersized venue as a single-session solution. |

### Test the fallback without an API key

Stop the local application, temporarily rename `config.txt`, and ensure the `GEMINI_API_KEY` environment variable is not set in the test environment. Restart the application and ask a venue question. The website should display a rule-based answer, or the console should display an AI-unavailable message followed by alternative suggestions. Restore your configuration after testing.

### AI response logging

`AIHelper.logReply()` appends the final displayed AI responses to `ai_log.txt`, including:

- Timestamp and response source (Gemini, rule-based fallback or rule-based venue validation).
- User prompt and final displayed response.

The logging mechanism sanitises recognised sensitive credential patterns. Do not enter real passwords, API keys or confidential data into the chatbot. Logging can be affected by file-writing failures.

## 5. Project structure

| File / directory | Purpose |
|---|---|
| `CampusEvent.java` | Java backend containing 33 classes (including nested classes) and one interface. |
| `web/index.html` | Web interface structure. |
| `web/app.js` | Frontend interactions, HTTP API requests and dynamic content. |
| `web/styles.css` | Website layout and styling. |
| `web/manifest.json`, `web/sw.js` | Progressive Web App configuration and service worker. |
| `web/uploads/` | Public event poster storage; older bundles may also contain legacy receipt files. |
| `data/campusevent.txt` | Central UTF-8 text data file. |
| `data/campusevent.txt.bak` | Previous data file retained before replacement, generated during saving. |
| `data/private-receipts/` | Default private payment receipt directory, created as needed. |
| `config.txt` | Local Gemini API configuration, created by the evaluator and excluded from Git. |
| `ai_log.txt` | Generated AI response log. |
| `report.txt` | Generated daily booking report. |
| `run.bat`, `run.sh`, `build.sh` | Local execution and build scripts. |
| `Dockerfile` | Java 17 container build and deployment configuration. |

### Backend design

- `CampusEvent`: entry point and Scanner menu.
- `CampusEventService`: shared business logic and venue recommendation rules.
- `DataStore`: fixed-size object arrays, integer counters, searching and capacity checks.
- `FileManager`: text file storage, loading and backup creation.
- `User`, `Student`, `Admin`: abstract parent class and subclasses demonstrating inheritance and method overriding.
- `Server` and `StaticHandler`: Java HTTP server, API request handling, authenticated sessions and frontend resources.
- `AIHelper`: Gemini API integration and response logging.
- `DataStore.Snapshot`: captures array state for rollback in supported operations.

The frontend communicates with Java's built-in `HttpServer` using the JavaScript Fetch API, HTTP requests and JSON responses. Application business rules are implemented in Java.

## 6. Text data formats and persistence

`data/campusevent.txt` uses UTF-8 encoding, with one record per line. Fields are separated by commas and the first field identifies the record type. This is a simple delimiter format rather than quoted CSV: user-entered commas become semicolons and line breaks become spaces. Multiple activities and configured time slots use the pipe (`|`) separator.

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

Illustrative venue record:

```text
VENUE,6,Seminar Room,40,Projector;Whiteboard,Workshop,08:00-10:00,false,0.0,
```

An empty venue slot field means all standard time slots are enabled. Team membership uses `PARTICIPATION` records with negative booking IDs representing team IDs. Chat sender roles in the current version are stored as `admin` or `student`, derived from the authenticated session.

Older student records without password hashes and records affected by the previous student field-order issue are supported. Passwords are stored as salted PBKDF2 hashes, and supported legacy SHA-256 hashes are upgraded after successful login.

`FileManager.save()` writes records to a temporary file, retains a backup and replaces the original file atomically when supported. `FileManager.load()` reconstructs objects and counters at startup and skips malformed records. For supported service operations, `persistOrRollback()` restores the previous array state and affected attributes when saving fails.

To demonstrate persistence, create a fictional record, stop Java using `Ctrl+C`, restart the application with the same data file and verify that the record is retained. Back up the data file before manual changes.

## 7. Authentication and upload privacy

- The web server issues random server-side sessions stored in a fixed-size array, with a 12-hour lifetime and `HttpOnly`, `SameSite=Strict` cookies. Sessions are not persisted across restarts. Logout revokes the current session, and password changes invalidate relevant sessions.
- Protected web API operations validate account identity and role on the server; authenticated POST requests require the same origin.
- Booking chat is restricted to the booking requester and administrators. The backend determines the sender role from the authenticated session.
- Payment receipts are stored outside the public web directory, normally beside the configured data file in `private-receipts/`. Referenced legacy receipts are migrated where possible. Authenticated receipt endpoints enforce ownership and role checks.
- Public event posters support PNG, JPG/JPEG, GIF, WebP, BMP and AVIF, up to 5 MiB per file.

These are protections for the academic prototype, not a claim of production-grade security. Independent university identity verification, administrator provisioning and account recovery require further strengthening before a real-world rollout. Use fictional records in demonstration environments.

## 8. Deployment on Render

The supplied `Dockerfile` uses a Java 17 JDK image and compiles `CampusEvent.java`. To deploy a demonstration instance:

1. Connect the GitHub repository to a Render Web Service.
2. Select the Docker runtime and the repository's `main` branch (or the intended release branch).
3. Use the supplied `Dockerfile` and default project-root build context.
4. Set `GEMINI_API_KEY` in the service's environment variables if live AI responses are required.
5. Deploy the selected commit and open the service URL.

The Java server uses the host's `PORT` environment variable when no explicit port argument is supplied. Do not include local `config.txt` or API credentials in the Docker image.

Cloud persistence depends on the hosting configuration. Without persistent storage, container-local application data and uploads can be lost on restart or redeployment. A persistent deployment must preserve the configured data file, its backup, private receipts and public poster uploads. The data file path can be supplied as the second Java command-line argument after the port.

## 9. FOP requirements checklist

| # | Requirement | Implementation / evidence |
|---|---|---|
| 1 | Backend written in Java | `CampusEvent.java`: business logic, storage, HTTP server and AI integration. |
| 2 | GUI frontend connected to the backend | `web/index.html` and `web/app.js`: Fetch API communicating with Java `HttpServer`. |
| 3 | Plain arrays with counters (no Collections) | `DataStore`: nine application object arrays, integer counters and loop-based operations; `SessionManager` uses an additional fixed-size array. |
| 4 | Inheritance and polymorphism | Abstract `User` class, `Student` and `Admin` subclasses, overridden methods and common `User[]` storage. |
| 5 | Custom exceptions thrown and caught | `CampusEventException` and nine subclasses, including `AIServiceException`; separate API security exception handling. |
| 6 | Data saved to and reloaded from files | `FileManager.save()` and `load()`, `campusevent.txt` and backup creation. |
| 7 | AI feature | `AIHelper.ask(String prompt)`, `HttpURLConnection`, manual JSON processing and venue recommendation validation. |
| 8 | All planned features working | Main student, organiser and administrator workflows are implemented; see the project report and video demonstration for execution evidence. |
| 9 | Minimum 10 Java classes | 33 Java classes (including nested classes) and one interface. |
| 10 | Scanner-based text menu | `CampusEvent.runTextMenu()` demonstrates input, searching, sample booking, AI assistance and reporting. |
| 11 | Report generation and file output | Console option 6 generates `report.txt`. |
| 12 | AI configuration and fallback mechanism | `config.txt` or `GEMINI_API_KEY`, `AIServiceException` and `ruleFallback()`. |
| 13 | AI response logging | `AIHelper.logReply()` records displayed responses and their sources in `ai_log.txt`. |
| 14 | Authentication and data protection | Password hashing, server-side sessions, role checks, private receipt storage and rollback for supported operations. |

Java Fundamentals concepts demonstrated include variables, primitive and reference types, operators, selection statements, loops, arrays, counters, methods, parameters, searching, sorting, String manipulation, classes, objects, constructors, encapsulation, inheritance, polymorphism, exception handling, Scanner input and text-file I/O. Additional Java features support HTTP networking, session management and synchronisation. The project report provides detailed examples of these concepts.

## 10. Current limitations and future development

CampusEvent is an academic prototype. The console provides a simplified demonstration, while the website supports the main user-role operations. The generated report covers the current date only. Fixed-capacity arrays and text file storage are retained to satisfy the FOP coding restrictions. Future development may include stronger identity verification, automated payment verification, expanded reporting, an interactive campus map, improved AI recommendations and database-backed storage for a production version.

## 11. Project team

**Group 70-DS4 — Universiti Malaya, Faculty of Computer Science and Information Technology.**

See the submitted project report for individual contributions, UML diagrams, implementation details, screenshots and references.
