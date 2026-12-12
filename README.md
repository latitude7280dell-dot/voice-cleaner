# Voice Cleaner — Real-Time Noise Reducer

A small Android app that captures microphone audio, applies Android's built-in NoiseSuppressor effect when the device supports it, and routes the processed audio to the selected output. Headphones are strongly recommended to avoid acoustic feedback.

## Build an APK

The GitHub Actions workflow **Android APK** builds a debug APK on every push to the default branch and for pull requests. Download it from the workflow run's **Artifacts** section (`voice-cleaner-debug-apk`).

To build locally, open this project in Android Studio (JDK 17, Android SDK 35) or run:

```bash
gradle wrapper --gradle-version 8.7
./gradlew assembleDebug
```

On Windows use `gradlew.bat assembleDebug`. The APK is written to `app/build/outputs/apk/debug/app-debug.apk`.

## Notes

- Grant microphone permission when prompted.
- Use headphones; speaker playback can feed back into the microphone.
- Noise suppression is provided by the Android device's audio-effect implementation. Availability and quality vary by device.
- This is a live monitor/noise-suppression starter app, not a studio-grade denoiser or a standalone audio-file cleaner.
