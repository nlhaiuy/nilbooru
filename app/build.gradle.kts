plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val buildNumber = System.getenv("BUILD_NUMBER")?.toIntOrNull() ?: 1
val keystorePath = System.getenv("KEYSTORE_PATH")
val keystorePassword = System.getenv("KEYSTORE_PASSWORD")
val keyAliasName = System.getenv("KEY_ALIAS")
val keyPasswordValue = System.getenv("KEY_PASSWORD") ?: keystorePassword

android {
    namespace = "com.nlhaiuy.nilbooru"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.nlhaiuy.nilbooru"
        minSdk = 26
        targetSdk = 37
        versionCode = buildNumber
        versionName = "0.1.$buildNumber"
    }

    signingConfigs {
        if (keystorePath != null && keystorePassword != null && keyAliasName != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                keyAlias = keyAliasName
                keyPassword = keyPasswordValue
            }
        }
    }

    buildTypes {
        release {
            // 原型不混淆：排除 R8 变量，帧率/体积对比更接近库本身
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        aidl = true
    }
    lint {
        abortOnError = false
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.telephoto.coil3)
    implementation(libs.zoomimage.coil3)
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
}
