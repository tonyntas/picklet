# Release build

How to sign and build the App Bundle that Play accepts.

The release build type is already in `app/build.gradle`: R8 shrinking and resource shrinking on, not debuggable, and screenshot mode switched off. It signs with the upload key when four Gradle properties are set. Without them it falls back to the debug key, which is for local testing only: **Play rejects debug-signed uploads**.

## 1. Create the upload key (once)

Run this outside the repository. `keytool` comes with the JDK. It prompts for the passwords and the certificate details, so none of them end up in your shell history.

```sh
keytool -genkeypair -v \
  -keystore <upload key path> \
  -alias <key alias> \
  -keyalg RSA -keysize 4096 \
  -validity 10000
```

- Play needs an RSA key of at least 2,048 bits. 4,096 is fine.
- `keytool` asks for name, organisation and location fields. They do not need personal details: use `<developer name>` or leave them blank.
- `.gitignore` already ignores `*.jks`, `*.keystore`, `*.p12`, `*.pfx` and `*.pepk`. Never keep the key inside the project folder anyway.

## 2. Keep it safe

| What | Where |
|---|---|
| Keystore file | Outside any repository, for example a folder only your user can read (`chmod 600 <upload key path>`) |
| Backup of the keystore | Off this computer: an encrypted backup or a password manager that stores files |
| Store and key passwords | A password manager, next to the backup |

If the upload key is lost or leaked, Google can reset it from Play Console, so the app is not lost. The app signing key itself stays with Google under Play App Signing.

## 3. Tell Gradle about it

Add the four properties to `~/.gradle/gradle.properties` (your home folder, **never** the project's `gradle.properties`):

```properties
PICKLET_UPLOAD_STORE_FILE=<upload key path>
PICKLET_UPLOAD_STORE_PASSWORD=<store password>
PICKLET_UPLOAD_KEY_ALIAS=<key alias>
PICKLET_UPLOAD_KEY_PASSWORD=<key password>
```

All four must be present, or the build silently uses the debug key. Restrict the file with `chmod 600 ~/.gradle/gradle.properties`.

## 4. Before each release

1. Bump the version in `app/build.gradle`: `versionCode` must go up with every upload (maximum 2,100,000,000), and `versionName` is what users and the home screen show (`v<versionName>`). The first release is `versionCode 15`, `versionName '1.0'`.
2. Leave the privacy policy as it is. It needs no personal details (see the privacy policy notes in AGENTS.md).
3. Run every suite and lint:

   ```sh
   tests/run-java.sh
   node --test tests/*.test.cjs
   tests/run-browser.sh
   ./gradlew lintDebug -q
   ```

## 5. Build

```sh
./gradlew assembleRelease bundleRelease -q
```

| Output | Use |
|---|---|
| `app/build/outputs/bundle/release/app-release.aab` | The upload to Play. New apps must be App Bundles |
| `app/build/outputs/apk/release/app-release.apk` | Installing the release build on your own phone for the device checks |

Never commit either file. `.gitignore` already ignores `*.apk` and `*.aab`.

R8 also renames classes, so release logcat shows obfuscated exception names such as `Could not serve /image: c`. Keep `app/build/outputs/mapping/release/mapping.txt` from each release build, outside the repository and labelled with its `versionCode`, because the next build overwrites it. Play Console accepts it as the deobfuscation file for that version (App bundle explorer → Downloads) and uses it to show real class names in crash and ANR reports. The App Bundle already carries a copy (`BUNDLE-METADATA/com.android.tools.build.obfuscation/proguard.map`), so upload the file by hand only if the Console shows none. The kept copy is also what reads obfuscated names in logcat from the release APK during device checks: `retrace mapping.txt <log file>`, with `retrace` from the Android SDK command-line tools.

## 6. Check the bundle

| Check | Command | Expected |
|---|---|---|
| Signed with the upload key, not the debug key | `keytool -printcert -jarfile app/build/outputs/bundle/release/app-release.aab` | Your upload certificate. **Not** `CN=Android Debug` |
| No native libraries (16 KB pages and 64-bit are then met) | `unzip -l app/build/outputs/bundle/release/app-release.aab \| grep /lib/` | No output |
| No internet or advertising ID permission | `grep -n "uses-permission" app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml` | Only AndroidX's app-internal `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` |
| Release build works | `adb install -r app/build/outputs/apk/release/app-release.apk`, then the device checks on a phone | Everything behaves as in the debug build |

After uploading, look at the bundle in Play Console's bundle explorer and at the pre-launch report. The pre-launch report's screenshots will be black because of `FLAG_SECURE`.

## 7. Play App Signing

New apps are enrolled automatically when you create the app and accept the Play App Signing terms. Google generates and keeps the app signing key, and you upload bundles signed with your upload key. There is nothing to export from your keystore.

## Screenshot mode

`FLAG_SECURE` blocks screenshots in normal use. Debug builds accept an intent extra that turns it off, for store screenshots and device checks. Release builds ignore it.

```sh
./gradlew assembleDebug -q
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell am force-stop uk.picklet.viewer
adb shell am start -n uk.picklet.viewer/.MainActivity --ez allowScreenshots true
mkdir -p ~/Picklet-screenshots
adb exec-out screencap -p > ~/Picklet-screenshots/screenshot-1.png
```

Screenshots are written outside the repository. Never commit screenshots of personal photos. The `force-stop` matters: right after `adb install -r`, newer Android versions may relaunch the app without the extra, which keeps the flag on. The shot list is in [store-listing.md](store-listing.md#screenshot-shot-list).
