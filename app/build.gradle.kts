plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "io.github.ezta23x.impadultra"
    compileSdk = 36
    ndkVersion = "27.2.12479018"

    defaultConfig {
        applicationId = "io.github.ezta23x.impadultra"
        minSdk = 27
        targetSdk = 36
        versionCode = 21
        versionName = "1.4.1"

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }

        externalNativeBuild {
            cmake {
                arguments += listOf("-DANDROID_STL=none")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
    }

    val releaseStorePath = System.getenv("ANDROID_KEYSTORE_FILE")
        ?: (findProperty("releaseStoreFile") as String?)
    val releaseStorePassword = System.getenv("ANDROID_KEYSTORE_PASSWORD")
        ?: (findProperty("releaseStorePassword") as String?)
    val releaseKeyAlias = System.getenv("ANDROID_KEY_ALIAS")
        ?: (findProperty("releaseKeyAlias") as String?)
    val releaseKeyPassword = System.getenv("ANDROID_KEY_PASSWORD")
        ?: (findProperty("releaseKeyPassword") as String?)

    signingConfigs {
        if (!releaseStorePath.isNullOrBlank() &&
            !releaseStorePassword.isNullOrBlank() &&
            !releaseKeyAlias.isNullOrBlank() &&
            !releaseKeyPassword.isNullOrBlank()
        ) {
            create("release") {
                storeFile = file(releaseStorePath)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }
    buildFeatures {
        buildConfig = true
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(libs.dexkit)
    implementation(libs.kavaref.core)
    implementation(libs.kavaref.extension)
    compileOnly(libs.libxposed.api)
    implementation(libs.dexmaker)
    implementation(libs.androidx.annotation)

    testImplementation(libs.junit)
    testImplementation(libs.libxposed.api)
}
