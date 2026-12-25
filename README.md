# ATLAS OSINT

ATLAS OSINT is currently a clean Android application shell.

## Current state

- Keeps the Android application identity, launcher entry point, Gradle project, and GitHub Actions build workflow.
- Removes all configured sources, collection and parsing logic, timeline storage and display, rating logic, and feature-specific tests.
- The app opens to a minimal placeholder screen. No network collection or background activity runs.

New functions will be added individually on top of this clean foundation.

## Build

GitHub Actions builds the debug APK on pushes to main and refactor/empty-shell, pull requests, and manual dispatch.
