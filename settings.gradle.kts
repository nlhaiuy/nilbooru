pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}
rootProject.name = "nilbooru"
include(":app")
include(":baselineprofile")
// Glasmio 主分支源码（子模块）：一体组件 NavigationBarWithTrailingItem/SearchToken 发布版 0.1.7 还没有
includeBuild("glasmio")
