import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import java.io.File
import java.security.MessageDigest
import java.util.HexFormat

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.firebase)
    alias(libs.plugins.crashlytics)
}

kotlin {
    androidTarget {
        @OptIn(ExperimentalKotlinGradlePluginApi::class)
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
        }
    }
    
    listOf(
        iosArm64(),
        iosSimulatorArm64()
    ).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
        }
    }
    //composeApp/build.gradle.kts
    sourceSets {
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
        }
        androidInstrumentedTest.dependencies {
            implementation(libs.androidx.test.junit)
            implementation(libs.androidx.test.runner)
            implementation(libs.kotlin.test)
        }
        androidMain.dependencies {
            implementation(libs.coil.compose)
            implementation(libs.persian.date.picker)
            implementation(compose.preview)
            implementation(libs.androidx.activity.compose)
            implementation(libs.koin.android)
            implementation(libs.koin.androidx.compose)
            implementation(libs.androidx.core.ktx)
            implementation(libs.androidx.material)
            implementation(compose.material3)
            implementation(libs.accompanist.systemuicontroller)
            implementation(project.dependencies.platform(libs.firebase.bom))
            implementation(libs.firebase.analytics)
            implementation(libs.firebase.messaging)
            implementation(libs.firebase.crashlytics)

        }
        iosMain.dependencies {
            implementation(libs.persian.date.picker)
        }
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.materialIconsExtended)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(compose.components.uiToolingPreview)
            implementation(libs.androidx.lifecycle.viewmodel)
            implementation(libs.androidx.lifecycle.runtime.compose)
            implementation(libs.kotlin.serialization.json)
            implementation(libs.jetbrains.compose.navigation)
            implementation(libs.koin.compose)
            implementation(libs.koin.compose.viewmodel)
            api(libs.koin.core)
            implementation(libs.androidx.room.runtime)
            implementation(libs.sqlite.bundled)
            implementation(libs.androidx.annotation)
            implementation(libs.kotlinx.datetime)
            implementation(libs.data.store)
            implementation(libs.material3.compose)
            implementation(libs.ui.tooling.preview)
            implementation(libs.persian.date.time)
        }
    }
}

// Keep local credentials in Gradle user-home gradle.properties, outside this repository.
fun releaseSigningValue(name: String): String? =
    providers.gradleProperty(name).orNull

android {
    sourceSets["main"].jniLibs.srcDir("src/androidMain/jniLibs")
    applicationVariants.all {
        outputs.all {
            val outputImpl = this as com.android.build.gradle.internal.api.BaseVariantOutputImpl
            outputImpl.outputFileName = "Lilo-${name}.apk"
        }
    }
    namespace = "com.sepideh.lilo"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "com.sepideh.lilo.kmp.app"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 2
        versionName = "1.0.1"
    }
    packaging {
        // ndk-build already stripped these binaries. Preserve the verified bytes on every host.
        jniLibs.keepDebugSymbols += "**/liblilo_sodium.so"
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildFeatures {
        buildConfig = true
    }
    signingConfigs {
        create("release") {
            storeFile = releaseSigningValue("LILO_RELEASE_STORE_FILE")?.takeIf { it.isNotBlank() }?.let { path ->
                val keystore = File(path)
                require(keystore.isAbsolute && !keystore.canonicalFile.toPath().startsWith(rootDir.canonicalFile.toPath())) {
                    "LILO_RELEASE_STORE_FILE must be an absolute path outside the repository."
                }
                keystore
            }
            storePassword = releaseSigningValue("LILO_RELEASE_STORE_PASSWORD")
            keyAlias = releaseSigningValue("LILO_RELEASE_KEY_ALIAS")
            keyPassword = releaseSigningValue("LILO_RELEASE_KEY_PASSWORD")
        }
    }
    buildTypes {
        getByName("release") {
            isDebuggable = false
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    buildTypes {
        getByName("debug") {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

// Verify the reviewed inputs and all ABI outputs together, without running any native tools.
val verifySodiumBinaries = tasks.register("verifySodiumBinaries") {
    group = "verification"
    val root = rootProject.projectDir
    val main = file("src/androidMain")
    val minSdk = android.defaultConfig.minSdk
    val manifest = root.resolve("third-party/libsodium/checksums.sha256")
    val archives = rootProject.fileTree("third-party/libsodium") { include("libsodium-*.tar.gz") }
    val bridge = fileTree("src/androidMain/cpp") { exclude("**/.DS_Store") }
    val libraries = listOf("arm64-v8a", "armeabi-v7a", "x86", "x86_64").map {
        main.resolve("jniLibs/$it/liblilo_sodium.so")
    }
    val packaged = fileTree("src/androidMain/jniLibs") { include("**/liblilo_sodium.so") }

    doLast {
        val rebuild = "Rebuild with sh scripts/build-android-sodium.sh. See third-party/libsodium/README.txt."
        check(packaged.files == libraries.toSet()) { "Unexpected or missing libsodium ABI. $rebuild" }
        val archive = archives.files.singleOrNull() ?: error("Expected one libsodium source archive. $rebuild")
        val checked = listOf(
            root.resolve("scripts/build-android-sodium.sh"), archive, File("$archive.sig"),
            main.resolve("resources/META-INF/libsodium-LICENSE.txt"),
            main.resolve("kotlin/com/sepideh/lilo/backup/data/crypto/AndroidSodium.kt"),
        ) + bridge.files.sortedBy { it.invariantSeparatorsPath } + libraries

        val lines = manifest.readLines()
        check(lines.firstOrNull() == "# minSdk=$minSdk" && lines.size == checked.size + 1) {
            "The libsodium build configuration or file list changed. $rebuild"
        }
        val sha256 = MessageDigest.getInstance("SHA-256")
        checked.forEachIndexed { index, file ->
            val path = file.relativeTo(root).invariantSeparatorsPath
            val hash = HexFormat.of().formatHex(sha256.digest(file.readBytes()))
            check(lines[index + 1] == "$hash  $path") { "Unverified libsodium file $path. $rebuild" }
        }
    }
}

tasks.named("preBuild") { dependsOn(verifySodiumBinaries) }

// AGP omits validateSigningRelease when credentials are incomplete, so explicitly
// gate packaging. Compilation/R8 checks can still run without a private key.
val validateReleaseSigningCredentials = tasks.register("validateReleaseSigningCredentials") {
    group = "verification"
    description = "Checks external release signing inputs without displaying credentials."
    doLast {
        val required = listOf("LILO_RELEASE_STORE_FILE", "LILO_RELEASE_STORE_PASSWORD",
            "LILO_RELEASE_KEY_ALIAS", "LILO_RELEASE_KEY_PASSWORD")
        val missing = required.filter { releaseSigningValue(it).isNullOrBlank() }
        check(missing.isEmpty()) {
            "Set ${missing.joinToString()} in Gradle user-home gradle.properties. See docs/android-release-signing.md."
        }
        val keystore = File(requireNotNull(releaseSigningValue("LILO_RELEASE_STORE_FILE")))
        check(keystore.isFile && keystore.canRead()) {
            "Release keystore file is missing or unreadable. See docs/android-release-signing.md."
        }
    }
}
tasks.matching { it.name in setOf("packageRelease", "packageReleaseBundle", "assembleRelease", "bundleRelease") }
    .configureEach { dependsOn(validateReleaseSigningCredentials) }

dependencies {
    debugImplementation(compose.uiTooling)
    // Android

    add("kspAndroid", libs.androidx.room.compiler)


    // iOS

    add("kspIosSimulatorArm64", libs.androidx.room.compiler)

    add("kspIosArm64", libs.androidx.room.compiler)
}

room {
    schemaDirectory("$projectDir/schemas")
}



// IDE resource indexing can replace these files with stubs that omit resource collectors.
// Recreate the complete accessors before compilation instead of reusing those stubs.
tasks.matching { it.name == "generateResourceAccessorsForCommonMain" }.configureEach {
    outputs.upToDateWhen { false }
}
