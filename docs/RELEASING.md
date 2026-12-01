# Releasing and the git workflow

## Branches
- `main` is always releasable. Do not commit to it directly.
- Work on a branch per change (`feat/…`, `fix/…`, `docs/…`, `chore/…`), push it, open a pull request into `main`.
  The **CI** workflow (`.github/workflows/ci.yml`) runs the unit tests and a debug build on every pull request. On a push to `main` it only
  compiles: that fills the Gradle cache, which only `main` writes and pull requests and tags read. The release tests the merged commit;
  when a merge gets no release, the Tag workflow starts CI with tests on `main` instead.
- Commit messages: `type: subject`, one line (see the global style in CLAUDE.md).

## Cutting a release
1. Every PR raises `versionCode` and `versionName` in `app/build.gradle.kts` (what X, Y and Z mean: CLAUDE.md). Merge it.
2. The **Tag** workflow (`.github/workflows/tag.yml`) pushes `v<versionName>` on the merged commit and starts the Release workflow on that tag.
   A merge that did not raise `versionName` above the newest tag makes the Tag run fail and releases nothing (two PRs that picked the same
   version included). If it failed halfway, re-run it.
3. The **Release** workflow (`.github/workflows/release.yml`) refuses a tag that differs from `versionName`, then runs the tests and the
   signed `:app:assembleRelease` side by side. Only when both succeed does it attach `money-tracker-vX.Y.Z.apk` to a GitHub release.
   The signing secrets reach only the build job; only the publish job can write to the repo. The signed APK waits for publishing as a
   workflow artifact (1 day), so anyone signed in to GitHub can download it even when the tests failed and nothing was released.
   After that day "Re-run failed jobs" no longer finds it: use "Re-run all jobs".

## Wallet Logger
Not released through GitHub (owner decision 2026-11-10; the one pre-release and its tag were deleted). Build it locally and install over adb: docs/WALLET_LOGGER.md.
`ci.yml` still builds and tests it on every pull request.

## One-time setup: the signing key (never in git)
```bash
export PATH=/opt/homebrew/opt/openjdk@25/bin:$PATH   # the system `java` is only a stub; keytool ships with the project JDK
mkdir -p ~/keys && keytool -genkeypair -v -keystore ~/keys/money-tracker-release.jks -alias release \
  -keyalg RSA -keysize 4096 -validity 36500
base64 -i ~/keys/money-tracker-release.jks | pbcopy        # the keystore as one line, for the secret below
keytool -list -v -keystore ~/keys/money-tracker-release.jks -alias release | grep SHA1
```
Keep a copy of the `.jks` and its passwords somewhere safe outside the repo: lose it and updates can no longer install over old versions.

GitHub → repo → Settings → Secrets and variables → Actions → New repository secret:

| Secret | Value |
|---|---|
| `RELEASE_KEYSTORE_BASE64` | the base64 text copied above |
| `RELEASE_KEYSTORE_PASSWORD` | the keystore password |
| `RELEASE_KEY_ALIAS` | `release` |
| `RELEASE_KEY_PASSWORD` | the key password |

Build a signed APK locally with the same names exported as environment variables (`RELEASE_KEYSTORE_FILE` is the path):
`./gradlew assembleRelease`. Without them the release build is unsigned.

## Things to know
- The release APK has a **different signing key** from the debug build: Android will not install one over the other, you must
  uninstall first, which deletes the app's local data. Re-import your `.mmbackup` afterwards (or tap Sync now on the Google Sheets screen before uninstalling, so the sheet has your latest data).
- Google sign-in needs a **second Android OAuth client** for the release SHA-1 (printed by the `keytool -list` line above), same
  package name `dev.yernur.moneytracker`: docs/GOOGLE_SETUP.md step 5.

## In-app updates (More -> App updates)
- The app asks GitHub for `releases/latest` of this public repo (no token; 60 requests/hour per IP is the unauthenticated limit, checked on the real API).
  It checks when you open the screen and, in the background, at most once a day when More opens. A newer tag shows "Version X is available" on the More row.
- **Download and install** fetches the release APK, checks its size and GitHub's sha256, then installs it as an update of this app with `PackageInstaller`.
  Android refuses it unless it is signed with the same key as the installed app, so debug builds never update to a release build (and the other way round): uninstall first.
- **Install permission:** the manifest declares `REQUEST_INSTALL_PACKAGES`; Android also needs the owner to allow it per app. The first tap on
  "Download and install" opens Settings -> Install unknown apps -> Money Tracker: switch "Allow from this source" on, go back, tap the button again.
- `UPDATE_PACKAGES_WITHOUT_USER_ACTION` plus `USER_ACTION_NOT_REQUIRED` ask Android to skip its confirmation for a self-update; per the docs it may still show one.
  Unverified on a real device: whether the Nothing phone skips it.
