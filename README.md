# EZ Wallpaper

A live wallpaper that shows your own photos and changes them by itself. Built from the Fast Gallery code, but a separate app with its own ID (`com.eazaz.ezwallpaper`), so both can be installed side by side.

It can only **read** photos. It has no permission to change or delete files, and no internet access.

## Features (version 1.1)
- Use whole folders or single photos; shuffle with no repeats until every photo has been shown, or folder order
- **Full photo** without cropping (empty space: Colour blend or Blurred copy) or Fill screen; can be set per photo
- **Liquid Battery**: colour fills the photo up to the battery level, red when low. Four styles: Glow, Photo colour, Minimal, Subtle
- **Broken Glass**: hits at 20, 45 and 80 unlocks, cracks grow in between, repaired at midnight
- **Power Up**: neon light show when the charger is plugged in while the home screen is visible
- **Home screen text**: clock, date, battery and unlocks, each with its own switch; position, size, thickness, colour (Auto reads the photo), English or Bangla
- Change by timer (30 seconds to 24 hours), on unlock, or double-tap; triple-tap opens the photo in Fast Gallery
- Time between liquid animations and between unlock changes can be set, also to "every time"
- Dim, blur, photo position, app colours by hex code

## How it saves battery
- A picture is drawn once, then nothing runs. Effects move for about 3 seconds and stop.
- No background timers: the time is checked when the home screen appears.
- The clock is redrawn once a minute, and only while the home screen is visible.
- The wallpaper runs in its own small process (`:wall`), without the gallery part.
- No motion in Battery Saver. Settings → Battery check shows how much work was done today.

## Build the APK with GitHub
1. Create a new **private** repository, e.g. `EZWallpaper`. Keep it private: it contains your signing key.
2. Upload **all files and folders** from this project, including the hidden `.github` folder.
3. Open the **Actions** tab. "Build APK" starts by itself (about 5–10 minutes).
4. Green tick → open the run → **Artifacts** → **EZWallpaper-apk** (a zip with the APK inside).

If `.github` did not upload: **Add file → Create new file**, name it `.github/workflows/build.yml` and paste the content of that file.

## Code map
- `wall/WallService.kt` – the live wallpaper: when to change, draw and sleep
- `wall/Effects.kt` – Liquid Battery, Broken Glass, Power Up
- `wall/HomeText.kt` – clock and other text, and its readable colour
- `wall/Composer.kt` – full photo, colour blend, blurred copy, blur, dim
- `wall/WallStore.kt` – photo list and timing rules
- `data/MediaIndex.kt` – finds folders and photos through Android's media index
- `ui/` – the app screens
