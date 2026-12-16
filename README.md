# Elena Launcher

Simple Smart TV-style launcher for Android phones. Keypad, gamepad and touch friendly.

- Home: clock, quick buttons (Wi-Fi toggle, VR, Wallpaper, Update, Settings), then categories stacked downward: **Favourites** (with a + Add button) and **All apps**.
- **VR mode**: screen split in two. Right = real UI, left = copy of the right. Each eye shows a portrait view by default.
- **VR settings** (same list and order as ElenaKodi and Shadow Explorer): eye distance, vertical shift, horizontal shift, UI size, system zoom, system view resize (horizontal both/right/left, vertical both/up/down), left/right eye vertical and horizontal, Reset calibration. Launcher extras (ratio, keypad mapping) are below Reset calibration. A yellow frame of each eye is shown while the VR settings are open, to match your goggles.
- **Keypad mapping**: assign gamepad/keypad buttons to launcher actions.
- **VR mirror for other apps (experimental)**: put an app on the right in split-screen, left becomes a copy.
- Wallpaper: gradients or a photo from an in-app gallery.
- Wi-Fi: one tap on/off (app targets SDK 28 so Android still allows this).
- Self update from GitHub Releases.

## Default gamepad buttons

| Button | Action |
|---|---|
| D-pad / left stick | Move focus |
| A / OK | Select |
| B | Back |
| Y / Menu / long press | App menu |
| X | Toggle Wi-Fi |
| START | Settings |
| SELECT | Toggle VR mode |
| L1 / R1 | Page up / down |

All except D-pad, A/OK and Back can be changed in Settings > Keypad mapping.

## Download

https://github.com/shadowakira88-lgtm/elenalauncher/releases/latest/download/ElenaLauncher.apk

Every push to `main` is built by GitHub Actions and published as a new Release.
