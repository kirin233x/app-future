// 鸿蒙（HarmonyOS / OpenHarmony）专用 Gradle 配置。
// 官方 Kotlin 不支持 ohos target，需要腾讯定制工具链 2.0.21-KBA-xxx，和 Android/iOS 用的 2.1.21 不能共存于同一次构建，
// 因此单独一套 settings + build 文件。用法：
//   ./gradlew -c settings.ohos.gradle.kts :shared:linkDebugSharedOhosArm64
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
        google()
        mavenCentral()
    }
}

rootProject.name = "app-future-ohos"

val ohosBuildFile = "build.ohos.gradle.kts"
rootProject.buildFileName = ohosBuildFile

include(":genui-core")
project(":genui-core").buildFileName = ohosBuildFile
include(":shared")
project(":shared").buildFileName = ohosBuildFile
