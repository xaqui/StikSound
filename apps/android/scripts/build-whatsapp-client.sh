#!/usr/bin/env bash
set -euo pipefail

app=$(cd "$(dirname "$0")/.." && pwd)
ndk=$(cd "${1:?${0} requires the path to the Android NDK}" && pwd)
case "$(uname -s)" in
  Linux) host=linux-x86_64 ;;
  Darwin) host=darwin-x86_64 ;;
  *) echo "Run this script on Linux, macOS or WSL." >&2; exit 1 ;;
esac

work=$(mktemp -d)
trap 'rm -rf -- "$work"' EXIT
cp "$app/whatsapp/"*.go "$app/whatsapp/go.mod" "$app/whatsapp/go.sum" "$work/"
cd "$work"
go mod vendor
patch --fuzz=0 -d vendor/go.mau.fi/whatsmeow -p1 < "$app/whatsapp/whatsmeow-audio-sticker.patch"
go test -mod=vendor ./...

tools="$ndk/toolchains/llvm/prebuilt/$host/bin"
output="$app/android/app/src/generated/jniLibs"
for target in arm64-v8a:arm64:aarch64-linux-android x86_64:amd64:x86_64-linux-android; do
  IFS=: read -r abi arch triple <<< "$target"
  mkdir -p "$output/$abi"
  CC="$tools/${triple}29-clang" CGO_ENABLED=1 GOOS=android GOARCH="$arch" \
    go build -mod=vendor -trimpath -buildmode=pie \
    -ldflags='-s -w -linkmode=external -extldflags=-Wl,-z,max-page-size=16384' \
    -o "$output/$abi/libstiksound_whatsapp.so" .
done
