# Glimpse

Read-only Android photo viewer for handing a phone to a child, focused on offline viewing. A Java activity hosts a WebView that renders the bundled viewer in `app/src/main/assets/`: `index.html`, `style.css` and classic scripts loaded in order, `common.js` (DOM and text helpers), `state.js` (all shared viewer state), `bridge.js` (`Native`), `media.js` (picture addresses, classification), `reader.js` (single picture, zoom, gestures, clips), `grid.js`, `panels.js` (home, review, settings, saved set) and `main.js` (event wiring, `GlimpseBridge`, start-up). They are not ES modules because the `file://` preview cannot load modules. The same assets run in a desktop browser as the offline preview.

Native classes in `app/src/main/java/uk/glimpse/viewer/`: `MainActivity` (lifecycle, WebView setup, request routing, intents, picker), `MediaLibrary` (the set, grants, generation, pending shares, saving order), `SavedSet` (file format), `ImageService` (decoding, tiles, memory tile cache), `ClipPlayer` (ExoPlayer overlay), `Page` (calls into the page), `RequestParameters` (query parsing), `MediaSupport` and `SwipeLayout`.

## Architecture that is not obvious from filenames

- There is deliberately **no WebView JavaScript interface**. Page → native goes through `fetch` or navigation to `https://appassets.androidplatform.net/...`, intercepted in `MainActivity.serve` (`/init`, `/image`, `/motion`, `/stop`, `/position`, `/clear`, `/discard`, `/preferences`, `/system-bars`) or `shouldOverrideUrlLoading` (`/play?`, `/pick`, `/finish`). Only `Native` in `bridge.js` calls `fetch` or sets `location.href` towards native. Native → page goes only through `Page`, which calls the frozen `window.GlimpseBridge` (`collectionChanged`, `clipClosed`, `setSafeArea`, `move`, `showTip`, `canAcceptShare`, `handleBack`) as `window.GlimpseBridge&&GlimpseBridge.<name>(...)` and holds calls until the page has finished loading.
- Request failures map to status codes: `RequestParameters.BadRequest` is 400, a stale or missing `set` generation is 404, anything else is logged and 503. `/clear` and `/discard` change nothing and answer 503 when the save fails.
- `serve` runs on WebView background threads; picker results arrive on the main thread. `MediaLibrary` owns the `SavedSet`, grants (through its `Grants` interface), generation and saving order, and every method is thread-safe. Its file lock is taken before its monitor, never while holding it.
- `SavedSet` keeps the parent's set as references only (URI, name, MIME type) plus the last position, in `filesDir/saved-set`, and loads as missing, loaded or unreadable. Image addresses carry a `set` generation from `/init` because positions are reused by the next set and the WebView can reuse an already loaded image for an identical address. Picked items get persistable grants and survive restarts. Items received through the share sheet **cannot** be persisted, so they are visit-only and never written to disk.
- An unreadable saved set is renamed to `saved-set.unreadable` and kept. While that copy exists no grant is released, except by "Start a new set", which releases every persisted grant and deletes the copy.
- `MainActivity` records whether the child is viewing from `/system-bars` and keeps it in the instance state. After a recreation or a lost renderer (the WebView is replaced and `Page.attach`ed) it loads `index.html?resume=1`, which reopens the saved set. If a replacement page fails again within 10 seconds of loading it goes home instead, so a picture that kills the renderer cannot loop.
- `Native.onDevice` tells the device from the browser preview. Read it at call time, never cache it, so tests can switch it. Pick, settings and autoplay only run on Android.
- Native video plays in an ExoPlayer overlay above the WebView. `SwipeLayout` turns swipes on that overlay into `GlimpseBridge.move(±1)`. Motion clips use a non-clickable overlay so touches fall through to the page.
- Edge-to-edge: native pushes inset values into the CSS variables `--safe-top`, `--safe-right`, `--safe-bottom` and `--safe-left`. Use those, not `env()` alone.
- Back: the app targets API 36, where Android 16 and later never call `onBackPressed` or dispatch `KEYCODE_BACK`. All Back logic lives in `MainActivity.handleBackRequest` (close an open clip, otherwise `Page.handleBack`). On API 33+ an `OnBackInvokedCallback` registered in `onCreate` (and unregistered in `onDestroy`) calls it, with `enableOnBackInvokedCallback` opted in on the application; `onBackPressed` only remains for API 28–32. Never add Back behaviour anywhere else.

## Commands

- Build and install: `./gradlew assembleDebug -q` then `adb install -r app/build/outputs/apk/debug/app-debug.apk`.
- Lint: `./gradlew lintDebug -q`.
- Release: `./gradlew assembleRelease bundleRelease -q` writes `app/build/outputs/apk/release/app-release.apk` and the Play upload `app/build/outputs/bundle/release/app-release.aab` (R8 shrinking on). It is signed with the upload key only when all four Gradle properties `GLIMPSE_UPLOAD_STORE_FILE`, `GLIMPSE_UPLOAD_STORE_PASSWORD`, `GLIMPSE_UPLOAD_KEY_ALIAS` and `GLIMPSE_UPLOAD_KEY_PASSWORD` are set, in `~/.gradle/gradle.properties` and never in the repository. Without them it falls back to the debug key, which is for local testing only and which Play rejects. Never commit a keystore, bundle or password.
- Browser tests (real DOM in headless Chrome): `tests/run-browser.sh`. Prints `GLIMPSE PASS <n>` or `GLIMPSE FAIL <reason>`. Needs Google Chrome at the macOS path, or set `CHROME`.
- Java unit tests (plain `javac`, no JUnit or Android): `tests/run-java.sh`. It compiles `SavedSet` and `MediaLibrary` with `tests/*Test.java` into `build/classes`.
- Node tests: `node --test tests/*.test.cjs`.
- There is no Android instrumentation test harness. Activity glue is verified by the build plus a device check.

## Gotchas

- Page assets are listed in three places: `index.html`, `scripts` in `tests/preview.cjs` (checked against `index.html`) and `PAGE_ASSETS` in `MainActivity` (not checked, and anything missing is served as 404). Add or rename a file in all three.
- `Browser-tests.html` is generated by `node tests/preview.cjs --test` (all assets inlined) but it **is tracked**. Regenerate and commit it with asset changes. `node tests/preview.cjs` writes `Glimpse-Preview.html`, which is ignored.
- The privacy policy exists twice: the `#privacy` panel in `index.html` and the hostable `docs/play/privacy-policy.html`. Edit both. The policy names no person and no email: it points to the developer and contact email on the Google Play page. `tests/privacy.test.cjs` checks that their text matches, that neither copy holds an email address, a `mailto:` link or a `<developer name>` or `<support email>` placeholder, and that the manifest still removes `INTERNET` and `ACCESS_NETWORK_STATE` with `tools:node="remove"` (and never asks for either) and keeps WebView metrics off.
- Generated landscape samples (`scene()`) live only in `tests/browser.js`, which wraps `imageURL` to serve them. Production code has no demo mode.
- Classes compiled by `javac` for the Java tests must avoid Android APIs. `minSdk` is 28 without core library desugaring, so avoid Java 10+ library calls such as `List.copyOf` in app code.
- Bump `versionCode` and `versionName` in `app/build.gradle` for each user-visible build. The home screen shows `v<versionName>` (passed in through the `version` URL parameter).

## Device debugging limits

- `FLAG_SECURE` makes screenshots black, and `debuggable false` in the debug build blocks `run-as` and WebView DevTools. Diagnose through `adb logcat`, filtering by the app's PID or the `Glimpse` tag. Page console messages are deliberately swallowed and Media3 logging is off, because both can include media addresses.
- Screenshot mode (store screenshots, device checks): `adb shell am start -n uk.glimpse.viewer/.MainActivity --ez allowScreenshots true` launches without `FLAG_SECURE`. Only debug builds honour it, through `BuildConfig.SCREENSHOT_MODE_AVAILABLE` (`BuildConfig.DEBUG` is false because the debug build is not debuggable), so a release always keeps the flag. Right after `adb install -r`, newer Android versions may relaunch the app without the extra, so run `adb shell am force-stop uk.glimpse.viewer` before launching in screenshot mode.
- Exceptions in `serve` are logged as `Could not serve <path>: <ExceptionClass>`. Log class names only, never URIs or links.
- `adb shell am start -a android.intent.action.SEND ...` cannot grant read access to MediaStore URIs, so simulated shares fail with `SecurityException`. Real share and picker flows need the user on the phone.
- Android caps a share at about 285 items, a pick at `MediaStore.getPickImagesMaxLimit()` (logged), and persisted grants at 5,000 per app (512 or 128 through the document picker on older phones). Past the cap Android silently evicts the oldest grants, so `MediaLibrary.addPicked` keeps extra items visit-only and `MediaLibrary.open` drops lost ones at launch.

## Conventions

- British English in code and user-facing copy. Full words, no abbreviations. Comments explain why, not what.
- Privacy is a core feature. Never write photo or video bytes to storage (the tile cache is memory-only). Use only explicitly shared or picked URIs, and add no new permissions, analytics or accounts. The app has no `INTERNET` permission and never goes online. WebView metrics are opted out and data extraction rules exclude everything from backup and transfer.
- Design and plan documents live in `docs/superpowers/specs/` and `docs/superpowers/plans/`. `.superpowers/` is local scratch space and must not be committed.
- Google Play documents live in `docs/play/` (release checklist, store listing, App content answers, closed testing, release build) and research notes in `docs/research/`. Keep the Play answers in step with the app: a change to permissions, data kept, network use or the audience must update `docs/play/app-content.md` and the privacy policy. These documents hold placeholders such as `<developer name>` and `<support email>` for Console entry, never personal details, and app assets hold neither.
