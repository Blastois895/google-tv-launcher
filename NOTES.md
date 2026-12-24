# Notes

## Home button

Setting this app as the default home app is not enough. Google TV Home declares its home
screen with priority 2, and Android caps installed apps at 0, so Google's always wins.

What works is turning off two Google apps:

```powershell
adb shell pm disable-user --user 0 com.google.android.apps.tv.launcherx
adb shell pm disable-user --user 0 com.google.android.tungsten.setupwraith
```

The second is Google's setup app, which takes over Home when the first is off. To undo,
run `adb shell pm enable <package>` for each. Nothing is deleted.

One TV dropped off Wi-Fi around the time the setup app was turned off, and came back by
itself. The cause is unknown. It did not happen on the second TV.

## What turning off Google TV Home breaks

- **Some voice answers, including weather.** The Assistant hears the question but shows
  the answer in `.gemini.chat.ChatActivity`, a screen inside Google TV Home. With that app
  off, the log shows `ActivityNotFoundException`.
- **Probably** the on-screen Google Home panel, profiles, kids mode and recommendations.

ADB cannot turn off only Google's home screen: "Shell cannot change component state".

## Home button helper (experimental, not yet tested)

`HomeKeyService` is an accessibility service meant to let Google TV Home stay on, so voice
answers work, while Home still opens this launcher. It catches the Home key, and also
reopens this launcher if Google's home screen appears. It handles no other key and has no
access to screen content. It does nothing until it is turned on in accessibility settings.

## Design decisions

- Wallpaper and weather are AGSL shaders drawn at low resolution and scaled up, updating on
  alternate frames. The onn's graphics chip manages about 30 fps this way.
- Glass tiles are worked out once per app and stored as bitmaps, so they cost little to draw.
- Dark logos on light banners are lightened so they stay readable on dark glass.
- A Now Playing card and a Nuvio recommendations row were built, then removed.

## Not tested

Hide, Uninstall, and how the TV starts up after a restart.
