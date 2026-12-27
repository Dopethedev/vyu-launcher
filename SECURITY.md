# Security & Privacy Policy

Vyu Launcher is designed to be **offline by construction**.

## Privacy & Security Architecture

- **Zero Internet Permission:** `dev.vyu.launcher` does not request `android.permission.INTERNET` and bundles no ad SDKs, crash reporters, or analytics.
- **Minimal Permissions (verified on every build):**
  - `android.permission.ACCESS_NETWORK_STATE` — read-only Wi-Fi status indicator.
  - `dev.vyu.launcher.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION` — AndroidX signature-level permission protecting internal broadcasts.
- **Encrypted Private Wallpapers:** Photos selected via Android's system Photo Picker are imported with bounded dimensions (EXIF stripped, no persistent URI grants) and stored encrypted at rest using a per-install Android Keystore **AES-256-GCM** key (`PhotoVault.kt`).
- **Screen & Backup Protection:** `FLAG_SECURE` and Android 13+ Recents screenshot blocking protect visible private wallpapers by default (`ScreenGuard.kt`). Android Auto Backup and device-to-device transfer are explicitly excluded across all five storage domains (`app/src/main/res/xml/extraction.xml`).
- **Tamper-Evident Offline Backups:** `.vyu` layout backups are read/written exclusively via Android's Storage Access Framework (zero storage permissions), verified with SHA-256, bounded in size, and automatically strip private photo tokens on export.

## Verifying Official APKs

Official `v1.11.0-beta` and later release APKs are signed with Vyu's permanent RSA-4096 certificate:

- **Certificate DN:** `CN=Vyu Launcher, O=Vyu`
- **Certificate SHA-256:** `ff64e314e118e58e3418b7a4b4b090528609afb21f2255d11861219b5f45feb1`

Verify a downloaded APK against the release checksum and signature:

```sh
sha256sum -c SHA256SUMS.txt
VYU_RELEASE_CERT_SHA256=ff64e314e118e58e3418b7a4b4b090528609afb21f2255d11861219b5f45feb1 \
  tools/verify-apk.sh Vyu-1.11.0-beta.apk release
```

## Reporting a Vulnerability

If you discover a security or privacy issue in Vyu Launcher:

1. **Do not** publish exploit details in a public issue before a fix is available.
2. Open a private report via [GitHub Security Advisories](https://github.com/Dopethedev/vyu-launcher/security/advisories/new).
3. Include the Vyu version, Android version, device model, and clear reproduction steps.
