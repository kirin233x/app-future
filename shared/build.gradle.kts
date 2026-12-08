plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("com.android.library")
    id("com.google.devtools.ksp")
    // iOS：通过 CocoaPods 把 shared 作为本地 pod 提供给 iosApp，Xcode 编译时会自动调用 Gradle 构建 framework
    kotlin("native.cocoapods")
}

val kuiklyVersion = providers.gradleProperty("kuikly.version").get()
// iOS 目标只在 macOS 上声明（Linux/Windows 编不了 iOS）；-Pkuikly.ios=true 可强制声明，用于在非 Mac 上生成/检查 podspec
val isMacHost = System.getProperty("os.name").lowercase().contains("mac") ||
    providers.gradleProperty("kuikly.ios").orNull == "true"

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    }
    if (isMacHost) {
        iosX64()
        iosArm64()
        iosSimulatorArm64()
    }

    cocoapods {
        summary = "CarAI GenUI demo shared module (Kuikly)"
        homepage = "https://github.com/kirin233x/app-future"
        version = "1.0"
        ios.deploymentTarget = "15.0"
        framework {
            // Kuikly iOS 渲染器按这个名字找业务 framework（见 KuiklyRenderViewController.m 的 fetchContextCode）
            baseName = "shared"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":genui-core"))
            implementation("com.tencent.kuikly-open:core:$kuiklyVersion")
            implementation("com.tencent.kuikly-open:core-annotations:$kuiklyVersion")
            implementation("com.tencent.kuikly-open:compose:$kuiklyVersion")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")
        }
    }
}

// KSP：扫描 @Page 注解，为各平台生成 Kuikly 入口类（Android 上是 KuiklyCoreEntry）
dependencies {
    add("kspAndroid", "com.tencent.kuikly-open:core-ksp:$kuiklyVersion")
    if (isMacHost) {
        add("kspIosX64", "com.tencent.kuikly-open:core-ksp:$kuiklyVersion")
        add("kspIosArm64", "com.tencent.kuikly-open:core-ksp:$kuiklyVersion")
        add("kspIosSimulatorArm64", "com.tencent.kuikly-open:core-ksp:$kuiklyVersion")
    }
}

android {
    namespace = "com.carai.demo.shared"
    compileSdk = 34
    defaultConfig {
        minSdk = 24
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
