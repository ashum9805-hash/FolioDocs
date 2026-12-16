# FolioDocs

FolioDocs is a Kotlin + Jetpack Compose Android document studio for reading, authoring, editing, exporting, and sharing **PDF**, **PPT/PPTX**, **DOCX**, and **TXT** files with Google Sign-In, Cloud Firestore sync, and offline-first local storage.

---

## Key Architecture & Features

- **UI & Navigation**: Material 3 (`FolioDocsTheme`) with Navigation Compose (`FolioNavGraph`) routing between the document dashboard (`dashboard`) and format-specific workspaces (`workspace/{docId}`).
- **Dependency Container**: `AppContainer` centralizes Firebase Auth, named Cloud Firestore (100 MB persistent cache), `LocalFileVault`, `NetworkMonitor`, `PreferencesRepository` (DataStore), `LocalGuestStore`, and `DocumentRepository`.
- **Guest & Cloud Modes**: Browse, import, and read documents locally without signing in; Google Sign-In via Jetpack `CredentialManager` unlocks creation, editing, folder organization, PDF note stamps, and multi-device Firestore sync (guest documents automatically migrate on sign-in).
- **Least-Privilege Sharing**: Uses Android's `FileProvider` restricted strictly to `cache/exports/` (`app/src/main/res/xml/file_paths.xml`) and the Storage Access Framework (`OpenDocument` / `ACTION_CREATE_DOCUMENT`).

---

## Package Name & Namespace

| Setting | Value | Notes |
| --- | --- | --- |
| `applicationId` | `com.aistudio.foliodocs.k7m2xp` | Unique Android application ID registered in `app/google-services.json`, `FileProvider` authority (`${applicationId}.fileprovider`), and OAuth/Play Store identity. |
| `namespace` | `com.example` | Code-level Kotlin package and `R` class namespace. Kept decoupled from `applicationId` to preserve source directories; changing it requires renaming `app/src/*/java/com/example/` and updating package declarations. |
| `compileSdk` / `targetSdk` | `36` (`minorApiLevel = 1`) | Requires Android SDK Platform 36 (`platforms;android-36`, `platforms;android-36.1`, `build-tools;36.0.0`). |
| `minSdk` | `24` | Android 7.0+ |

---

## Firebase Setup

1. **Firebase Project & Config Files**
   - Project ID: `gen-lang-client-0252889337` (`app/google-services.json` must include client package `com.aistudio.foliodocs.k7m2xp` and a Web OAuth client `default_web_client_id`).
   - Named Firestore Database ID: configured in `app/src/main/res/values/firebase_applet_config.xml` under `firestore_database_id` (`ai-studio-android-foliodoc-e88d332a-45db-400b-a391-1e475c2d76c9`).
   - Matching Firestore deployment target is defined in `firebase.json`.
2. **Google Sign-In Fingerprints**
   - When building with your own keystore outside this workspace, register your debug and release **SHA-1** and **SHA-256** certificates under Project Settings in the Firebase Console and download an updated `app/google-services.json`.
3. **Deploy Firestore Security Rules**
   ```bash
   firebase deploy --only firestore:rules
   ```

---

## Environment Variables & Release Keystore Setup

Never commit `.env`, `.jks`, `.keystore`, or `.p12` files (all are ignored in `.gitignore`, except `debug.keystore.base64` used to restore the shared debug keystore in CI).

### Local Environment Variables (`.env.example`)

`app/build.gradle.kts` reads release signing credentials from **process environment variables** (do **not** uncomment signing credentials in `.env.example` or put secrets in `local.properties`):

- `KEYSTORE_PATH` — Path to your upload keystore (optional; defaults to `${rootDir}/my-upload-key.jks`).
- `STORE_PASSWORD` — Keystore password.
- `KEY_PASSWORD` — Key password for `keyAlias = "upload"`.

### Generate an Upload Keystore

```bash
keytool -genkeypair -v \
  -keystore my-upload-key.jks \
  -alias upload \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000
```

### Build a Minified Release APK / AAB Locally

Release builds enable R8 code shrinking (`isMinifyEnabled = true`) and resource shrinking (`isShrinkResources = true`) using `app/proguard-rules.pro`.

```bash
export KEYSTORE_PATH="$(pwd)/my-upload-key.jks"
export STORE_PASSWORD="your-store-password"
export KEY_PASSWORD="your-key-password"

gradle :app:assembleRelease :app:bundleRelease
```

### GitHub Actions Repository Secrets

To enable automated signed Release APK & App Bundle builds in `.github/workflows/android-ci.yml`, add these three Repository Secrets under **Settings → Secrets and variables → Actions**:

- `RELEASE_KEYSTORE_BASE64`: Output of `base64 -w 0 my-upload-key.jks` (macOS: `base64 -i my-upload-key.jks | tr -d '\n'`)
- `STORE_PASSWORD`: Your keystore password
- `KEY_PASSWORD`: Your `upload` key password

If `RELEASE_KEYSTORE_BASE64` is not set, CI still runs tests, lint, and publishes the Debug APK artifact.

---

## Build, Test & Firestore Emulator Commands

> **Note:** Use `./gradlew` in standard local checkouts or GitHub Actions, and `gradle` in containerized environments without a Gradle wrapper binary.

### Debug Keystore & App Builds

```bash
# Restore debug.keystore from base64 if not already present
if [ ! -f debug.keystore ] && [ -f debug.keystore.base64 ]; then
  base64 -d debug.keystore.base64 > debug.keystore
fi

# Compile & assemble Debug APK
./gradlew assembleDebug

# Run JVM unit & Robolectric tests
./gradlew testDebugUnitTest

# Run Android Lint
./gradlew lintDebug
```

### Firestore Emulator Security-Rule Tests

`firebase.json` binds the Firestore Emulator to `127.0.0.1:8085` and `firestore.test.js` validates authentication, user ownership, field limits, timestamp monotonicity, and permission-denied cases against `firestore.rules`.

```bash
# Install test dependencies once (outside the repository)
npm install --prefix /tmp/firestore-test --no-save firebase-tools @firebase/rules-unit-testing firebase

# Option A: Run emulator + tests in a single command
NODE_PATH=/tmp/firestore-test/node_modules \
  /tmp/firestore-test/node_modules/.bin/firebase emulators:exec \
  --only firestore \
  --project demo-no-project \
  "node --test firestore.test.js"

# Option B: Run tests against an already-running Firestore emulator on 127.0.0.1:8085
NODE_PATH=/tmp/firestore-test/node_modules \
  GCP_PROJECT=demo-no-project \
  FIRESTORE_EMULATOR_HOST=127.0.0.1:8085 \
  node --test firestore.test.js
```

---

## GitHub Actions CI/CD (`.github/workflows/android-ci.yml`)

Triggered on pushes/PRs to `main`/`master`, version tags (`v*`), and manual `workflow_dispatch`:

1. **Test & Build APK (`build` job)**:
   - Sets up JDK 21 and Android SDK 36 (`platforms;android-36`, `platforms;android-36.1`, `build-tools;36.0.0`).
   - Validates `app/google-services.json` (`com.aistudio.foliodocs.k7m2xp`) and `firebase_applet_config.xml`.
   - Runs `./gradlew testDebugUnitTest`, `./gradlew lintDebug`, and `./gradlew assembleDebug`.
   - Uploads `FolioDocs-debug-apk` (and `FolioDocs-failure-reports` if tests or lint fail).
   - Optionally signs and uploads `FolioDocs-release-artifacts` (`.apk` + `.aab`) when release secrets are configured, and creates a GitHub Release on `v*` tags.
2. **Firestore Security Rules Tests (`firestore-rules-test` job)**:
   - Runs `firestore.test.js` inside the Firebase Firestore Emulator (`demo-no-project`) on every push and pull request.
