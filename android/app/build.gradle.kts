plugins {
    id("com.android.application") version "9.5.0"
}

android {
    namespace = "com.utilwatch"
    compileSdk = 36
    buildToolsVersion = "36.1.0"

    defaultConfig {
        applicationId = "com.utilwatch"
        minSdk = 31  // Android 12: one set of Bluetooth permissions
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
