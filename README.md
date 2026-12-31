PRIVATE FOLDER Android Studio project

Build:
1. Install Android Studio (latest stable) and Android SDK Platform 35.
2. Open this project folder.
3. Let Gradle sync complete.
4. Build > Build APK(s) > Build APK(s).
5. Install app/build/outputs/apk/debug/app-debug.apk on your Android phone.

Included:
- PIN setup/login and lock
- AES-GCM encrypted file import into app-private internal storage
- Browse/decrypt/open and delete imported files
- Installed-app list with launch action
- PIN change screen
- Device biometric verification prompt (PIN still required to unlock encrypted vault)

Important platform boundary:
Android regular apps cannot hide other installed apps from the system launcher, clone them into a private isolated profile, or provide Motorola Secure Folder's OS-level app container without OEM/system privileges or supported Android Private Space. This project provides encrypted file vault functionality, not app cloning/hiding.
For production-grade protection, add Android Keystore-backed key derivation, robust recovery, security review, large-file streaming encryption, secure temp-file lifecycle, and device-specific testing.
