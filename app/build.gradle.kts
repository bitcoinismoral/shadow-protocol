import java.io.File
plugins { id("com.android.application") }

// Signed with the same key as Block Height (~/BlockHeightBuild/release-key.*)
val keyDir = File(System.getProperty("user.home"), "BlockHeightBuild")
val passFile = File(keyDir, "release-key.password")
val keyPass = if (passFile.exists()) passFile.readText().trim() else null

android {
    namespace = "app.shadowprotocol"
    compileSdk = 34
    defaultConfig {
        applicationId = "app.shadowprotocol"
        minSdk = 30
        // 28 on purpose: Android only lets apps targeting <=28 switch Wi-Fi and Bluetooth off themselves.
        @Suppress("ExpiredTargetSdkVersion")
        targetSdk = 28
        versionCode = 4
        versionName = "1.3"
    }
    // Signing key is not in the repo. Without it the release build comes out unsigned.
    if (keyPass != null) signingConfigs {
        create("release") {
            storeFile = File(keyDir, "release-key.jks")
            storePassword = keyPass
            keyAlias = "blockheight"
            keyPassword = keyPass
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
            if (keyPass != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    lint { checkReleaseBuilds = false; abortOnError = false }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
