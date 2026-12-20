import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

android {
    namespace = "com.haloapps.reco"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.haloapps.reco"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    // Permanent signing key. CI unpacks the RECO_SIGNING secret into a temp folder and
    // points RECO_SIGNING_DIR at it. The key and its password never live in this repo.
    val recoSigningDir = System.getenv("RECO_SIGNING_DIR")?.let { file(it) }
    val recoSigning = recoSigningDir
        ?.takeIf { File(it, "reco-release.p12").isFile && File(it, "signing.properties").isFile }
        ?.let { dir ->
            val props = Properties().apply { File(dir, "signing.properties").inputStream().use { load(it) } }
            signingConfigs.create("reco") {
                storeFile = File(dir, "reco-release.p12")
                storeType = "PKCS12"
                storePassword = props.getProperty("storePassword")
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
            }
        }

    buildTypes {
        debug {
            // Same key for debug, so either APK can update the other.
            if (recoSigning != null) signingConfig = recoSigning
        }
        release {
            isMinifyEnabled = false
            // Signed with the permanent key when present; local builds without it fall back to the debug key.
            signingConfig = recoSigning ?: signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    lint {
        abortOnError = false
    }
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.compose.ui:ui-tooling-preview")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.navigation:navigation-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.test:core:1.6.1")
}
