# Ripp-N-Flash — third-party notices

## Special Thanks
- **P.A.N.Z. (DerpFest team)** — credit for their work for the community, and for motivating me to get more involved in the Android scene and development.
- **Jonas Salo** — credit for his work for the community, and for motivating me to get more involved in the Android scene and development.

This app bundles or is derived from the following open-source projects:

- **otaripper** v3.8.1 — Copyright Syed Insaf — Apache License 2.0
  https://github.com/syedinsaf/otaripper (official release binary bundled; full license in `app/src/main/assets/licenses/otaripper-LICENSE.txt`)
- **KernelFlasher** v1.6.0 — Copyright (c) 2022 capntrips — MIT License
  https://github.com/fatalcoder524/KernelFlasher (license in `app/src/main/assets/licenses/KernelFlasher-LICENSE.txt`)
  Bundled helper binaries and scripts originate from KernelFlasher:
  `magiskboot`, `busybox`, `httools_static`, `lptools_static`, `bootctl`, `mkbootfs`, `ksuinit`,
  `flash_ak3.sh`, `flash_ak3_mkbootfs.sh`.
- **AnyKernel3** — created by osm0sis — https://github.com/osm0sis/AnyKernel3
  (Ripp-N-Flash supports flashing AnyKernel3 packages; AK3 flash scripts/workflow come from the KernelFlasher fork.)
- **OnePlus-antirollchecker** — by **Bartixxx32** — https://github.com/Bartixxx32/OnePlus-antirollchecker
  ARB detection approach (multi-partition max, ELF hash-table v8 layout, embedded ELF64 scanning)
  informed Ripp-N-Flash's clean-room Kotlin implementation, which builds on otaripper's
  original ARB scanner by Syed Insaf. No source code is copied and no additional license
  is asserted by that repository.
- **arbextract** — original xbl_config ARB extraction concept by **Jonas Salo (koaaN)** — https://github.com/koaaN/arbextract
- **AK3-Sync** — by **fatalcoder524** — https://github.com/fatalcoder524/AK3-Sync — GPL-3.0
  Inspired Ripp-N-Flash's native AK3 Sync feature (follow GitHub Releases/CI, verify digests, download/flash AnyKernel3 zips). No AK3-Sync source code is copied.
- **Magisk** (`magiskboot`) — GPL-3.0 — https://github.com/topjohnwu/Magisk
- **BusyBox** — GPL-2.0 — https://busybox.net/
- **liblp / httools / lptools** — from KernelFlasher's dependency set, see upstream notices.

## Root Solution Sources & Creators (fetched live; not bundled)
Root solution artifacts and manager APKs are downloaded at runtime from each project's official GitHub repository; no root binaries or APKs are bundled in Ripp-N-Flash.

- **KernelSU** — created by tiann (weishu) — https://github.com/tiann/KernelSU — GPL-3.0
- **KernelSU-Next** — by rifsxd and KernelSU-Next contributors, based on KernelSU — https://github.com/KernelSU-Next/KernelSU-Next — GPL-3.0
- **BakaSU / ReSukiSU** — by Baka-SU contributors, based on KernelSU — https://github.com/Baka-SU/BakaSU — GPL-3.0
- **FinaSU** — by LyraVoid and contributors, based on KernelSU — https://github.com/LyraVoid/FinaSU — GPL-3.0
- **SukiSU-Nova** — by SukiSU-Nova contributors, based on KernelSU — https://github.com/SukiSU-Nova/SukiSU-Nova — GPL-3.0
- **YukiSU** — by Rouyashiki and contributors, based on KernelSU — https://github.com/Rouyashiki/YukiSU — GPL-3.0
- **Magisk** — created by topjohnwu (John Wu) — https://github.com/topjohnwu/Magisk — GPL-3.0
- **APatch** — created by bmax121 and contributors — https://github.com/bmax121/APatch — GPL-3.0
- **JetBrains Mono** — Copyright 2020 The JetBrains Mono Project Authors — SIL Open Font License 1.1
  https://github.com/JetBrains/JetBrainsMono (bundled font files in `res/font/`, license in `assets/licenses/JetBrainsMono-OFL.txt`).
- **Rust crates** used by otaripper include ring, rustls, zstd, liblzma, bzip2, prost, rayon, zip,
  mimalloc, reqwest, clap and others under their respective licenses (MIT/Apache-2.0/BSD).

Android platform icons: none copied; app icon is original.

