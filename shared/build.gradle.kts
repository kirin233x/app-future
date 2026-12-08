plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("com.android.library")
    id("com.google.devtools.ksp")
}

val kuiklyVersion = providers.gradleProperty("kuikly.version").get()
val isMacHost = System.getProperty("os.name").lowercase().contains("mac")

kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    }
    if (isMacHost) {
        listOf(iosX64(), iosArm64(), iosSimulatorArm64()).forEach {
            it.binaries.framework {
                baseName = "shared"
                isStatic = true
            }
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
