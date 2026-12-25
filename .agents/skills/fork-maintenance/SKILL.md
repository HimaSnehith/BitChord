---
name: fork-maintenance
description: >-
  Runbook for syncing upstream/main on HimaSnehith/BitChord, preserving fork
  rules (manual workflows, disabled upstream version popups, Monochrome v2 &
  TrackMatcher changes), and building/installing signed single-ABI release APKs.
---

# BitChord Android Fork Maintenance

Use this skill whenever asked to sync upstream (`kushagrasinghx/BitChord`), resolve merge conflicts, verify changes, or build/install an APK.

## 1. Upstream Merge Protection Checklist
Before accepting any hunk from `upstream/main`:
1. **Workflows (`.github/workflows/*.yml`)**: Verify every workflow has ONLY `on: workflow_dispatch:` — never `push:`, `pull_request:`, or `release:`. Never overwrite or add automated APK release workflows.
2. **Version / Update Control (`MainViewModel.kt`, `AppUpdateChecker.kt`, `UpdateAvailableDialog.kt`)**: Keep `AppUpdateChecker.check()` removed/disabled in `MainViewModel.kt` so upstream GitHub releases never nag the user.
3. **ABI Split Support (`app/build.gradle.kts`)**: Preserve `val targetAbi = providers.gradleProperty("abi").orNull...` in `splits.abi` so `-Pabi=arm64-v8a` builds only `arm64-v8a` directly into `app\build\outputs\apk\prod\release\`.
4. **Monochrome & Matching**: Keep `MonochromeEndpoints`, `MonochromeSession`, `MonochromeClient`, `MonochromeVerifyAlert`, `MonochromeSessionRow` (colored dot + 1s timer + pill buttons in `SourcesScreen.kt`), and `TrackMatcher` (`asideLanguages`, `secondaryArtistQuery`, `- Topic`).
5. **Signing & Secrets**: Never commit or overwrite `keystore.properties` or `bitchord-release.jks`.
6. **Push Policy**: Upstream merges may be committed and pushed after passing this checklist and verifying the working tree is clean. Never push new feature development unless explicitly instructed.

## 2. Build & Install Single-ABI Release APK (Windows PowerShell)
```powershell
cd D:\repos\BitChord
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21.0.12'
.\gradlew.bat :app:assembleProdRelease '-Pabi=arm64-v8a'
if ($LASTEXITCODE -eq 0) {
  & "$env:LOCALAPPDATA\Android\Sdk\platform-tools\adb.exe" install -r app\build\outputs\apk\prod\release\app-prod-arm64-v8a-release.apk
}
```
Note: Never pass `-Pandroid.injected.build.abi=arm64-v8a`, as it injects `android:testOnly="true"` (`INSTALL_FAILED_TEST_ONLY`) and outputs to `intermediates/` instead of `outputs/`.
