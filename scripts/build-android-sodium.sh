#!/bin/sh
# Explicit maintenance command. Normal Android builds only verify and package its outputs.
set -eu
cd "$(dirname "$0")/.."
export LC_ALL=C
unset CFLAGS CPPFLAGS CXXFLAGS LDFLAGS MAKEFLAGS
ndk=${ANDROID_NDK_HOME:?Set ANDROID_NDK_HOME to the pinned Android NDK directory}
ndk_version=29.0.14206865
api=24
abis="arm64-v8a armeabi-v7a x86 x86_64"
android=composeApp/src/androidMain
release=libsodium-1.0.23
archive=third-party/libsodium/$release.tar.gz
digest=7a43b97568d3a6b6dbfe1ccef8f13a7a0a04d8ec06499c0353014d5bfe47adf4

if ! grep -Fxq "Pkg.Revision = $ndk_version" "$ndk/source.properties"; then
    echo "Expected Android NDK $ndk_version" >&2
    exit 1
fi
echo "$digest  $archive" | shasum -a 256 -c -
case "$(uname -s)" in
    Darwin) host=darwin-x86_64 ;;
    Linux) host=linux-x86_64 ;;
    *) echo "Building libsodium requires a macOS or Linux Android NDK host" >&2; exit 1 ;;
esac
toolchain="$ndk/toolchains/llvm/prebuilt/$host"
export PATH="$toolchain/bin:$PATH"
export AR=llvm-ar RANLIB=llvm-ranlib NM=llvm-nm STRIP=llvm-strip
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

# Record the inputs before building and check them again before publishing any output.
manifest="$work/checksums.sha256"
{
    echo "# minSdk=$api"
    shasum -a 256 scripts/build-android-sodium.sh "$archive" "$archive.sig" \
        "$android/resources/META-INF/libsodium-LICENSE.txt" \
        "$android/kotlin/com/sepideh/lilo/backup/data/crypto/AndroidSodium.kt"
    find "$android/cpp" -type f ! -name .DS_Store | sort | while IFS= read -r path; do
        shasum -a 256 "$path"
    done
} > "$manifest"
tar -xOzf "$archive" "$release/LICENSE" | cmp - "$android/resources/META-INF/libsodium-LICENSE.txt"
root=$PWD
output="$work/static"

build_abi() (
    abi=$1
    target=$2
    export CC="${target}${api}-clang"
    echo "Building libsodium for $abi"
    mkdir -p "$work/$abi" "$output/$abi"
    cd "$work/$abi"
    tar -xzf "$root/$archive" --strip-components=1
    # Keep the NDK's baseline CPU for each ABI. Let sodium dispatch optimized code at runtime.
    ./configure --host="$target" --enable-minimal --disable-shared --with-pic \
        --disable-pie --prefix="$PWD/install" --with-sysroot="$toolchain/sysroot" \
        > configure.log 2>&1 || { tail -60 configure.log >&2; exit 1; }
    make -s -j4 install > build.log 2>&1 || { tail -60 build.log >&2; exit 1; }

    cp -R install/include "$output/$abi/"
    cp install/lib/libsodium.a "$output/$abi/"
)

build_abi arm64-v8a aarch64-linux-android
build_abi armeabi-v7a armv7a-linux-androideabi
build_abi x86 i686-linux-android
build_abi x86_64 x86_64-linux-android

# Strip debug paths at link time so checkout and temporary paths cannot change the ELF build ID.
"$ndk/ndk-build" NDK_PROJECT_PATH=null "APP_BUILD_SCRIPT=$root/$android/cpp/Android.mk" \
    "APP_PLATFORM=android-$api" "APP_ABI=$abis" "SODIUM_DIR=$output" \
    APP_LDFLAGS=-Wl,--strip-debug "NDK_OUT=$work/obj" "NDK_LIBS_OUT=$work/jni"

shasum -a 256 -c "$manifest"
for abi in $abis; do
    dest="$android/jniLibs/$abi"
    mkdir -p "$dest"
    install -m 644 "$work/jni/$abi/liblilo_sodium.so" "$dest/liblilo_sodium.so"
    shasum -a 256 "$dest/liblilo_sodium.so" >> "$manifest"
done
mv "$manifest" third-party/libsodium/checksums.sha256
