plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "de.mcpacks.manager"
    compileSdk = 34
    defaultConfig {
        applicationId = "de.mcpacks.manager"
        minSdk = 26
        targetSdk = 34
        versionCode = 6
        versionName = "1.0"
    }
    // Kein verschluesselter Abhaengigkeits-Blob in der APK (F-Droid-Vorgabe)
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    // Signatur nur, wenn der Schluessel per Umgebungsvariable uebergeben wird (GitHub Actions).
    // Ohne Variable entsteht eine unsignierte APK, die F-Droid selbst signiert.
    val ksFile = System.getenv("KEYSTORE_FILE")
    if (ksFile != null) {
        signingConfigs {
            create("fixed") {
                storeFile = file(ksFile)
                storePassword = System.getenv("KEYSTORE_PASS")
                keyAlias = "packrat"
                keyPassword = System.getenv("KEYSTORE_PASS")
            }
        }
    }
    buildTypes {
        release {
            if (ksFile != null) signingConfig = signingConfigs.getByName("fixed")
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.documentfile:documentfile:1.0.1")
}
