import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// A stable signing key keeps the ADB-granted WRITE_SECURE_SETTINGS permission across updates.
// It is supplied from outside the repository (CI secrets or a local, git-ignored file);
// without it the build falls back to the machine's debug key.
val signingStoreFile = rootProject.file(System.getenv("SIGNING_STORE_FILE") ?: "signing/release.keystore")
val signingStorePassword: String? = System.getenv("SIGNING_STORE_PASSWORD")
val hasReleaseKey = signingStoreFile.isFile && !signingStorePassword.isNullOrEmpty()

android {
    namespace = "io.github.iwaneez.privatedns"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.iwaneez.privatedns"
        minSdk = 31
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"

        ndk {
            // Conscrypt ships native code; keep phones plus x86_64 for emulators.
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    signingConfigs {
        if (hasReleaseKey) {
            create("release") {
                storeFile = signingStoreFile
                storePassword = signingStorePassword
                keyAlias = System.getenv("SIGNING_KEY_ALIAS") ?: "release"
                keyPassword = System.getenv("SIGNING_KEY_PASSWORD") ?: signingStorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (hasReleaseKey) "release" else "debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    // ADB client used once, on-device, to grant WRITE_SECURE_SETTINGS over Wireless debugging.
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    // TLS 1.3 with keying-material export (needed for ADB pairing) without touching hidden platform APIs.
    implementation("org.conscrypt:conscrypt-android:2.10.0")
    // ASN.1 helpers for the self-signed certificate that identifies this app to adbd.
    implementation("org.bouncycastle:bcprov-jdk15to18:1.87")
}
