// genui-core 的鸿蒙构建（settings.ohos.gradle.kts）。源码与 Android/iOS 共用 commonMain。
plugins {
    kotlin("multiplatform")
    kotlin("plugin.serialization")
}

kotlin {
    ohosArm64()

    sourceSets {
        commonMain.dependencies {
            // ohos 版 kotlinx-serialization 由腾讯镜像提供（KBA 后缀）
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.1-KBA-003")
        }
    }
}
