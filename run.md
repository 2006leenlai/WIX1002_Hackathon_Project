# How to run CampusEvent from VS Code

## Easiest: double-click `run.bat`
It compiles the Java code and starts the server automatically.
Then open http://localhost:8080 in your browser.

## From the VS Code terminal
1. Terminal menu → New Terminal
2. Run:
   javac -d out src\campusevent\*.java
   java -cp out campusevent.Server 8080
3. Open http://localhost:8080

## Login
- Students: Sign up first (Student tab) with your @siswa.um.edu.my email
- Staff: sign up with your @um.edu.my email, then login with just the email
