@echo off
title CampusEvent Server
cd /d "%~dp0"
echo Compiling Java backend...
javac -d out src\campusevent\CampusEvent.java
if errorlevel 1 (
  echo COMPILE FAILED - check the errors above
  pause
  exit /b 1
)
echo Compile OK. Starting server at http://localhost:8080
echo Opening the website in your browser...
echo (Keep this window open while using the app. Press Ctrl+C to stop.)
start "" http://localhost:8080
java -cp out campusevent.CampusEvent 8080
echo.
echo NOTE: If you saw "Address already in use", the server is already
echo running - the website is open at http://localhost:8080
pause
