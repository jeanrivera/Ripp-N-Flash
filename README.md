# Ripp-N-Flash

![Ripp-N-Flash logo](logo-preview.png)

Android app combining **otaripper** (Rust OTA extractor) with **KernelFlasher** root kernel-flashing tools in a single self-contained APK.

- **Package:** `com.otaripper.android`
- **App name:** Ripp-N-Flash
- **Version:** 1.1.4 (build 6)
- **Min SDK:** 29 (Android 10), **Target/Compile SDK:** 36
- **ABI:** arm64-v8a
- **GitHub:** https://github.com/jeanrivera/Ripp-N-Flash
- **Release APK:** [Ripp-N-Flash latest release](https://github.com/jeanrivera/Ripp-N-Flash/releases/latest) (asset `Ripp-N-Flash-1.1.4-release.apk`)

## Features

### Extractor (no root required)
- Local OTA `rom.zip` / `payload.bin` or remote HTTP URL streaming (built-in rustls, no external apps).
- Automatically lists partitions when a file is selected, showing each partition's size and type with checkmarks (all selected by default).
- Shows total selected size, free space on the Working Folder storage and warns/blocks if there is not enough space.
- Options: selective extraction, threads, `--strict`, `--no-verify`, `--print-hash`, `--sanity`, `--stats`, no auto-open, clean `extracted_*` folders.
- Pipelined SHA-256 verification, zstd/xz(BCJ)/bzip2, zero-copy mmap, NEON, cancellation, transactional cleanup (from otaripper 3.7.0).
- **ARB Scan:** Qualcomm OEM anti-rollback metadata from bootloader image, OTA zip, payload.bin, EDL folder, or URL.
- **This Device ARB:** root-gated check that reads the active slot's bootloader partition (`xbl_config`) and reports the current device ARB index (e.g., `ARB 1`, Major/Minor) using otaripper's arbscan.
- Foreground service + wake lock keep long jobs alive with screen off.

### Kernel Flasher (greyed out/locked until root is confirmed)
All controls are disabled and dimmed until the app verifies `su` returns uid 0. Root must be provided by the user's root manager (Magisk / KernelSU / KernelSU Next / APatch).
- Device/slot info: model, build, kernel, HAL, SUSFS, slot suffix, boot format/header/kernel/ramdisk, boot SHA1, bootable/successful flags, vendor_dlkm status.
- Slot selection A/B (defaults to inactive slot), active-slot flash warnings.
- Flash AnyKernel3 zip (standard and mkbootfs variants), with inactive-slot prefix spoofing and restore.
- Flash partition image (`boot`, `dtbo`, `init_boot`, `recovery`, `system_dlkm`, `vbmeta`, `vendor_boot`, `vendor_dlkm`, `vendor_kernel_boot`) including logical partition handling (lptools/httools) and block-device flashing with SHA-256 logging.
- Flash KernelSU LKM driver (`.ko`) by patching boot/init_boot/vendor_boot ramdisk with magiskboot + bundled ksuinit.
- Backup selected kernel partitions to `<working folder>/KernelFlasher/backups/<timestamp>_<slot>` with `backup.json` and SHA-256 hashes; list/restore (verifies hashes first)/delete; save AK3 zip as backup and flash it later.
- Optional auto-backup before flashing.
- Vendor DLKM mount/unmount/map/unmap, switch active slot, save dmesg/logcat/ramoops, save logs, reboot to system/recovery/bootloader/download/EDL.
- All helper binaries and AK3 scripts are bundled inside the APK (assets/bin, assets) and extracted at runtime — no Termux or other app needed.

### Themes, Fonts, Updates, About
- Themes: System default, Light, Dark, AMOLED Black (pure black), Midnight Blue, Dynamic (Material You).
- Fonts: **JetBrains Mono (default)** plus System (Roboto), System Monospace, Sans Serif, Serif.
- Updates:
  - **KernelFlasher helpers** can be updated from GitHub (`fatalcoder524/KernelFlasher`, branch `allow-errors`) at runtime into `filesDir/updated_helpers` with validation and SHA-256 recording; bundled helpers remain as fallback and can be restored.
  - **APK update**: enter a GitHub `owner/repo` whose latest release has a `.apk` asset (e.g. `jeanrivera/Ripp-N-Flash`), or a direct HTTPS APK URL. The app downloads it and opens Android's package installer. (Non-root otaripper native code cannot be executed from writable app storage on Android 10+, so otaripper updates ship in a new APK.)
- About & Credits section.

## Important: root on KernelSU Next
On KernelSU Next builds where `SU compatibility` is enabled, `su` may only be visible to apps explicitly allowed in the manager:
1. Open **KernelSU Next -> Superuser** (or App Profile), select **Ripp-N-Flash** (`com.otaripper.android`), enable **Superuser**.
2. Ensure **Settings -> SU compatibility** is enabled.
3. Return to the app and tap **Grant / Recheck Root Access** (or restart the app).

On Magisk/APatch, approve the root prompt. Without root, the Extractor and ARB Scan tabs work normally and the Kernel Flasher stays locked.

## Build

Requirements:
- Android SDK platform 36, build-tools 36.x/37.x, NDK r28c (`~/Android/Sdk/ndk/android-ndk-r28c`)
- JDK 21
- Rust with `aarch64-linux-android` target

```bash
# Rebuild bundled otaripper Rust binary (optional; prebuilt binary is already in jniLibs)
./build-rust.sh

export JAVA_HOME=/usr/lib/jvm/java-21-openjdk
export ANDROID_HOME=~/Android/Sdk
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

Release signing uses a local keystore at `keystore/ripp-n-flash.jks` (alias `rippnflash`, default store/key password `rippnflash`, overridable via `RIPP_SIGNING_*` environment variables). The keystore is not committed to git; keep it safe for future APK updates so Android accepts them as updates.

## Architecture
- **UI:** Kotlin + Jetpack Compose (Material 3), themes, fonts, SAF folder picker, `MANAGE_EXTERNAL_STORAGE` for real filesystem paths, foreground service, FileProvider for APK updates.
- **Core extractor/ARB:** upstream otaripper 3.7.0 compiled for `aarch64-linux-android` as `libotaripper.so` in `jniLibs`, executed from the app's native library directory (root-free and not blocked by Android 10+ W^X).
- **Flasher:** Kotlin orchestration of root commands via `su` using bundled helper binaries/scripts from the KernelFlasher fork; root detection and operation gating in `RootShell` / `AppViewModel` / `FlasherManager`.

## Credits & Licenses

### Special Thanks
- **P.A.N.Z. (DerpFest team)** — credit for their work for the community, and for motivating me to get more involved in the Android scene and development.
- **Jonas Salo** — credit for his work for the community, and for motivating me to get more involved in the Android scene and development.

### Projects & Components
- **otaripper** — created by **Syed Insaf** (https://github.com/syedinsaf/otaripper), v3.7.0, Apache-2.0.
- **KernelFlasher** — original project created by **capntrips** (https://github.com/capntrips/KernelFlasher), MIT. Flasher features based on the fork **fatalcoder524/KernelFlasher** (https://github.com/fatalcoder524/KernelFlasher), branch `allow-errors`, by **fatalcoder524**.
- **AnyKernel3** — created by **osm0sis** (https://github.com/osm0sis/AnyKernel3).
- Bundled components: **Magisk magiskboot** by topjohnwu, **BusyBox**, httools/lptools/mkbootfs, ksuinit.
- **JetBrains Mono** — SIL Open Font License 1.1 (license in `assets/licenses/JetBrainsMono-OFL.txt`).

### Root Solution Sources & Creators (fetched live; not bundled)
Root solution artifacts and manager APKs are downloaded at runtime from each project's official GitHub repository; no root binaries or APKs are bundled in Ripp-N-Flash.
- **KernelSU** — created by **tiann (weishu)** — https://github.com/tiann/KernelSU — GPL-3.0.
- **KernelSU-Next** — by **rifsxd** and KernelSU-Next contributors, based on KernelSU — https://github.com/KernelSU-Next/KernelSU-Next — GPL-3.0.
- **BakaSU / ReSukiSU** — by Baka-SU contributors, based on KernelSU — https://github.com/Baka-SU/BakaSU — GPL-3.0.
- **FinaSU** — by **LyraVoid** and contributors, based on KernelSU — https://github.com/LyraVoid/FinaSU — GPL-3.0.
- **SukiSU-Nova** — by SukiSU-Nova contributors, based on KernelSU — https://github.com/SukiSU-Nova/SukiSU-Nova — GPL-3.0.
- **YukiSU** — by **Rouyashiki** and contributors, based on KernelSU — https://github.com/Rouyashiki/YukiSU — GPL-3.0.
- **Magisk** — created by **topjohnwu (John Wu)** — https://github.com/topjohnwu/Magisk — GPL-3.0.
- **APatch** — created by **bmax121** and contributors — https://github.com/bmax121/APatch — GPL-3.0.

Full notices: `NOTICE.md` and `app/src/main/assets/licenses/`.
