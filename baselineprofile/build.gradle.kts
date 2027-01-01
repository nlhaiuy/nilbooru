// Baseline Profile 生成器模块（官方接法）：com.android.test 指向 :app，
// androidx.baselineprofile 插件负责 nonMinified 变体与生成结果回拷
// app/src/<variant>/generated/baselineProfiles/。
// 生成需真机（API 33+ 免 root）或 Gradle Managed Device（aosp 镜像）；
// 本仓 app 只打 arm64-v8a，x86_64 模拟器装不上，CI 生成走 macOS arm64
// runner + arm64 GMD（.github/workflows/baseline-profile.yml 手动触发）。
// 未生成前不手写 baseline-prof.txt 冒充；release 仍合并各库自带 profile。
plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "com.nlhaiuy.nilbooru.baselineprofile"
    compileSdk {
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        minSdk = 31
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    targetProjectPath = ":app"

    // AGP 9 DSL：localDevices（旧 devices 容器已移除），sdkVersion 取代 apiLevel
    testOptions.managedDevices.localDevices {
        create("pixel6Api35") {
            device = "Pixel 6"
            sdkVersion = 35
            systemImageSource = "aosp"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

baselineProfile {
    managedDevices += "pixel6Api35"
    useConnectedDevices = false
}

dependencies {
    implementation(libs.benchmark.macro.junit4)
    implementation(libs.uiautomator)
    implementation(libs.androidx.test.junit)
}
