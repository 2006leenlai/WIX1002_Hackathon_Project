# How to run CampusEvent from VS Code

## Easiest: double-click `run.bat`
It compiles the single Java file (`src/campusevent/CampusEvent.java`) and starts the server, then opens http://localhost:8080 automatically.

## From the VS Code terminal
1. Terminal menu → New Terminal
2. Run:
   javac -d out src\campusevent\CampusEvent.java
   java -cp out campusevent.CampusEvent 8080
3. Open http://localhost:8080

## Project layout
- src/campusevent/CampusEvent.java  — ALL Java code in one file (sections marked with //====)
- web/                              — frontend (index.html, app.js, styles.css, manifest.json, icon)
- data/campusevent.txt              — the database file (auto-created, loaded on every start)
- gemini-key.txt                    — AI chatbot key (do not share/commit)

## Login
- Students: Sign up first (Student tab) with your @siswa.um.edu.my email
- Staff: sign up with your @um.edu.my email, then login with just the email
