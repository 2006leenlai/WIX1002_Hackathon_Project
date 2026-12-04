#!/usr/bin/env bash
# Render.com build command: ./build.sh
echo "Compiling CampusEvent..."
javac -d bin CampusEvent.java
if [ $? -ne 0 ]; then
  echo "BUILD FAILED"
  exit 1
fi
echo "Build OK"
