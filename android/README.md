# Sticker Studio for Android

The website inside a small app, so a whole pack, still or moving, goes into WhatsApp with one button. Plain Java, no libraries, Android 7 or newer.

**The app has no internet permission.** Android itself stops it from sending a photo anywhere. Links open in the browser.

## Install the test APK on a phone

1. On the phone, open the repository's **Releases** page and the prerelease **android-test**. Download `sticker-studio-test.apk`.
2. Open the file. Android warns about apps from outside the Play Store and asks you to allow your browser to install apps. Allow it, install, then switch that permission off again.
3. Play Protect may offer to scan the app or say it does not know the developer. That is normal for a test build. Install it only from this repository's page. The release notes show the file's SHA-256.
4. Make a pack, press the WhatsApp button and confirm in WhatsApp.

"App not installed" or "conflicts with an existing package" means the test key changed. Uninstall the old app and install again; packs kept inside it are lost.

## Limits of the test build

- It is signed with a throwaway key kept only in GitHub's Actions cache. GitHub deletes caches unused for about a week, and then the next build needs an uninstall. The key's password is public, and other workflows in this repository can read the cache, so **never use this key for a store**. A real release needs its own key in an encrypted secret and a build that is not debuggable.
- The site is a copy from the day of the build. A new site needs a new APK.
- WhatsApp allows 10 packs per app. The app keeps 10 and replaces the oldest one that WhatsApp does not use.

## What proves what

The unit tests pass. The Gradle build, lint and emulator jobs had not run yet when this was written (2026-12-30): the workspace had no Android SDK. Trust them once the workflow is green.

| Where | What |
|---|---|
| Unit tests (JVM) | WebP and PNG checks, limits, names, emojis, storage, updates, ten-pack rule, addresses |
| CI only | Gradle build, lint, no INTERNET permission in the APK |
| CI emulator, Android 14 | Page and worker load offline, bridge, events, provider and its lock, saving to Downloads |
| **A phone only** | WhatsApp accepting a still and a moving pack; the refresh after an update; both WhatsApps; the photo picker and camera; back gesture; keyboard and notch; speed and memory of the face cutter; Android 7 to 9 saving; phones by Xiaomi, Oppo, Vivo and Samsung |

## Phone test

1. Aeroplane mode on, open the app: the first page appears.
2. Choose a photo, then take one with the camera. Both get cut out. The camera photo is not in the gallery.
3. Add a still pack, then a moving pack. WhatsApp asks; confirm; both appear in the sticker tray and the moving one moves.
4. Press add and cancel in WhatsApp: the page says it was cancelled.
5. Change a sticker in a pack that is already added and add it again. Note when WhatsApp shows the change.
6. Save a zip: it is in Downloads/Sticker Studio.
7. Use the back gesture on every screen.

## Build it yourself

JDK 17 and the Android SDK are needed.

```
npm ci && npm run build && sh android/ci/copy-site.sh
cd android && sh ./gradlew :app:testDebugUnitTest :app:assembleDebug
```

CI: copy `ci/android.yml` to `.github/workflows/android.yml`. `ci/emulator.sh` is for emulators only.

## For the web team

`bridge-example.ts` is the whole page side. Also, inside the app:

- `navigator.share` does not exist, and `location.origin` is `https://appassets.androidplatform.net`, which opens nowhere else. Links for friends must use the public site's address.
- The service worker is refused on purpose; every file is on the phone already.
- `<a download>` with a `blob:` address works and saves to Downloads/Sticker Studio (webp, png, jpg, gif, mp4, zip; 64 MB at most).
- The build must be made without `BASE_PATH`.

## Map

`MainActivity` window, WebView, pickers, WhatsApp's answers. `StickerBridge` = `window.StickerApp`. `PackDraft`, `Pictures`, `PackStore` check and keep packs. `StickerContentProvider` is what WhatsApp reads. `SaveBridge` + `raw/app_page.js` save files. `CameraFile` lends the camera one private file. `Site` maps addresses to bundled files.

The provider's addresses, column names and intent names come from Meta's published sample, https://github.com/WhatsApp/stickers; the code here is our own.
