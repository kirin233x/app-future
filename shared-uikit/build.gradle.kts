// shared-uikit：Kuikly 底座 UI 层（不含业务）。
// - bridge/      各项平台能力的 Kuikly Module 桥接（KRHttpModule / KRKVModule / ...）+ KuiklyPlatformServices
// - page/        BasePage（初始化底座、注册 Module、主题、Toast/Dialog 宿主）、Kit 全局入口
// - router/      Router 门面（基于 core 的 AppRouter + KuiklyNavigator）
// - theme/       深浅色调色板、字号、圆角
// - components/  通用组件：TopBar / Button / TabBar / 日期选择 / 城市选择 / Toast / Dialog ...
// 只依赖 shared-core，不依赖 shared-domain；没有 @Page，不需要 KSP。
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.android.library)
}

val isMacHost: Boolean by rootProject.extra

kotlin {
    androidTarget { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
    if (isMacHost) {
        iosX64(); iosArm64(); iosSimulatorArm64()
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":shared-core"))
            api(libs.kuikly.core)
            api(libs.kuikly.compose)
        }
    }
}

android {
    namespace = "com.carai.app.uikit"
    compileSdk = 34
    defaultConfig { minSdk = 24 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
