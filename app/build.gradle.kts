plugins {
    id("com.android.application")
}

android {
    namespace = "dev.gestureblast"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.gestureblast"
        minSdk = 30
        targetSdk = 36
        versionCode = 10
        versionName = "1.9"
    }

    buildTypes {
        release {
            // Personal sideloaded app: signed with the local debug key.
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    testBuildType = "release"

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
}
