# Notes

## Home button

Setting this app as the default home app is not enough. Google TV Home declares its home
screen with priority 2, and Android caps installed apps at 0, so Google's always wins. ADB
cannot turn off only that screen either: "Shell cannot change component state".

The working setup leaves Google TV Home on and uses `HomeKeyService`, an accessibility
service in this app. It catches the Home key and opens this launcher. If Google's home
screen opens some other way, it reopens this launcher. It handles no other key and has no
access to screen content.

```powershell
adb shell settings put secure enabled_accessibility_services com.nathans.home/com.nathans.home.HomeKeyService
adb shell settings put secure accessibility_enabled 1
adb shell pm disable-user --user 0 com.google.android.tungsten.setupwraith
```

The first command replaces any accessibility services already on. Check with
`adb shell settings get secure enabled_accessibility_services` and, if there are some, list
them all separated by colons.

The last command turns off Google's setup app, which takes over Home if Google TV Home is
ever off. The service has only been tested with it off.

To undo, run `adb shell settings delete secure enabled_accessibility_services` and
`adb shell pm enable com.google.android.tungsten.setupwraith`.

### Test results

- Real remote on an onn 4K Streaming Device: Home went straight to this launcher, with no
  flash of Google's screen, and the weather voice answer appeared.
- `adb shell input keyevent 3` skips the key filter, so it only tests the fallback. Google's
  screen opens first and is replaced 0.1 to 0.6 seconds later.
- Real remote on an onn 4K Streaming Box: Home and the weather voice answer both work.
- Restart (4K Streaming Device): the service starts by itself. Google's home screen opened
  first and was replaced by this launcher 1.7 seconds later.
- After a restart the first weather request can fail because Wi-Fi is not up yet. Version
  1.12 retries after 10 seconds, then less often, instead of waiting 20 minutes.

## Why Google TV Home stays on

The first version turned off `com.google.android.apps.tv.launcherx` completely. That broke
weather answers by voice: the Assistant heard the question, but it shows the answer in
`.gemini.chat.ChatActivity`, a screen inside that app, and the log showed
`ActivityNotFoundException`.

One TV dropped off Wi-Fi around the time the setup app was turned off, and came back by
itself. The cause is unknown. It did not happen on the second TV.

## Design decisions

- Wallpaper and weather are AGSL shaders drawn at low resolution and scaled up, updating on
  alternate frames. The onn's graphics chip manages about 30 fps this way.
- Glass tiles are worked out once per app and stored as bitmaps, so they cost little to draw.
- Dark logos on light banners are lightened so they stay readable on dark glass.
- A Now Playing card and a Nuvio recommendations row were built, then removed.

## Not tested

Hide and Uninstall.
