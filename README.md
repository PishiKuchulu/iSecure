# iSecure — Native Android Edition (Kotlin + Jetpack Compose)

Zero-knowledge password manager rewritten as a pure, standalone native Android application using **Kotlin + Jetpack Compose + Material 3**.

## Drop-in Upgrade Compatibility (`com.isecure.app`)

This edition is designed as a 100% compatible in-place upgrade over **iSecure v2.0.8** (Capacitor):

- **Application ID:** `com.isecure.app`
- **Version:** `3.0.0` (`versionCode = 16`, strictly above v2.0.8's `versionCode = 15`)
- **SDK range:** `minSdk = 23` (Android 6.0) – `targetSdk = 35` (Android 15)
- **Vault path:** `filesDir/vault/pishisecure_vault_v2.json` (+ `.tmp` crash recovery)
- **Crypto envelope v2:** `PBKDF2-HMAC-SHA256` (600,000 iterations, UTF-8, 16-byte salt) + `AES-256-GCM` (12-byte IV, 128-bit tag, standard Base64)
- **Google Drive backup naming:** `pishisecure-backup-YYYY-MM-DDTHH-MM-SS.pishivault.json` (`drive.file` scope, token strictly in RAM)
- **Biometric storage:** Android Keystore `isecure_biometric_key` / `isecure_biometric` prefs (`BIOMETRIC_STRONG` + `CryptoObject`, per-use auth)
- **Release signing:** Same `keystore.enc` + CI secret injection (`ISECURE_ENC_PASSPHRASE`, `ISECURE_KEYSTORE_PASSWORD`, `ISECURE_KEY_ALIAS`, `ISECURE_KEY_PASSWORD`), verifying cert SHA-256 `f411316843add5339f1994f23c903b63b65a5cdd4e5d55d595bbe0bcbbd7439b`

## Key Security & Reliability Improvements over v2.0.8

- Pure Kotlin `Base64Codec` & API-23-safe `FileVaultStore` (zero `java.util.Base64` / `java.nio.file` API 26+ crashes on Android 6–7)
- `coreLibraryDesugaring` enabled for `java.time.Instant`
- Strictly minimal permissions: `INTERNET`, `USE_BIOMETRIC`, `REQUEST_INSTALL_PACKAGES` (`allowBackup="false"`, `file_paths.xml` scoped to `cacheDir/updates/`)
- Immediate lock on `Lifecycle.Event.ON_STOP` (respecting external flow suppression window) & volatile `sessionKey` zeroing on lock
- `BIOMETRIC_STRONG` only with `CryptoObject` (prevents crashes on Class-2 weak sensors) + explicit `KeyPermanentlyInvalidatedException` recovery
- Fail-safe clipboard hygiene (`EXTRA_IS_SENSITIVE` on API 33+, non-null `coerceToText(appContext)`, clears safely on Android 10+ background restrictions)
- **Change Master Password** flow (re-keys vault with fresh salt, atomically saves, resets biometric secret)
- Full **Google Drive** support (sign-in/out, list/refresh, create, overwrite with confirmation, restore with `Instant`-based merge, delete with confirmation)
- Reliable **SAF** local export/import (replacing WebView `<a download>`) with AUD-022 cancellation safety
- Honest fail-closed **in-app updater** (streaming SHA-256, HTTPS-only redirects, hard 4x byte cap, same-signer check, explicit `NeedsPermission` & `Failed` states)
- **11 languages** (`en, fa, ar, fr, de, es, it, pt, ru, tr, zh`) with full RTL support and **Light / Dark / true AMOLED / System** themes

## Build Instructions

Open `iSecure-Android/` in **Android Studio** (with Android SDK Platform 35 & Build-Tools 35.0.0 installed and JDK 17/21), or run from CLI:

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Signed release build (matching `.github/workflows/release.yml`):

```bash
ISECURE_KEYSTORE_PATH=/path/to/release.p12 \
ISECURE_KEYSTORE_PASSWORD=... \
ISECURE_KEY_ALIAS=... \
ISECURE_KEY_PASSWORD=... \
./gradlew assembleRelease
```

## Project Structure

- `app/src/main/java/com/isecure/app/core/model/` — Wire models & settings
- `app/src/main/java/com/isecure/app/core/crypto/` — `Base64Codec`, `VaultCrypto`, `VaultCipher`
- `app/src/main/java/com/isecure/app/core/logic/` — `VaultLogic`, `PasswordGenerator`
- `app/src/main/java/com/isecure/app/core/i18n/` — Generated 11-locale tables (`186` keys each)
- `app/src/main/java/com/isecure/app/core/storage/` — `FileVaultStore` (AUD-015), `SharedPrefsSettingsStore`
- `app/src/main/java/com/isecure/app/core/security/` — `BiometricManagerHelper`, `ClipboardHelper`, `ScreenSecurity`
- `app/src/main/java/com/isecure/app/core/drive/` — `HttpTransport`, `DriveAuthManager`, `DriveBackupService`
- `app/src/main/java/com/isecure/app/core/files/` — `SafFileExchange`
- `app/src/main/java/com/isecure/app/core/update/` — `UpdateFeed`, `AndroidAppUpdater`
- `app/src/main/java/com/isecure/app/state/` — `VaultState`
- `app/src/main/java/com/isecure/app/ui/` — Material 3 theme, components, and all screens
- `app/src/test/java/com/isecure/app/` — Unit tests & cross-implementation crypto vectors
