# Call Recorder

A native Android app that monitors cellular call state and starts a microphone recording when an incoming call transitions from RINGING to OFFHOOK. Recording stops when call state becomes IDLE. Outgoing-call recording is disabled by default with `RECORD_OUTGOING = false` in `CallMonitorService`.

## Important audio limitation

This app records with `MediaRecorder.AudioSource.MIC`; it does not use privileged call-audio capture APIs. On Android 10+, Android restricts direct access to cellular call audio. The other person is captured only when call audio is played through the phone speaker and picked up by the microphone. Results depend on device, Android version, audio routing, and microphone availability. This app cannot guarantee that both sides will be recorded on every phone or call.

Record calls only with the consent of everyone on the call. Recording announcements and legal requirements vary by location and carrier. This app does not hide recording activity or bypass device restrictions.

## Features

- Auto-record switch; requests microphone, phone-state, and Android 13+ notification permissions.
- Foreground microphone service monitors calls with TelephonyCallback (Android 12+) or PhoneStateListener (older versions).
- Incoming calls start recording after RINGING -> OFFHOOK; IDLE stops and finalizes the file.
- AAC in MPEG-4, 96 kbps, 44.1 kHz.
- MediaStore with IS_PENDING while recording; no broad storage permission.
- Android 12+: `Recordings/CallRecordings`; Android 10–11: `Music/CallRecordings`.
- Compose screen lists recordings with Play, Stop, and Delete and refreshes every two seconds.

## Install

1. Open the successful GitHub Actions run.
2. Under **Artifacts**, download `call-recorder-apk`.
3. Extract the ZIP and open `app-debug.apk` on your Android phone.
4. Allow installation from the browser or file manager if prompted.
5. Open **Call Recorder**, turn on **Auto-record**, and grant the requested permissions.
6. Use speakerphone if you need the microphone to pick up the other caller, and obtain everyone's consent.

## Build

GitHub Actions builds a debug APK with JDK 17 and Gradle 8.9. Android Studio and a Gradle wrapper JAR are not required. Push to `main` or run the workflow manually from Actions.

## Platform behavior

Android may restrict microphone use during cellular calls depending on device and OS behavior. A foreground service does not grant privileged access to call downlink audio. If the microphone is unavailable during a call, the app will show a status notification and will not produce a usable recording.
