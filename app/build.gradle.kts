import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// CI passes -PappVersion=1.4; local builds fall back to the VERSION file.
val appVersion: String = (findProperty("appVersion") as String?)
    ?: rootProject.file("VERSION").readText().trim()
val (major, minor) = appVersion.split(".").map { it.toInt() }

// Release signing: release.keystore + password from env (CI) or keystore.properties (local).
// Without the keystore the release APK is debug-signed, which cannot update a CI-built install.
val keystoreFile = rootProject.file("release.keystore")
val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val keystorePassword: String? = System.getenv("KEYSTORE_PASSWORD") ?: keystoreProps.getProperty("password")

android {
    namespace = "ua.deyesolar"
    compileSdk = 34

    defaultConfig {
        applicationId = "ua.deyesolar"
        minSdk = 26
        targetSdk = 34
        versionCode = major * 1000 + minor
        versionName = appVersion
    }

    signingConfigs {
        create("release") {
            if (keystoreFile.exists() && keystorePassword != null) {
                storeFile = keystoreFile
                storePassword = keystorePassword
                keyAlias = "deye"
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
            signingConfig = if (keystoreFile.exists() && keystorePassword != null) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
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
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.09.02"))
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.5")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.5")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    testImplementation("junit:junit:4.13.2")
}
