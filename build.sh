#!/usr/bin/env bash
set -e
echo "Checking for JDK..."
if ! command -v javac >/dev/null 2>&1; then
  echo "JDK not found - installing OpenJDK 17..."
  apt-get update -qq && apt-get install -y -qq openjdk-17-jdk-headless
fi
echo "Compiling CampusEvent..."
javac -d bin CampusEvent.java
if [ $? -ne 0 ]; then
  echo "BUILD FAILED"
  exit 1
fi
echo "Build OK"
