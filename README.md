# Ad-free Google TV launcher

A home screen for Google TV boxes with no ads, recommendations or sponsored rows.
Built for onn 4K devices on Android 14; needs Android 13 or newer.

![Apps folder](apps-folder.png)

## What it does

- A main row of up to four apps, plus a folder that holds everything else
- Hold OK on an app to move, hide or uninstall it, or see its info
- Digital clock with local weather, set by ZIP code
- Large frameless analog clock
- Flowing wallpaper that picks up the highlighted app's colour, with rain, snow, fog,
  sun, cloud, lightning and star scenes that can follow the local weather
- Dark liquid glass tiles

No ads or tracking. The only service it contacts is Open-Meteo, for weather. It sends the
ZIP code there to look up the location.

## Build

Needs Windows PowerShell 7, JDK 17 (`JAVA_HOME` set), and the Android SDK with platform 34
and build-tools 34.0.0. There is no Gradle. Signing uses the standard Android debug key at
`%USERPROFILE%\.android\debug.keystore`.

```powershell
.\launcher\build.ps1
```

## Install

Turn on ADB debugging on the TV, then:

```powershell
adb connect <tv-ip>:5555
adb -s <tv-ip>:5555 install -r .\launcher\home.apk
```

See [NOTES.md](NOTES.md) for making the Home button open it, and what that affects.
