#!/usr/bin/env bash
# Rebuild the bundled otaripper ARM64 binary and place it in jniLibs.
set -euo pipefail
cd "$(dirname "$0")"

NDK="${ANDROID_NDK_HOME:-$HOME/Android/Sdk/ndk/android-ndk-r28c}"
TOOLCHAIN="$NDK/toolchains/llvm/prebuilt/linux-x86_64"
export PATH="$TOOLCHAIN/bin:$PATH"
export CC_aarch64_linux_android="$TOOLCHAIN/bin/aarch64-linux-android29-clang"
export CXX_aarch64_linux_android="$TOOLCHAIN/bin/aarch64-linux-android29-clang++"
export AR_aarch64_linux_android="$TOOLCHAIN/bin/llvm-ar"
export RANLIB_aarch64_linux_android="$TOOLCHAIN/bin/llvm-ranlib"
export CARGO_TARGET_AARCH64_LINUX_ANDROID_LINKER="$TOOLCHAIN/bin/aarch64-linux-android29-clang"
export CARGO_TARGET_DIR="${CARGO_TARGET_DIR:-target-rust}"

cargo build --manifest-path rust/Cargo.toml --release --target aarch64-linux-android
mkdir -p app/src/main/jniLibs/arm64-v8a
cp "$CARGO_TARGET_DIR/aarch64-linux-android/release/otaripper" app/src/main/jniLibs/arm64-v8a/libotaripper.so
chmod 755 app/src/main/jniLibs/arm64-v8a/libotaripper.so
echo "Updated app/src/main/jniLibs/arm64-v8a/libotaripper.so"
