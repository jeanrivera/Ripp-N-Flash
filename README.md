# Ripp-N-Flash

![Ripp-N-Flash logo](logo-preview.png)

Android app combining **otaripper** (Rust OTA extractor) with **KernelFlasher** root kernel-flashing tools and a live **Root Patch** tab for patching `boot` / `init_boot` with popular root solutions, in a single self-contained APK.

- **Package:** `com.otaripper.android`
- **App name:** Ripp-N-Flash
- **Version:** 1.2.4-beta.3 (build 19)
- **Min SDK:** 29 (Android 10), **Target/Compile SDK:** 36
- **ABI:** arm64-v8a
- **GitHub:** https://github.com/jeanrivera/Ripp-N-Flash
- **XDA thread:** https://xdaforums.com/t/app-ripp-n-flash-full-ota-extractor-kernel-flasher-backup-root-patcher-arb-scanner.4814004/
- **Release APK:** [Ripp-N-Flash latest release](https://github.com/jeanrivera/Ripp-N-Flash/releases/latest) (asset `Ripp-N-Flash-1.2.4-beta.3-release.apk`)

## Features

### Extractor (no root required)
- Local OTA `rom.zip` / `payload.bin` or remote HTTP URL streaming (built-in rustls, no external apps).
- Factory image ZIPs: auto-detects nested `image-*.zip` archives (e.g. Google factory packages) and lists/extracts selected raw `.img` images from local files or remote URLs without downloading the whole archive first.
- Automatically lists partitions when a file is selected, showing each partition's size and type with checkmarks (all selected by default).
- Shows total selected size, free space on the Working Folder storage and warns/blocks if there is not enough space.
- Options: selective extraction, threads, `--strict`, `--no-verify`, `--print-hash`, `--sanity`, `--stats`, no auto-open, clean `extracted_*` folders.
- Pipelined SHA-256 verification, zstd/xz(BCJ)/bzip2, zero-copy mmap, NEON, cancellation, transactional cleanup (from otaripper 3.8.1).
- **ARB Scan:** robust Qualcomm OEM anti-rollback metadata detection across signed bootloader partitions (`xbl_config`, `tz`, `xbl`, `abl`, `uefi`, `hyp`, `keymaster`, `xbl_ramdump`) for bootloader images, OTA zip, payload.bin, factory ZIP, EDL folder, or URL. Supports newer ELF hash-table v8 layouts and embedded ELF64 images, reporting the highest ARB found (inspired by Bartixxx32/OnePlus-antirollchecker and Jonas Salo/koaaN arbextract).
- **This Device ARB:** root-gated check that reads the active slot's signed bootloader partitions (starting with `xbl_config` and `tz`) and reports the highest parseable ARB index found (e.g., `ARB 1`, Major/Minor), including newer v8/embedded-ELF layouts.
- Foreground service + wake lock keep long jobs alive with screen off.
- **Live extraction notification:** shows current status and a progress bar while extracting; on success it changes to a dismissible **Extraction successful** reminder notification that stays until the user dismisses or taps it (tapping opens the app).
- The app version is shown next to the main title.

### Kernel Flasher (greyed out/locked until root is confirmed)
All controls are disabled and dimmed until the app verifies `su` returns uid 0. Root must be provided by the user's root manager (Magisk / KernelSU / KernelSU Next / APatch).
- Device/slot info: model, build, kernel, HAL, SUSFS, slot suffix, boot format/header/kernel/ramdisk, boot SHA1, bootable/successful flags, vendor_dlkm status.
- Slot selection A/B (defaults to inactive slot), active-slot flash warnings.
- Flash AnyKernel3 zip (standard and mkbootfs variants), with inactive-slot prefix spoofing and restore.
- **AK3 Sync:** follow GitHub repositories, browse AnyKernel3 zips from Releases and Actions CI artifacts, verify available SHA-256 digests, save zips, or flash directly with slot confirmation, auto-backup, and logs. Uses the GitHub token from Root Patch for CI/private repos. Inspired by fatalcoder524/AK3-Sync (GPL-3.0); independent native Kotlin implementation, no code copied.
- Flash partition image (`boot`, `dtbo`, `init_boot`, `recovery`, `system_dlkm`, `vbmeta`, `vendor_boot`, `vendor_dlkm`, `vendor_kernel_boot`) including logical partition handling (lptools/httools) and block-device flashing with SHA-256 logging.
- Flash KernelSU LKM driver (`.ko`) by patching boot/init_boot/vendor_boot ramdisk with magiskboot + bundled ksuinit.
- Backup selected kernel partitions to `<working folder>/KernelFlasher/backups/<timestamp>_<slot>` with `backup.json` and SHA-256 hashes; list/restore (verifies hashes first)/delete; save AK3 zip as backup and flash it later.
- Optional auto-backup before flashing.
- Vendor DLKM mount/unmount/map/unmap, switch active slot, save dmesg/logcat/ramoops, save logs, reboot to system/recovery/bootloader/download/EDL.
- All helper binaries and AK3 scripts are bundled inside the APK (assets/bin, assets) and extracted at runtime — no Termux or other app needed.

### Root Patch (new tab; greyed out/locked until root is confirmed)
A dedicated root-gated tab for downloading and patching root solutions for `boot`, `init_boot`, `vendor_boot`, and `vendor_kernel_boot` (where available):
- **Supported root solutions:** KernelSU-Next, KernelSU, BakaSU (ReSukiSU), FinaSU, SukiSU-Nova, YukiSU, Magisk, and APatch.
- **Live online sources:** selects release / beta (where available) / Dev-CI channel and queries the project's official GitHub repository in real time. No root binaries, LKM modules, or manager APKs are bundled in the app. CI artifacts require an optional GitHub token with Actions read access.
- **Live source status:** shows the resolved release tag, matching manager APK, ksud/LKM assets for the device KMI, or CI run info as soon as a solution/channel is selected.
- **Image source:**
  - **Device partition:** reads `boot`, `init_boot`, `vendor_boot`, or `vendor_kernel_boot` from the selected slot (A/B if present), filtered per root solution (APatch: `boot` only).
  - **Image file:** pick a self-provided boot or vendor boot image (`boot.img`, `init_boot.img`, `vendor_boot.img`, `vendor_kernel_boot.img`). The app validates the header and auto-detects the image type (`ANDROID!` boot header vs `VNDRBOOT` vendor boot header), and auto-detects the KMI from the kernel when present (`boot.img`). For `init_boot`, `vendor_boot`, or `vendor_kernel_boot` (no kernel in the image), a KMI version dropdown is provided. Vendor boot images can be switched between `vendor_boot` and `vendor_kernel_boot` targets.
- **Vendor boot support:** `vendor_boot` (used as the ramdisk partition on some devices) is supported with KernelSU-family `ksud` and Magisk; `vendor_kernel_boot` (newer split vendor boot partition) is selectable for vendor boot images. APatch patches the kernel, so it remains `boot`-only.
- **Root solution actions:**
  - **Patch & Flash Root Image:** downloads the matching patch tools, patches the image, saves a copy, auto-backs up the target partition (optional), and flashes the selected slot with inactive-slot warnings.
  - **Patch Only & Save:** patches without flashing and automatically saves the patched image to `<working folder>/<Root Solution>/` (e.g. `KernelSU-Next/`).
  - **Download & Install Manager APK:** downloads the manager APK matching the selected root solution and channel and opens Android's installer.
- **APatch:** requires only `boot` (kernel patch) and an APatch SuperKey.
- **Logs:** root patch actions and results are shown in a dedicated Root Patch log/result card on the same tab.
- **Self-contained root tools:** helpers such as `magiskboot` are used from the app's existing KernelFlasher helper set; root solution artifacts are fetched live from GitHub at runtime.

### Themes, Fonts, Updates, About
- Themes: System default, Light, Dark, AMOLED Black (pure black), Midnight Blue, Dynamic (Material You).
- Fonts: **JetBrains Mono (default)** plus System (Roboto), System Monospace, Sans Serif, Serif.
- Updates:
  - **KernelFlasher helpers** can be updated from GitHub (`fatalcoder524/KernelFlasher`, branch `allow-errors`) at runtime into `filesDir/updated_helpers` with validation and SHA-256 recording; bundled helpers remain as fallback and can be restored.
  - **APK update**: enter a GitHub `owner/repo` whose latest release has a `.apk` asset (e.g. `jeanrivera/Ripp-N-Flash`), or a direct HTTPS APK URL. The app downloads it and opens Android's package installer. (Non-root otaripper native code cannot be executed from writable app storage on Android 10+, so otaripper updates ship in a new APK.)
- About & Credits section, including Special Thanks (P.A.N.Z. and Jonas Salo) at the top and full root solution source/creator credits.
- **13 languages:** English, Русский, Español, Português (Brasil), Français, Deutsch, 简体中文, 繁體中文, 日本語, 한국어, हिन्दी, العربية, Bahasa Indonesia. Long labels wrap across lines to avoid truncation.

## Important: root on KernelSU Next
On KernelSU Next builds where `SU compatibility` is enabled, `su` may only be visible to apps explicitly allowed in the manager:
1. Open **KernelSU Next -> Superuser** (or App Profile), select **Ripp-N-Flash** (`com.otaripper.android`), enable **Superuser**.
2. Ensure **Settings -> SU compatibility** is enabled.
3. Return to the app and tap **Grant / Recheck Root Access** (or restart the app).

On Magisk/APatch, approve the root prompt. Without root, the Extractor and ARB Scan tabs work normally and the Kernel Flasher and Root Patch tabs stay locked.

## Build

Requirements:
- Android SDK platform 36, build-tools 36.x/37.x
- JDK 21

```bash
# Optional: refresh the bundled otaripper binary from the official
# checksum-verified GitHub Release. Defaults to the LATEST release;
# pass a version (e.g. 3.8.1) to pin. The source is NOT vendored here —
# it lives at github.com/syedinsaf/otaripper.
./fetch-otaripper.sh

# Or refresh it as part of a Gradle build (opt-in; rewrites the tracked .so):
./gradlew assembleDebug -PfetchOtaripper=latest
./gradlew assembleDebug -PfetchOtaripper=3.8.1   # pin a version

export JAVA_HOME=/usr/lib/jvm/java-21-openjdk
export ANDROID_HOME=~/Android/Sdk
./gradlew :app:assembleDebug
./gradlew :app:assembleRelease
```

Release signing uses a local keystore at `keystore/ripp-n-flash.jks` (alias `rippnflash`, default store/key password `rippnflash`, overridable via `RIPP_SIGNING_*` environment variables). The keystore is not committed to git; keep it safe for future APK updates so Android accepts them as updates.

## Architecture
- **UI:** Kotlin + Jetpack Compose (Material 3), themes, fonts, SAF folder picker, `MANAGE_EXTERNAL_STORAGE` for real filesystem paths, foreground service, FileProvider for APK updates.
- **Core extractor/ARB:** otaripper 3.8.1 ARM64 binary shipped as `libotaripper.so` in `jniLibs` (official CI release build — refresh with `./fetch-otaripper.sh`), executed from the app's native library directory (root-free and not blocked by Android 10+ W^X).
- **Flasher:** Kotlin orchestration of root commands via `su` using bundled helper binaries/scripts from the KernelFlasher fork; root detection and operation gating in `RootShell` / `AppViewModel` / `FlasherManager`.
- **Root Patch:** `RootPatcher.kt` handles live GitHub release/CI artifact resolution, manager APK downloads, image probing/KMI detection, and patching via downloaded `ksud`, Magisk `boot_patch.sh`, or APatch `boot_patch.sh`; `AppViewModel` exposes root-gated state and actions.
- **Notifications:** `JobForegroundService` provides a throttled live-progress foreground notification and a separate dismissible extraction-success notification (`AUTO_CANCEL`, remains until user dismissal).

## Credits & Licenses

### Special Thanks
- **P.A.N.Z. (DerpFest team)** — credit for their work for the community, and for motivating me to get more involved in the Android scene and development.
- **Jonas Salo** — credit for his work for the community, and for motivating me to get more involved in the Android scene and development.

### Projects & Components
- **otaripper** — created by **Syed Insaf** (https://github.com/syedinsaf/otaripper), v3.8.1, Apache-2.0.
- **OnePlus-antirollchecker** — by **Bartixxx32** (https://github.com/Bartixxx32/OnePlus-antirollchecker): detection approach for hash-table v8/embedded ELF64 and multi-partition ARB max informed our clean-room Kotlin ARB implementation (built on the original otaripper ARB scanner by **Syed Insaf**); no source files were copied (repository has no explicit license).
- **arbextract** — original xbl_config ARB extraction concept by **Jonas Salo (koaaN)** (https://github.com/koaaN/arbextract).
- **AK3-Sync** — by **fatalcoder524** (https://github.com/fatalcoder524/AK3-Sync), GPL-3.0. Browse/follow GitHub Releases and Actions CI artifacts and flash AnyKernel3 builds; inspired the native clean-room Kotlin AK3 Sync feature. No AK3-Sync source code is copied.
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
