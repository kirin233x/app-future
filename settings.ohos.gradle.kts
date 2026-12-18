// 鸿蒙构建入口：./gradlew -c settings.ohos.gradle.kts :shared-umbrella:linkDebugSharedOhosArm64
// 鸿蒙需要腾讯定制 Kotlin 工具链 2.0.21-KBA-xxx（官方 Kotlin 无 ohos target），不能与 Android/iOS 的 2.1.21 混在一次构建里，
// 因此每个共享模块都有一份 build.ohos.gradle.kts，依赖版本来自 gradle/libs.ohos.versions.toml（别名与主构建一致）。
pluginManagement {
    repositories {
        maven("https://mirrors.tencent.com/nexus/repository/maven-public/")
        google()
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        maven("https://mirrors.tencent.com/nexus/repository/maven-public/")
        maven("https://mirrors.tencent.com/nexus/repository/maven-tencent/") {
            content { includeGroupByRegex("com\\.tencent\\.kuikly.*") }
        }
        google()
        mavenCentral()
    }
    // gradle/libs.versions.toml 会被自动导入为 libs；鸿蒙构建把它改名，让 libs 指向鸿蒙版本目录
    defaultLibrariesExtensionName.set("androidIosLibs")
    versionCatalogs {
        create("libs") { from(files("gradle/libs.ohos.versions.toml")) }
    }
}

rootProject.name = "app-future-ohos"

val ohosBuildFile = "build.ohos.gradle.kts"
rootProject.buildFileName = ohosBuildFile

listOf(":shared-core", ":shared-domain", ":shared-uikit", ":shared-ui-kuikly", ":shared-umbrella").forEach {
    include(it)
    project(it).buildFileName = ohosBuildFile
}
