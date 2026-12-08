// 鸿蒙构建的根 build 文件（配合 settings.ohos.gradle.kts 使用）
plugins {
    kotlin("multiplatform") version "2.0.21-KBA-010" apply false
    kotlin("plugin.compose") version "2.0.21-KBA-010" apply false
    kotlin("plugin.serialization") version "2.0.21-KBA-010" apply false
    id("com.google.devtools.ksp") version "2.0.21-1.0.27" apply false
}
