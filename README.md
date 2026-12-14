# Glimpse

A small, read-only Android photo viewer for handing a phone to a child, built for offline viewing. Choose photos and videos with the Android photo picker and Glimpse remembers the set and the last picture viewed, so the next visit can continue without choosing again. Items can also be shared in from Google Photos for a single visit. Google Photos album links are an optional extra that needs an internet connection. There is no backend, analytics, advertising, account or gallery-wide storage permission. Android app pinning is separate and optional.

## Media support in version 0.7

- **Stacks**. Photos shared from a Google Photos stack appear as ordinary pictures in the selection.
- **Video**. Share individual or mixed clips. Tap Play video. Done, Back or playback completion returns to the current picture. Android uses Media3 and on-device codecs. The browser preview uses browser codecs. Google album video detection and the download URL suffix are experimental. A poster does not guarantee a playable stream.
- **Motion Photos**. For Android direct shares, the viewer checks the first 128 KiB for common motion metadata, then offers Media3 playback from the original file. Test with an original motion JPEG. A stripped still, unsupported layout, HEIC motion or a provider that does not support seeking may prevent playback. This detection does not apply to shared album links.
- **Apple Live Photos**. If a matching HEIC, HEIF or JPEG and MOV arrive together, tap Paired clip to play the movie. This pairs an unambiguous two-file match by filename stem, not Apple asset identifier. Both files remain in the set. If only a still arrives, export the Live Photo as a video first. There is no iOS app in this archive.
- **High resolution**. Zoom asks Android for a second decode at up to 4,096 pixels on the long edge, with a 12 MP and heap-based safety cap. The original files are never modified. This is not pixel-perfect original resolution or guaranteed HDR. For a real test, zoom into a 48 MP picture and inspect fine detail before and after the second decode.
- **Other pictures**. Android uses ImageDecoder for handset-supported formats, including HEIF and AVIF where supported. Directly shared GIF and WebP files up to 16 MiB are passed to WebView for animation. Test PNG transparency and animated files alongside your phone's native camera output. Proprietary formats, RAW variants, depth, portrait effects and panorama interaction may differ from the built-in gallery. The browser preview depends on browser decoding and is best tested with JPEG, PNG and WebM or MP4.
- **Privacy**. The mixed-media share target may appear for unrelated multi-file shares. The app filters MIME types from the provider and uses only content URIs that were explicitly shared or picked. Picked items are remembered as references only, never copies. File display names are used locally to identify possible pairs. No file is uploaded for format conversion.

## Try it

Open the accompanying Glimpse-Preview.html in a browser. Choose pictures from your device. Swipe, use the arrows or scrub along the bar. Double-tap or pinch to zoom, tap once to hide the controls and tap the yellow grid to jump to any picture. Hold the padlock for two seconds to leave. The browser version is an offline preview with no Android share sheet, pinning or live Google Photos access.

## Build the Android app

Open the extracted Glimpse directory in Android Studio with JDK 17, Android SDK platform 35 and Android build tools 35.0.0. Sync Gradle, choose a device on Android 9 or newer with an up-to-date Android System WebView, and press Run. The Gradle 8.11.1 wrapper is included. A first build needs network access to download Gradle and the Android build tools. From a terminal in the extracted directory with the Android SDK configured, run

```sh
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

On Windows use gradlew.bat. This archive contains source code. No APK has been built or signed here.

## Use with Google Photos on Android

1. **Choose photos and videos** opens the Android photo picker. Pick a batch, then use **Add more** on the review screen for further batches. Glimpse asks Android to keep access to each picked item and stores only a short list of references and the last position in its private storage. No photo or video is copied. Next time, **Continue viewing** reopens the set at the same picture. **Start a new set** clears the list and hands the access back to Android. Android keeps at most 5,000 remembered items per app (512 on phones without the photo picker, 128 before Android 11); items beyond that stay for this visit only. Items stored only in Google's cloud still need a connection to load and show **Not available offline** without one.
2. **Share from Google Photos.** Open an album or a person, select the pictures and use Share → Glimpse. Android allows up to about 285 items in one share. Shared items join the current set for this visit only, because Android does not let an app keep access to shared items after it closes. The review screen says how many will need sharing again.
3. **Shared album link (needs internet).** Under Shared album link on the home screen, paste the link of a dedicated album with Collaborate switched off and tap Open shared album. Every photo loads from Google while viewing, nothing is remembered between visits, and viewing pauses if the connection drops.
4. Check the preview and the count. For an album link, Start viewing can be used as soon as photos arrive and later pages appear as they arrive. For a child, review the complete set before handing over the device.
5. Pin Glimpse with Android before handing over the phone. Swiping, zooming and the grid stay within the set. There are no delete, edit or share controls. Back returns from the grid or restores controls. When finished, unpin first and hold the padlock for two seconds. A hold gesture is not authentication.

## Experimental album support

The Android host is Java with a bundled HTML, CSS and JavaScript viewer. The offline preview uses the same viewer. It uses Android System WebView and AndroidX Media3 for playback. No Google page is rendered in the viewer. The reader treats the remote page as text, reads structured data without executing scripts, and requests subsequent pages. Further background on the observed format is in [the upstream project](https://github.com/vikas5914/google-photos-album-image-url-fetch) and NOTICE.txt.

Google [retired the shared-album Library API](https://developers.google.com/photos/support/updates). This app relies on undocumented public page behaviour. Changes to redirects, page structure, pagination, consent prompts, media hosts or rate limits can stop the reader. It cannot access sign-in-only albums. No credentials or Google cookies are requested. The app recognises photos.app.goo.gl and photos.google.com/share/ links, including account-prefixed share URLs. It accepts only allowlisted HTTPS hosts and loads photos and attempts playback of video entries from supported Google image hosts. The link path requires internet access. Review the provider's terms before distribution.

The reader accepts up to 20,000 distinct media IDs across at most 100 pages. It rejects invalid entries, unexpected hosts and repeated continuation tokens. It retains recognised video entries and de-duplicates media by ID. A missing continuation token can look like a complete album. Compare the reported count with Google Photos, allowing for videos. The app cannot prove completeness. A missing individual picture displays an unavailable message. There is no fallback to the phone gallery.

During viewing, the app checks a completed album again every three minutes while visible and on return after a check is more than 15 seconds old. A change in the ordered photo IDs, a failed check or loss of access clears the display. Reopen to approve a fresh set. Changes to content under the same ID may go undetected. Checks are not instantaneous. A large album may take time or use mobile data. The reader keeps metadata in memory and three nearby full-size image elements plus a window of visible grid tiles. Android decodes at most two pictures concurrently and resizes them to at most 1,920 pixels on the long edge for normal viewing, 360 for tiles, or up to 4,096 for zoomed detail. These are design limits, not measurements of total process memory.

Anyone with a shared link may see that album. Avoid real family photos until you have checked the workflow. Keep collaboration disabled. Do not post the link in issues or include it in logs. [Turn off sharing](https://support.google.com/photos/answer/6280921) when finished. Revocation cannot retract independent copies. The app makes no intentional permanent photo library, and requests no-store handling. Android, the sender and the browser may have their own caches, retained intents or clipboard history.

## Reproduce the tests

Run the following from the project root with Node.js 22+ and a JDK.

```sh
node --test tests/album.test.cjs
node tests/preview.cjs
node tests/preview.cjs --test
javac -d build/classes app/src/main/java/uk/glimpse/viewer/PhotosHttp.java tests/PhotosHttpTest.java
java -cp build/classes uk.glimpse.viewer.PhotosHttpTest
```

Open Browser-tests.html in a browser to see the viewer checks. The generated Glimpse-Preview.html is the standalone preview. Neither generated file needs a server.

For a live metadata check, run the following in Bash. Paste a single link you control when prompted. This sends the request directly to Google, prints counts only, and does not fetch picture files.

```bash
read -r -s -p 'Paste a test album link and press Return ' album
printf '\n'
printf '%s\n' "$album" | node tests/probe.cjs
unset album
```

The probe uses the same parser but Node's network implementation. A pass does not certify the Android app.

## Evidence and remaining tests

- Passed 12 Node tests including 5,000 simulated items across 17 pages, 20,000 across 67 pages, cancellation, failure, video retention, de-duplication and URL checks.
- Passed 24 browser checks in an offscreen Qt WebEngine browser, including playing a local WebM pattern clip, mixed selections, name pairing, moving to picture 5,000, simulated gestures, early viewing, refresh, changed and revoked albums, and partial results. The images are generated artwork and the test clip is an FFmpeg test pattern. The test substitutes the Google transport.
- The Java network class compiled and passed local checks for origin validation, response sizes and cancellation. The Android activity and media helper were syntax-checked only. Android video, motion metadata, high-resolution decoding and mixed shares have not been verified on a device. Gradle could not download its distribution in the build environment. The Android SDK was absent and the public sample album request was blocked.
- Still required on Android before real use: verify the build, single and multiple image intents, album text and paste flows, screen rotation, pinning, unpinning, device Back and session disposal. Check a non-sensitive live album at 301, 1,000 and 5,000 photos. Compare counts, first and last pictures, time to first picture and memory while scrolling quickly. Test Wi-Fi loss, a removed photo, a new photo and revoked link access. Do not assume a live 5,000-photo album works until this passes.

