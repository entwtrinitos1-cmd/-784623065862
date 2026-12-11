import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "ua.rozklad.widget"
    compileSdk = 35

    defaultConfig {
        applicationId = "ua.rozklad.nothing"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    // Один постоянный ключ, чтобы новые версии ставились поверх старых.
    signingConfigs {
        create("shared") {
            storeFile = file("rozklad.keystore")
            storePassword = "rozklad123"
            keyAlias = "rozklad"
            keyPassword = "rozklad123"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("shared")
        }
        release {
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}
