plugins {
    alias(libs.plugins.android.application)
}

// Set in ~/.gradle/gradle.properties, or as ORG_GRADLE_PROJECT_<name> in the environment.
val releaseStoreFile = providers.gradleProperty("releaseStoreFile")

android {
    namespace = "com.x8u.themefix"
    compileSdk = 35
    enableKotlin = false

    defaultConfig {
        applicationId = "com.x8u.themefix"
        minSdk = 21
        targetSdk = 34
        versionCode = 2
        versionName = "1.1"
    }

    signingConfigs {
        if (releaseStoreFile.isPresent) {
            create("release") {
                storeFile = file(releaseStoreFile.get())
                storePassword = providers.gradleProperty("releaseStorePassword").get()
                keyAlias = providers.gradleProperty("releaseKeyAlias").get()
                keyPassword = providers.gradleProperty("releaseKeyPassword").get()
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
        }
    }
}

dependencies {
    // LSPosed supplies the implementation at runtime, so the API must stay out of the APK.
    compileOnly(libs.xposed.api)
}
