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
- `data/campusevent.txt` — database file (auto-created, loaded on every start)
- `gemini-key.txt` — AI chatbot key (NOT included — get a free key at https://aistudio.google.com/apikey and save it as `gemini-key.txt` next to CampusEvent.java)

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
- Staff: sign up with your @um.edu.my email, then login with just the email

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
