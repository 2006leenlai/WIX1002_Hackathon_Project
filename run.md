# How to run CampusEvent from VS Code

## Easiest: double-click `run.bat`
It compiles `CampusEvent.java` and starts the server, then opens http://localhost:8080 automatically.

## From the VS Code terminal
1. Terminal menu -> New Terminal
2. Run:
   javac -d bin CampusEvent.java
   java -cp bin CampusEvent
3. Open http://localhost:8080

## Project layout
- CampusEvent.java — ALL Java code in one file (sections marked with //====)
- web/ — frontend (index.html, app.js, styles.css, manifest.json, icon)
- data/campusevent.txt — the database file (auto-created, loaded on every start)
- gemini-key.txt — AI chatbot key (do not share/commit; get a free key at aistudio.google.com/apikey)
