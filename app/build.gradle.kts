import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// A stable signing key keeps the ADB-granted WRITE_SECURE_SETTINGS permission across updates.
// It is supplied from outside the repository (CI secrets or a local, git-ignored file);
// without it the build falls back to the machine's debug key.
// CI passes a secret that is not set as an empty string, so empty counts as absent.
fun env(name: String): String? = System.getenv(name)?.takeIf { it.isNotBlank() }

val signingStoreFile = rootProject.file(env("SIGNING_STORE_FILE") ?: "signing/release.keystore")
val signingStorePassword: String? = env("SIGNING_STORE_PASSWORD")
val hasReleaseKey = signingStoreFile.isFile && signingStorePassword != null

android {
    namespace = "io.github.iwaneez.privatedns"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "io.github.iwaneez.privatedns"
        minSdk = 31
        // Deliberately one behind the compile SDK: the on-device setup talks to the phone's own
        // ADB service, and Android 17's rules for that have not been tried on a real device yet.
        targetSdk = 36
        versionCode = 6
        versionName = "1.3.0"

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
                keyAlias = env("SIGNING_KEY_ALIAS") ?: "release"
                keyPassword = env("SIGNING_KEY_PASSWORD") ?: signingStorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (hasReleaseKey) "release" else "debug")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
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
    implementation(platform("androidx.compose:compose-bom:2026.12.00"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.core:core-ktx:1.20.0")
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.11.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.11.1")

    // ADB client used once, on-device, to grant WRITE_SECURE_SETTINGS over Wireless debugging.
    implementation("com.github.MuntashirAkon:libadb-android:3.1.1")
    // TLS 1.3 with keying-material export (needed for ADB pairing) without touching hidden platform APIs.
    implementation("org.conscrypt:conscrypt-android:2.10.0")
    // ASN.1 helpers for the self-signed certificate that identifies this app to adbd.
    implementation("org.bouncycastle:bcprov-jdk15to18:1.87")

    testImplementation("junit:junit:4.13.2")
}
