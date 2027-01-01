plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room3)
    alias(libs.plugins.baselineprofile)
}

room3 {
    schemaDirectory("$projectDir/schemas")
}

val buildNumber = System.getenv("BUILD_NUMBER")?.toIntOrNull() ?: 1
val keystorePath = System.getenv("KEYSTORE_PATH")
val keystorePassword = System.getenv("KEYSTORE_PASSWORD")
val keyAliasName = System.getenv("KEY_ALIAS")
val keyPasswordValue = System.getenv("KEY_PASSWORD") ?: keystorePassword

// CI 构建必须有签名：Secret 缺失时配置期直接失败，不产出未签名包。
// 本地 debug/单测不受影响（CI 环境变量只在 GitHub Actions 为 true）。
if (System.getenv("CI") == "true" &&
    (keystorePath.isNullOrBlank() || keystorePassword.isNullOrBlank() ||
        keyAliasName.isNullOrBlank())
) {
    throw GradleException("签名 Secret 缺失（qianming/mima 未注入 KEYSTORE_*），拒绝构建未签名包")
}

android {
    namespace = "com.nlhaiuy.nilbooru"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "com.nlhaiuy.nilbooru.gallery"
        minSdk = 31 // Glasmio 库要求 API 31+（折射 API 33+）
        targetSdk = 37
        versionCode = buildNumber
        versionName = "0.2.232-gallery-coexist"
        // 只保留 arm64：其余架构的原生库（Glasmio/SQLite/Media3）占了大半体积
        ndk { abiFilters += "arm64-v8a" }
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
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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
        // lint 开启：error 级问题使构建失败（assembleRelease 的
        // lintVital 同样生效）；warning 不阻断。无 baseline 文件
        // （声明：本地无 SDK 无法生成基线，存量 warning 如实保留
        // 在报告里，不靠基线掩盖；新 error 必须修）
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = true
    }
}

dependencies {
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.animation)
    implementation(libs.compose.icons.core)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.core.ktx)
    implementation(libs.coroutines.android)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)
    implementation(libs.coil.gif)
    implementation(libs.okhttp)
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.ui.compose)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.media3.datasource)
    implementation(libs.media3.database)
    implementation(libs.metrics.performance)
    // 侧载/非 Play 安装时由 ProfileInstaller 在首启后编译 Baseline Profile
    implementation(libs.profileinstaller)
    implementation(libs.navigation3.runtime)
    implementation(libs.navigation3.ui)
    implementation(libs.telephoto.coil3)
    implementation(libs.room3.runtime)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.viewmodel.ktx)
    implementation(libs.lifecycle.viewmodel.savedstate)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.work.runtime.ktx)
    implementation(libs.datastore.preferences)
    implementation(libs.paging.compose)
    implementation(libs.paging.runtime)
    implementation(libs.room3.paging)
    implementation(libs.sqlite.framework)
    implementation(libs.sqlite.async)
    ksp(libs.room3.compiler)
    // Glasmio 传递依赖 miuix-navigation3-ui 是 androidx.navigation3
    // 同名类的 fork 副本，与官方 navigation3-ui 重复类冲突；
    // 排除 fork 副本，Glasmio 对同名类的引用由官方 1.2.2 满足
    implementation(libs.glasmio.scaffold) {
        exclude(group = "top.yukonga.miuix.kmp", module = "miuix-navigation3-ui")
        exclude(group = "top.yukonga.miuix.kmp", module = "miuix-navigation3-ui-android")
    }
    implementation(libs.glasmio.preference) {
        exclude(group = "top.yukonga.miuix.kmp", module = "miuix-navigation3-ui")
        exclude(group = "top.yukonga.miuix.kmp", module = "miuix-navigation3-ui-android")
    }
    implementation(libs.glasmio.icons) {
        exclude(group = "top.yukonga.miuix.kmp", module = "miuix-navigation3-ui")
        exclude(group = "top.yukonga.miuix.kmp", module = "miuix-navigation3-ui-android")
    }
    implementation(libs.shizuku.api)
    implementation(libs.shizuku.provider)
    baselineProfile(project(":baselineprofile"))
    testImplementation(libs.junit)
    // 迁移单测真跑 SQL（JVM 内存 SQLite），不进 APK
    testImplementation(libs.sqlite.jdbc)
}
