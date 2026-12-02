import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val uploadStoreFile = providers.environmentVariable("PLAY_UPLOAD_STORE_FILE").orNull
val uploadStorePassword = providers.environmentVariable("PLAY_UPLOAD_STORE_PASSWORD").orNull
val uploadKeyAlias = providers.environmentVariable("PLAY_UPLOAD_KEY_ALIAS").orNull
val uploadKeyPassword = providers.environmentVariable("PLAY_UPLOAD_KEY_PASSWORD").orNull

android {
    namespace = "com.goodtemperapps.tinymarkdownwidget"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.goodtemperapps.tinymarkdownwidget"
        minSdk = 24
        targetSdk = 36
        versionCode = 2
        versionName = "1.1.0"
    }

    signingConfigs {
        create("play") {
            storeFile = file(uploadStoreFile ?: "upload.jks")
            storePassword = uploadStorePassword ?: ""
            keyAlias = uploadKeyAlias ?: "upload"
            keyPassword = uploadKeyPassword ?: ""
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }

        create("play") {
            initWith(getByName("release"))
            signingConfig = signingConfigs.getByName("play")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
}

dependencies {
    implementation("org.commonmark:commonmark:0.33.0")
    implementation("org.commonmark:commonmark-ext-task-list-items:0.33.0")
    implementation("org.commonmark:commonmark-ext-gfm-strikethrough:0.24.0")
    implementation("org.commonmark:commonmark-ext-gfm-tables:0.24.0")
}
