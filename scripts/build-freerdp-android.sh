#!/usr/bin/env bash
set -euo pipefail

# Cross-compiles OpenSSL 3.x and FreeRDP 3.x as static PIC libraries for Android ABIs.
# Output layout: app/src/main/cpp/prebuilt/<abi>/{include,lib}

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WORK_DIR="${WORK_DIR:-$ROOT_DIR/build-native}"
PREBUILT_DIR="$ROOT_DIR/app/src/main/cpp/prebuilt"

OPENSSL_VERSION="${OPENSSL_VERSION:-3.3.2}"
FREERDP_VERSION="${FREERDP_VERSION:-3.14.1}"
ANDROID_API="${ANDROID_API:-26}"
ABIS="${ABIS:-arm64-v8a armeabi-v7a}"
JOBS="$(nproc 2>/dev/null || echo 4)"

if [ -z "${ANDROID_NDK_HOME:-}" ]; then
  if [ -n "${ANDROID_NDK_ROOT:-}" ]; then
    ANDROID_NDK_HOME="$ANDROID_NDK_ROOT"
  else
    echo "ERROR: ANDROID_NDK_HOME is not set." >&2
    exit 1
  fi
fi

HOST_OS="$(uname -s | tr '[:upper:]' '[:lower:]')"
case "$HOST_OS" in
  linux*)  HOST_TAG="linux-x86_64" ;;
  darwin*) HOST_TAG="darwin-x86_64" ;;
  *)       echo "Unsupported host OS: $HOST_OS" >&2; exit 1 ;;
esac

TOOLCHAIN="$ANDROID_NDK_HOME/toolchains/llvm/prebuilt/$HOST_TAG"
CMAKE_TOOLCHAIN="$ANDROID_NDK_HOME/build/cmake/android.toolchain.cmake"

mkdir -p "$WORK_DIR/src" "$PREBUILT_DIR"

# 1. Fetch OpenSSL source once
OPENSSL_SRC="$WORK_DIR/src/openssl-$OPENSSL_VERSION"
if [ ! -d "$OPENSSL_SRC" ]; then
  echo "==> Downloading OpenSSL $OPENSSL_VERSION..."
  curl -fsSL "https://github.com/openssl/openssl/releases/download/openssl-${OPENSSL_VERSION}/openssl-${OPENSSL_VERSION}.tar.gz" \
    -o "$WORK_DIR/src/openssl.tar.gz"
  tar -xzf "$WORK_DIR/src/openssl.tar.gz" -C "$WORK_DIR/src"
fi

# 2. Fetch FreeRDP source once
FREERDP_SRC="$WORK_DIR/src/FreeRDP-$FREERDP_VERSION"
if [ ! -d "$FREERDP_SRC" ]; then
  echo "==> Downloading FreeRDP $FREERDP_VERSION..."
  curl -fsSL "https://github.com/FreeRDP/FreeRDP/archive/refs/tags/${FREERDP_VERSION}.tar.gz" \
    -o "$WORK_DIR/src/freerdp.tar.gz"
  tar -xzf "$WORK_DIR/src/freerdp.tar.gz" -C "$WORK_DIR/src"
fi

build_for_abi() {
  local ABI="$1"
  local PREFIX="$PREBUILT_DIR/$ABI"
  local OPENSSL_TARGET=""

  case "$ABI" in
    arm64-v8a)   OPENSSL_TARGET="android-arm64" ;;
    armeabi-v7a) OPENSSL_TARGET="android-arm" ;;
    x86_64)      OPENSSL_TARGET="android-x86_64" ;;
    x86)         OPENSSL_TARGET="android-x86" ;;
    *)           echo "Unsupported ABI: $ABI" >&2; exit 1 ;;
  esac

  if [ -f "$PREFIX/lib/libfreerdp-client3.a" ] && [ -f "$PREFIX/lib/libfreerdp3.a" ] && [ -f "$PREFIX/lib/libwinpr3.a" ] && [ -f "$PREFIX/lib/libssl.a" ]; then
    echo "==> [$ABI] Prebuilt libraries already present, skipping."
    return 0
  fi

  mkdir -p "$PREFIX"

  # --- Build OpenSSL (static PIC) ---
  echo "==> [$ABI] Building OpenSSL $OPENSSL_VERSION..."
  local OPENSSL_BUILD="$WORK_DIR/build-openssl-$ABI"
  rm -rf "$OPENSSL_BUILD"
  mkdir -p "$OPENSSL_BUILD"

  (
    cd "$OPENSSL_BUILD"
    export ANDROID_NDK_ROOT="$ANDROID_NDK_HOME"
    export PATH="$TOOLCHAIN/bin:$PATH"
    "$OPENSSL_SRC/Configure" "$OPENSSL_TARGET" \
      -D__ANDROID_API__="$ANDROID_API" \
      --prefix="$PREFIX" \
      --openssldir="$PREFIX/ssl" \
      no-shared \
      no-tests \
      no-ui-console \
      no-docs \
      -fPIC
    make -j"$JOBS" build_libs
    make install_dev
  )

  # --- Build FreeRDP 3.x (static PIC with MediaCodec H.264 + RDPGFX + DISP) ---
  echo "==> [$ABI] Building FreeRDP $FREERDP_VERSION..."
  local FREERDP_BUILD="$WORK_DIR/build-freerdp-$ABI"
  rm -rf "$FREERDP_BUILD"
  mkdir -p "$FREERDP_BUILD"

  cmake -S "$FREERDP_SRC" -B "$FREERDP_BUILD" \
    -G Ninja \
    -DCMAKE_TOOLCHAIN_FILE="$CMAKE_TOOLCHAIN" \
    -DANDROID_ABI="$ABI" \
    -DANDROID_PLATFORM="android-$ANDROID_API" \
    -DANDROID_STL="c++_shared" \
    -DCMAKE_BUILD_TYPE=Release \
    -DCMAKE_INSTALL_PREFIX="$PREFIX" \
    -DCMAKE_PREFIX_PATH="$PREFIX" \
    -DCMAKE_POSITION_INDEPENDENT_CODE=ON \
    -DBUILD_SHARED_LIBS=OFF \
    -DBUILD_TESTING=OFF \
    -DOPENSSL_ROOT_DIR="$PREFIX" \
    -DOPENSSL_INCLUDE_DIR="$PREFIX/include" \
    -DOPENSSL_CRYPTO_LIBRARY="$PREFIX/lib/libcrypto.a" \
    -DOPENSSL_SSL_LIBRARY="$PREFIX/lib/libssl.a" \
    -DWITH_OPENSSL=ON \
    -DWITH_MEDIACODEC=ON \
    -DWITH_CLIENT=ON \
    -DWITH_CLIENT_COMMON=ON \
    -DWITH_CLIENT_CHANNELS=ON \
    -DWITH_CLIENT_SDL=OFF \
    -DWITH_CLIENT_MAC=OFF \
    -DWITH_SERVER=OFF \
    -DWITH_SAMPLE=OFF \
    -DWITH_MANPAGES=OFF \
    -DWITH_WAYLAND=OFF \
    -DWITH_X11=OFF \
    -DWITH_CUPS=OFF \
    -DWITH_PCSC=OFF \
    -DWITH_CAIRO=OFF \
    -DWITH_SWSCALE=OFF \
    -DWITH_FFMPEG=OFF \
    -DWITH_DSP_FFMPEG=OFF \
    -DWITH_VIDEO_FFMPEG=OFF \
    -DWITH_AAD=OFF \
    -DWITH_WEBVIEW=OFF \
    -DWITH_JSON_DISABLED=ON \
    -DWITH_FUSE=OFF \
    -DWITH_GSSAPI=OFF \
    -DWITH_KRB5=OFF \
    -DWITH_PKCS11=OFF \
    -DWITH_SMARTCARD_EMULATE=OFF \
    -DWITH_URBDRC_CLIENT=OFF \
    -DWITH_LAME=OFF \
    -DWITH_FAAD2=OFF \
    -DWITH_FAAC=OFF \
    -DWITH_SOXR=OFF \
    -DWITH_OPUS=OFF \
    -DWITH_LIBSYSTEMD=OFF \
    -DWITH_ALSA=OFF \
    -DWITH_PULSE=OFF \
    -DWITH_OSS=OFF \
    -DWITH_OPENSLES=OFF \
    -DCHANNEL_RDPGFX=ON \
    -DCHANNEL_RDPGFX_CLIENT=ON \
    -DCHANNEL_DISP=ON \
    -DCHANNEL_DISP_CLIENT=ON \
    -DCHANNEL_DRDYNVC=ON \
    -DCHANNEL_DRDYNVC_CLIENT=ON \
    -DCHANNEL_CLIPRDR=OFF \
    -DCHANNEL_CLIPRDR_CLIENT=OFF \
    -DCHANNEL_RDPDR=OFF \
    -DCHANNEL_RDPDR_CLIENT=OFF \
    -DCHANNEL_RDPSND=OFF \
    -DCHANNEL_RDPSND_CLIENT=OFF \
    -DCHANNEL_AUDIN=OFF \
    -DCHANNEL_AUDIN_CLIENT=OFF \
    -DCHANNEL_ENCOMSP=OFF \
    -DCHANNEL_ENCOMSP_CLIENT=OFF \
    -DCHANNEL_REMDESK=OFF \
    -DCHANNEL_REMDESK_CLIENT=OFF \
    -DCHANNEL_RAIL=OFF \
    -DCHANNEL_RAIL_CLIENT=OFF \
    -DCHANNEL_ECHO=OFF \
    -DCHANNEL_ECHO_CLIENT=OFF \
    -DCHANNEL_GEOMETRY=OFF \
    -DCHANNEL_GEOMETRY_CLIENT=OFF \
    -DCHANNEL_VIDEO=OFF \
    -DCHANNEL_VIDEO_CLIENT=OFF \
    -DCHANNEL_RDP2TCP=OFF \
    -DCHANNEL_RDP2TCP_CLIENT=OFF \
    -DCHANNEL_RDPEI=OFF \
    -DCHANNEL_RDPEI_CLIENT=OFF \
    -DCHANNEL_RDPECAM=OFF \
    -DCHANNEL_RDPECAM_CLIENT=OFF \
    -DCHANNEL_RDPEAR=OFF \
    -DCHANNEL_RDPEAR_CLIENT=OFF \
    -DCHANNEL_LOCATION=OFF \
    -DCHANNEL_LOCATION_CLIENT=OFF \
    -DCHANNEL_AINPUT=OFF \
    -DCHANNEL_AINPUT_CLIENT=OFF \
    -DCHANNEL_SSHAGENT=OFF \
    -DCHANNEL_SSHAGENT_CLIENT=OFF \
    -DCHANNEL_TELEMETRY=OFF \
    -DCHANNEL_TELEMETRY_CLIENT=OFF \
    -DCHANNEL_GFXREDIR=OFF \
    -DCHANNEL_GFXREDIR_CLIENT=OFF \
    -DCHANNEL_URBDRC=OFF \
    -DCHANNEL_URBDRC_CLIENT=OFF \
    -DCHANNEL_DRIVE=OFF \
    -DCHANNEL_DRIVE_CLIENT=OFF \
    -DCHANNEL_PRINTER=OFF \
    -DCHANNEL_PRINTER_CLIENT=OFF \
    -DCHANNEL_SERIAL=OFF \
    -DCHANNEL_SERIAL_CLIENT=OFF \
    -DCHANNEL_PARALLEL=OFF \
    -DCHANNEL_PARALLEL_CLIENT=OFF \
    -DCHANNEL_SMARTCARD=OFF \
    -DCHANNEL_SMARTCARD_CLIENT=OFF \
    -DWITH_VERBOSE_WINPR_ASSERT=OFF \
    -DWITH_INTERNAL_RC4=ON \
    -DWITH_INTERNAL_MD4=ON \
    -DWITH_INTERNAL_MD5=ON

  cmake --build "$FREERDP_BUILD" -j"$JOBS"
  cmake --install "$FREERDP_BUILD"

  echo "==> [$ABI] Verification:"
  ls -lh "$PREFIX/lib/"*.a
}

for abi in $ABIS; do
  build_for_abi "$abi"
done

echo "==> FreeRDP Android native build completed for: $ABIS"
