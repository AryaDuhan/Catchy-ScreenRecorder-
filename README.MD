# ScreenCam

A simple Android app that captures video of the phone's screen (screencast app) and records external audio.

## Features

- Screen recording with audio capture
- Customizable video quality and format settings
- Quick Settings tile support
- Floating control service
- Multiple output formats (MPEG-4, WebM, 3GPP)
- Configurable storage location

## Screenshots

<div align="center">
  <img src="screenshots/Screenshot_20251115_125052.png" width="200" alt="Main Screen - Start Recording">
  <img src="screenshots/Screenshot_20251115_125123.png" width="200" alt="Recording in Progress">
  <img src="screenshots/Screenshot_20251115_125141.png" width="200" alt="Settings Screen">
  <img src="screenshots/Screenshot_20251115_125201.png" width="200" alt="Notification Shade">
</div>

## Requirements

- Android 5.0 (API level 21) or higher
- Android Studio (for building from source)
- Gradle 8.13 or higher

## Building from Source

### Prerequisites

1. Install [Android Studio](https://developer.android.com/studio)
2. Ensure you have the Android SDK installed
3. Set up your `local.properties` file with your SDK path:
   ```
   sdk.dir=/path/to/your/Android/Sdk
   ```

### Build Steps

1. Clone this repository:

   ```bash
   git clone https://github.com/AryaDuhan/Catchy-ScreenRecorder-.git
   cd Catchy-ScreenRecorder-
   ```

2. Open the project in Android Studio, or build from command line:

   ```bash
   ./gradlew assembleDebug
   ```

3. The APK will be generated at:

   ```
   app/build/outputs/apk/debug/app-debug.apk
   ```

4. For a release build:
   ```bash
   ./gradlew assembleRelease
   ```

## Installation

### From Source

Build the APK as described above and install it on your device:

```bash
adb install app/build/outputs/apk/debug/app-debug.apk
```

### From Releases

Download the latest APK from the [Releases](https://github.com/AryaDuhan/Catchy-ScreenRecorder-/releases) page and install it on your device.

## How to Use

### Starting a Recording

1. **Launch the app** and click the **START** button to begin recording

   <img src="screenshots/Screenshot_20251115_125052.png" width="300" alt="Main Screen - Start Recording" >

2. **Grant the necessary permissions** when prompted:

   - Screen recording permission
   - Audio recording permission
   - Storage permission

3. **Minimize the app** by pressing the device home button (Do **not** press the device back button)

4. **Perform the actions** you want to record

### During Recording

While recording, you'll see:

- A **recording indicator** in the status bar
- The app interface showing **"STOP RECORDING"** button
- A **notification** in the notification shade with recording controls

<img src="screenshots/Screenshot_20251115_125123.png" width="300" alt="Recording in Progress" >

<img src="screenshots/Screenshot_20251115_125201.png" width="300" alt="Notification Shade - Recording Active" >

**Note:** The "current path" shown at the top of the screen when recording starts indicates where your recording will be saved.

### Stopping a Recording

5. **Return to the app** and press the **STOP RECORDING** button, or tap the **STOP** button in the notification

### Customizing Settings

6. **[Optional]** Adjust audio/video settings in Settings to optimize quality for your device:

   - Video resolution, format, bitrate, and frame rate
   - Audio source and encoder
   - Storage location

   <img src="screenshots/Screenshot_20251115_125141.png" width="300" alt="Settings Screen" >

## Permissions

The app requires the following permissions:

- `RECORD_AUDIO` - To capture audio during screen recording
- `POST_NOTIFICATIONS` - To show recording status notifications
- `FOREGROUND_SERVICE` - To run the recording service in the foreground
- `FOREGROUND_SERVICE_MEDIA_PROJECTION` - For screen capture functionality
- `SYSTEM_ALERT_WINDOW` - For floating control window (optional)

## Project Structure

```
ScreenCam/
├── app/
│   ├── src/
│   │   └── main/
│   │       ├── java/com/mystudio/screencam/
│   │       │   ├── activities/
│   │       │   └── services/
│   │       ├── res/
│   │       └── AndroidManifest.xml
│   └── build.gradle
├── build.gradle
├── settings.gradle
└── gradle/
    └── wrapper/
```

## Contributing

Contributions are welcome! Please feel free to submit a Pull Request.

## License

This project is licensed under the MIT License - see the [LICENSE](LICENSE) file for details.
