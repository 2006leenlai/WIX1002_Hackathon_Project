#!/usr/bin/env bash
# CampusEvent - compile and run (Linux / Codespaces / macOS)
cd "$(dirname "$0")"
echo "Compiling Java backend..."
javac -d bin CampusEvent.java
if [ $? -ne 0 ]; then
  echo "COMPILE FAILED - check the errors above"
  exit 1
fi
echo "Compile OK. Starting server at http://localhost:8080"
echo "Opening the website in your browser... (Keep this terminal running.)"
java -cp bin CampusEvent
