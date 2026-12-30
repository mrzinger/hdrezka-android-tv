---
name: release
description: Publish a new signed Rezka TV release. Use when asked to release, publish or ship a version, or to choose the next version number. Covers the version bump, README update, tag, signing workflow, verification and release notes.
---

# Release Rezka TV

Release only when the user asks. Pushing a `v*` tag signs and publishes the APK, and installed apps then offer it as an update.

## 1. Choose the version

List what changed since the last release:

```sh
git fetch --tags origin
git log --oneline "$(git describe --tags --abbrev=0 origin/main)"..HEAD
git status --short
```

| The release contains | Increment | Example |
| --- | --- | --- |
| Only minor or medium bug fixes | **Patch only** | 1.4.1 → 1.4.2 |
| Any new feature or visible change in behavior beyond a fix | Minor, reset patch | 1.4.2 → 1.5.0 |
| A break with existing installs or a redesign | Ask the user | |

Tests, documentation and tooling don't raise the level. A bug-fix release never increments the minor or major number, however many fixes it has. If the user names a version, use it.

In `app/build.gradle`, set `versionName` to three numeric parts and increase `versionCode` by exactly 1, whatever the level.

## 2. Update the README

If the release contains a meaningful UX change, update `README.md` before tagging. A change is meaningful if users will see or do something differently: a new feature, changed controls or labels, a different default, a new screen or option, or something removed. Skip this step for bug fixes that restore expected behavior and for internal changes, and say so in the final report.

1. Compare the README with every UX change since the last release, including changes merged earlier.
2. Update **Features** and correct any text that is no longer true. Keep Russian labels exactly as the app shows them.
3. Replace the **Playback in X.Y.Z** section, or a similar version section, when its content is out of date. Describe the new release instead of adding a section for each version.
4. Update `docs/user-guide.md` when controls, installation or settings change. Keep the README short and link to the guide for details.
5. Check whether the screenshots and demos in `docs/` still match the app. Retake outdated ones on a test device with no personal data visible. If you can't, tell the user which ones are outdated.
6. Check that links and image paths work.

## 3. Check

1. Review `.github/workflows/release.yml` and `.github/package-release.sh`.
2. Run the checks in `AGENTS.md`, including release packaging: `gradle :app:testReleaseUnitTest :app:assembleRelease :app:lintRelease`.
3. For playback changes, test on the required device in `AGENTS.md`.
4. Review the full diff. Leave out unrelated files, keys, stream addresses and personal data.

## 4. Merge

Open a pull request to `main` with the changes, the version bump and any README update. Its **Signed release** run tests packaging with a disposable key. Merge when the checks pass. If one fails, read the log. Rerun it only if the failure is unrelated to the change, and tell the user.

## 5. Tag

Tag the merged commit. Never move or reuse a published tag. If a release is wrong, fix it in a new patch version.

```sh
git switch main && git pull --ff-only
grep -E "versionCode|versionName" app/build.gradle
git tag vX.Y.Z && git push origin vX.Y.Z
```

## 6. Verify

1. Wait for the **Signed release** run of this tag and commit to succeed.
2. Download `RezkaTV.apk` and `update.json` from the release into an empty directory.
3. Check that `size`, `sha256`, `versionCode` and `versionName` in `update.json` match the APK.
4. Run `apksigner verify --print-certs RezkaTV.apk` and compare its SHA-256 certificate digest with `openssl x509 -in .github/release.pem -noout -fingerprint -sha256`.
5. Check that `gh release view` shows the release as the latest, with both files.

## 7. Write the notes

Replace the generated notes with `gh release edit vX.Y.Z --notes-file FILE`. Say what users will notice, in plain words, then how to update (**Обновления** in the catalog or **RezkaTV.apk**), then link the full changelog. Don't claim more than was tested.

Report the version, the release link, what was verified and what wasn't.
