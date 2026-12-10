plugins {
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.cocoapods) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.ksp) apply false
}

// iOS target 只在 macOS 上声明（其他系统编不了 Kotlin/Native for Apple）。
// -Pkuikly.ios=true 可在非 Mac 上强制声明，用于生成 podspec / 检查依赖解析。
// 各模块通过 `val isMacHost: Boolean by rootProject.extra` 读取。
val isMacHost by extra(
    System.getProperty("os.name").lowercase().contains("mac") ||
        providers.gradleProperty("kuikly.ios").orNull == "true"
)
