#!/usr/bin/env bash
set -euo pipefail

ndk="${1:-${ANDROID_NDK_HOME:-}}"
if [[ -z "$ndk" ]]; then
  echo "Usage: $0 <Android NDK r30 path>" >&2
  exit 1
fi
ndk=$(cd "$ndk" && pwd)
case "$(uname -s)" in
  Linux) host=linux-x86_64 ;;
  Darwin) host=darwin-x86_64 ;;
  *) echo "Run this script on Linux, macOS or WSL." >&2; exit 1 ;;
esac
tools="$ndk/toolchains/llvm/prebuilt/$host/bin"
output="$(cd "$(dirname "$0")/.." && pwd)/android/app/src/generated/jniLibs"
work="${STIKSOUND_TOOLS_CACHE:-${TMPDIR:-/tmp}/stiksound-media-tools}"
jobs="${STIKSOUND_BUILD_JOBS:-4}"
ffmpeg=9.1
quickjs=0.18.0
mkdir -p "$work"
cd "$work"

fetch() {
  local url=$1 archive=$2 digest=$3
  if [[ ! -f "$archive" ]]; then
    curl --fail --location --retry 2 --silent --show-error "$url" -o "$archive.part"
    mv "$archive.part" "$archive"
  fi
  if [[ "$(shasum -a 256 "$archive" | cut -d ' ' -f 1)" != "$digest" ]]; then
    echo "Checksum mismatch: $archive" >&2
    exit 1
  fi
}

fetch "https://ffmpeg.org/releases/ffmpeg-$ffmpeg.tar.xz" "ffmpeg-$ffmpeg.tar.xz" \
  1a4d394ae63d190a526cd052eb4415c156b5c5e2df37efab41a7de0b8fde2433
fetch "https://codeload.github.com/quickjs-ng/quickjs/tar.gz/refs/tags/v$quickjs" "quickjs-$quickjs.tar.gz" \
  28bcd89aa3683fd2a946537e5ce3f11cc46b5cbf3383c7561aaef3df5ff9f1dd
tar -xf "ffmpeg-$ffmpeg.tar.xz"
tar -xf "quickjs-$quickjs.tar.gz"

for abi in arm64-v8a x86_64; do
  case "$abi" in
    arm64-v8a) arch=aarch64; triple=aarch64-linux-android ;;
    x86_64) arch=x86_64; triple=x86_64-linux-android ;;
  esac
  cc="$tools/${triple}29-clang"
  if [[ ! -x "$cc" ]]; then
    echo "Missing NDK compiler: $cc" >&2
    exit 1
  fi

  mkdir -p "ffmpeg-$abi" "$output/$abi"
  (
    cd "ffmpeg-$abi"
    "../ffmpeg-$ffmpeg/configure" \
      --target-os=android --arch="$arch" --enable-cross-compile \
      --cc="$cc" --ar="$tools/llvm-ar" --ranlib="$tools/llvm-ranlib" --strip="$tools/llvm-strip" \
      --enable-pic --disable-x86asm --disable-autodetect --disable-network \
      --disable-everything --disable-doc --disable-debug --disable-avdevice \
      --disable-ffplay --disable-ffprobe --disable-symver --enable-ffmpeg \
      --enable-protocol=file,pipe --enable-demuxer=mov,matroska,ogg,wav,mp3 \
      --enable-decoder=aac,opus,vorbis,alac,mp3,pcm_s16le \
      --enable-parser=aac,opus,vorbis,mpegaudio --enable-encoder=pcm_s16le,opus \
      --enable-muxer=wav,pcm_s16le,ogg --enable-filter=aformat,anull,aresample,atrim \
      --extra-ldflags="-pie -Wl,-z,max-page-size=16384"
    make -j "$jobs" ffmpeg
    "$tools/llvm-strip" -o "$output/$abi/libstiksound_ffmpeg.so" ffmpeg
  )

  cmake -S "quickjs-$quickjs" -B "quickjs-$abi" \
    -DCMAKE_TOOLCHAIN_FILE="$ndk/build/cmake/android.toolchain.cmake" \
    -DANDROID_ABI="$abi" -DANDROID_PLATFORM=android-29 \
    -DCMAKE_BUILD_TYPE=Release -DBUILD_SHARED_LIBS=OFF \
    -DCMAKE_EXE_LINKER_FLAGS="-Wl,-z,max-page-size=16384"
  cmake --build "quickjs-$abi" --target qjs_exe --parallel "$jobs"
  "$tools/llvm-strip" -o "$output/$abi/libstiksound_qjs.so" "quickjs-$abi/qjs"
done
