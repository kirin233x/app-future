// shared-ui-kuikly：Kuikly 跨端页面与组件（Compose DSL）。
// Kuikly 多模块中的「子模块」：自己的 @Page 由 KSP 生成 KuiklyCoreEntry_ui，由主模块 shared-umbrella 统一注册。
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
}

val isMacHost: Boolean by rootProject.extra

kotlin {
    androidTarget { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
    if (isMacHost) {
        iosX64(); iosArm64(); iosSimulatorArm64()
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":shared-domain"))
            api(project(":shared-uikit"))
            implementation(libs.kuikly.core)
            implementation(libs.kuikly.annotations)
            implementation(libs.kuikly.compose)
        }
    }
}

// Kuikly 多模块：子模块 moduleId 必须唯一且是合法标识符（会拼进生成的类名），isMainModule=false
ksp {
    arg("moduleId", "ui")
    arg("isMainModule", "false")
    arg("enableMultiModule", "true")
}

dependencies {
    add("kspAndroid", libs.kuikly.ksp)
    if (isMacHost) {
        add("kspIosX64", libs.kuikly.ksp)
        add("kspIosArm64", libs.kuikly.ksp)
        add("kspIosSimulatorArm64", libs.kuikly.ksp)
    }
}

android {
    namespace = "com.carai.app.ui"
    compileSdk = 34
    defaultConfig { minSdk = 24 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
