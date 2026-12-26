// shared-core：底层基建。纯 Kotlin，不依赖 Kuikly / 平台 SDK；平台能力通过 SPI（HttpEngine、KeyValueStoreFactory、LogSink…）注入。
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.android.library)
}

val isMacHost: Boolean by rootProject.extra

apply(from = "i18n.gradle.kts") // 文案：i18n/语言.json → generateStrings

kotlin {
    // jvm target 仅用于在任意机器上快速跑 commonTest：./gradlew :shared-core:jvmTest
    jvm { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
    androidTarget { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
    if (isMacHost) {
        iosX64(); iosArm64(); iosSimulatorArm64()
    }

    sourceSets {
        commonMain { kotlin.srcDir(tasks.named("generateStrings")) }
        commonMain.dependencies {
            api(libs.kotlinx.serialization.json)
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.datetime)
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
            implementation(libs.kotlinx.coroutines.test)
        }
    }
}

android {
    namespace = "com.carai.app.core"
    compileSdk = 34
    defaultConfig { minSdk = 24 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
