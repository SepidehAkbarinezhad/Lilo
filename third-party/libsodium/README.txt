libsodium 1.0.23

The archive and detached OpenPGP signature are unmodified upstream files from
https://download.libsodium.org/libsodium/releases/

The release signature was checked against the public key published at
https://doc.libsodium.org/installation#integrity-checking
Primary key    54A2 B889 2CC3 D6A5 97B9  2B6C 2106 27AA BA70 9FE1
Signing subkey 0C79 83A8 FD9A 104C 6231  72CB 62F2 5B59 2B6F 76DA

Android packaging

Lilo builds liblilo_sodium.so by statically linking minimal libsodium with
the JNI bridge in composeApp/src/androidMain/cpp. Normal Android builds
package the four libraries in composeApp/src/androidMain/jniLibs directly.
They need no libsodium downloads, shell commands or native compiler.

The Gradle preBuild dependency verifySodiumBinaries checks the Android API
level, build recipe, upstream archive and signature, ISC license, JNI
declarations, native sources and all four binaries against checksums.sha256.
To run only this check from the repository root, use

    ./gradlew --offline :composeApp:verifySodiumBinaries

The manifest detects stale or modified files. To establish provenance,
review the inputs and independently rebuild the binaries. Never refresh
hashes manually to make a mismatch pass.

Rebuilding

Use macOS or Linux with sh, make, tar, shasum and Android NDK 29.0.14206865.
From the repository root, set the absolute NDK path and run

    export ANDROID_NDK_HOME="$ANDROID_HOME/ndk/29.0.14206865"
    sh scripts/build-android-sodium.sh

The script checks the NDK revision, archive digest and license, builds in
a fresh temporary directory, and replaces the four libraries and manifest.
It targets API 24 for arm64-v8a, armeabi-v7a, x86 and x86_64. The API in
the script must match Lilo's Android minSdk. All compiler and linker settings
are in the script and Android.mk. No network access is required.

To reproduce an existing build, save a copy of checksums.sha256 outside
the checkout first. After rebuilding, compare the two manifests and run
shasum -a 256 -c on the saved copy from the repository root. Investigate
any difference before accepting new binaries.

Upgrading

Download the new release archive and matching .sig from the upstream URL
above. Verify the signing key independently, then run in this directory

    gpg --verify libsodium-VERSION.tar.gz.sig libsodium-VERSION.tar.gz

Check the signing fingerprint. Replace the old archive and signature, update
the release name and SHA-256 in the script, and copy the upstream LICENSE to
composeApp/src/androidMain/resources/META-INF/libsodium-LICENSE.txt.
Update this record, rebuild and review the inputs, outputs and manifest
together. Verify the ELF LOAD segments and APK alignment for 16 KB pages,
check the packaged ABIs and repeat the interoperability checks before release.
