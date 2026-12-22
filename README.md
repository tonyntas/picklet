# Picklet

A small, read-only Android photo viewer for handing a phone to a child. Choose photos and videos and Picklet remembers the set and the last picture viewed, so the next visit can continue without choosing again. Items can also be shared in from Google Photos or another app for a single visit.

Picklet works fully offline. It has no internet permission and never goes online, and it has no backend, analytics, advertising, accounts or gallery-wide storage permission. It never copies photos or videos: it keeps only references to the items you choose. Android app pinning is separate and optional.

## Media support

- **Stacks**. Photos shared from a Google Photos stack appear as ordinary pictures in the selection.
- **Video**. Pick or share individual or mixed clips. Tap Play video. Done, Back or playback completion returns to the current picture. Android plays clips with Media3 and on-device codecs. The browser preview uses browser codecs.
- **Motion Photos**. The viewer checks the first 128 KiB for common motion metadata, then offers Media3 playback from the original file. A stripped still, an unsupported layout, HEIC motion or a provider that does not support seeking may prevent playback.
- **Apple Live Photos**. If a matching HEIC, HEIF or JPEG and MOV arrive together, tap Paired clip to play the movie. Pairing uses an unambiguous two-file match by filename stem, not the Apple asset identifier. Both files stay in the set.
- **High resolution**. Zoom asks Android for a second decode at up to 4,096 pixels on the long edge, with a 12 MP and heap-based safety cap. The original files are never modified.
- **Other pictures**. Android uses ImageDecoder for handset-supported formats, including HEIF and AVIF where supported. Directly shared GIF and WebP files up to 16 MiB are passed to WebView for animation. Proprietary formats, RAW variants, depth, portrait effects and panorama interaction may differ from the built-in gallery.

## Use on Android

1. **Choose photos and videos** opens Android's picker. Pick a batch, then use **Add more** on the review screen for further batches. Picklet asks Android to keep access to each picked item and stores only a short list of references and the last position in its private storage. Next time, **Continue viewing** reopens the set at the same picture. **Start a new set** clears the list and hands the access back to Android. Android keeps at most 5,000 remembered items per app (512 on phones without the photo picker, 128 before Android 11). Items beyond that stay for this visit only. Items stored only in Google's cloud need a connection for Android to fetch them and show **Not available offline** without one.
2. **Share from Google Photos.** Open an album or a person, select the pictures and use Share → Picklet. Android allows up to about 285 items in one share. Shared items join the current set for this visit only, because Android does not let an app keep access to shared items after it closes. The review screen says how many will need sharing again.
3. Check the preview and the count. For a child, review the complete set before handing over the phone.
4. Pin Picklet with Android before handing over the phone. Swiping, zooming and the grid stay within the set. There are no delete, edit or share controls. Back returns from the grid or restores the controls. When finished, unpin first and hold the padlock for two seconds. A hold gesture is not authentication.

The privacy policy is in the app (from the guide and from Settings) and on the website in [site/privacy-policy.html](site/privacy-policy.html), published with GitHub Pages ([docs/play/github-pages.md](docs/play/github-pages.md)).

## Try the browser preview

Run `node tests/preview.cjs` and open the generated Picklet-Preview.html in a browser. Choose pictures from your computer. Swipe, use the arrows or scrub along the bar. Double-tap or pinch to zoom, tap once to hide the controls and tap the orange grid to jump to any picture. Hold the padlock for two seconds to leave. The preview has no Android share sheet, pinning, settings or auto-play.

## Build the Android app

Use JDK 17 and the Android SDK with platform 36. The Gradle 8.13 wrapper is included. A first build needs network access to download Gradle and the Android build tools.

```sh
./gradlew assembleDebug -q
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows use `gradlew.bat`. Release builds and signing are described in [docs/play/release-build.md](docs/play/release-build.md).

## Run the tests

From the project root, with Node.js 22 or later, a JDK and Google Chrome:

```sh
tests/run-java.sh
node --test tests/*.test.cjs
tests/run-browser.sh
./gradlew lintDebug -q
```

`tests/run-browser.sh` regenerates Browser-tests.html and runs it in headless Chrome. It prints `PICKLET PASS <n>` or `PICKLET FAIL <reason>`. Set `CHROME` if Chrome is not at the default macOS path.

## Publishing on Google Play

Everything needed to fill in the Play Console, run the closed test and build the release is in [docs/play/](docs/play/README.md). Optional tips are a possible later step, researched in [docs/research/2026-12-16-monetisation.md](docs/research/2026-12-16-monetisation.md).

## Licence

Picklet is free software under the [GNU General Public License version 3](LICENSE). Third-party notices are in [NOTICE.txt](NOTICE.txt).
