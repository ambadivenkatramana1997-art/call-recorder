# Voice Recorder (Android)

A simple, user-initiated microphone voice recorder for Android 10+.

## What it does
- Requests microphone permission at runtime.
- Starts recording only after the user taps **Start recording**.
- Saves an AAC/M4A file in the app-specific Music folder.
- Stops and saves when the user taps **Stop and save**.

## Important limitation
This is a microphone voice recorder, **not a phone-call recorder**. Android and device manufacturers restrict access to cellular and third-party call audio. This project does not attempt to bypass those restrictions, suppress recording announcements, or record calls covertly.

## Build
The GitHub Actions workflow builds a debug APK with JDK 17 and Gradle 8.9.

After a successful workflow run, download the `call-recorder-apk` artifact from the run's Artifacts section.
