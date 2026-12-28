# Release builds

A release build is the one that goes on the phone for real use. It differs from the debug build
in three ways: it is signed with your own key, it is shrunk (unused code and resources taken out),
and it has none of the debug-only switches (`restore_from`, `backup_to`, `preview_nudge`,
`preview_setup`).

## The signing key

The key is yours and never goes in this repository or in CI. Android only installs an update that
is signed by the same key as the app already on the phone, so **losing the key means the app can
never be updated in place again**: it would have to be uninstalled, which deletes its data unless
you restore a backup.

Make it once, on your laptop:

```
keytool -genkeypair -v -keystore ~/keys/money-release.jks -alias money \
  -keyalg RSA -keysize 4096 -validity 10000
```

Keep the `.jks` file and both passwords in your password manager as well as on the laptop.

Then tell Gradle where it is, in `~/.gradle/gradle.properties` (your home folder, not the repo):

```
moneyReleaseStoreFile=/Users/you/keys/money-release.jks
moneyReleaseStorePassword=...
moneyReleaseKeyAlias=money
moneyReleaseKeyPassword=...
```

With these four set, `./gradlew assembleRelease` writes a signed
`app/build/outputs/apk/release/app-release.apk`. With any of them missing the release APK is
left unsigned and will not install.

## Version numbers

Money uses [semantic versioning](https://semver.org): **MAJOR.MINOR.PATCH**, such as 1.4.2. It is
written once, as `appVersion` in `app/build.gradle.kts`, and Settings shows it.

| What changed since the last release | Raise | Example |
|---|---|---|
| Only fixes and wording | PATCH | 1.4.2 to 1.4.3 |
| Something new, or something works differently | MINOR, and PATCH goes to 0 | 1.4.2 to 1.5.0 |
| The last release cannot open this one's data or backups | MAJOR, the others go to 0 | 1.4.2 to 2.0.0 |

If more than one applies, the biggest wins. A version that has gone on a phone is never reused.

Android compares a single whole number, `versionCode`, and refuses to install a lower one over a
higher one. It is worked out from the version, so there is nothing else to raise: 1.4.2 is 10402.
MINOR and PATCH stop at 99, and the build fails if the version is not in this form.

The builds before this rule had `versionCode` 2. Once a phone has a build with this rule, one of
those will not install over it.

## Each new release

1. Raise `appVersion` in `app/build.gradle.kts` by the rule above.
2. Export a backup from the app on the phone (Settings, Backup & restore).
3. `./gradlew assembleRelease`, then `adb install -r app/build/outputs/apk/release/app-release.apk`.
4. Mark the commit it was built from: `git tag v1.4.2 && git push origin v1.4.2`.

## Moving the phone from the debug build to the release build

The debug and release builds have the same app id but different keys, so the release build
cannot install over the debug one. Once:

1. In the debug app, export a backup and check the file is in your backup folder.
2. Uninstall the debug app.
3. Install the release APK.
4. Open it, go through setup with anything (it is about to be replaced), then restore the backup
   from Settings, Backup & restore. Restore replaces everything, including what setup wrote.

Google sign-in checks the key an app is signed with. When sign-in is switched on, add the release
key's SHA-1 (`keytool -list -v -keystore ~/keys/money-release.jks -alias money`) to the OAuth
client in Google Cloud, next to the debug key's.

## What CI checks on every push

- **The restore drill.** After the screen walk, the debug app exports its made-up ledger with a
  made-up plan added, is wiped, restores the file and exports again. Both exports must hold the
  same rows, and the app must open on the restored ledger, not on setup.
- **The release build.** It is built shrunk and signed with a key made for that run and thrown
  away. It is installed on a wiped emulator and walked through setup, logging, the tabs, settings,
  trackers and saving, the same flows as the debug build.
- **What the release build contains.** No HTTP client, analytics, crash reporting or ad library,
  only the permissions on the allowed list, and a valid signature.

The internet permission is there for Google sign-in only. ML Kit's on-device text reader, used for
receipts, brings Google's usage-logging transport with it; the check reports it as a warning.
