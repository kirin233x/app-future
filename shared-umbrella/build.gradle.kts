// shared-umbrella：伞形导出模块 = Kuikly「主模块」。
// - Android：androidApp 依赖本模块（KSP 在这里生成 com.tencent.kuikly.core.android.KuiklyCoreEntry）
// - iOS：cocoapods 插件生成 shared.podspec，iosApp/Podfile 以 :path => '../shared-umbrella' 引入，产物 shared.framework
// - 鸿蒙：见 build.ohos.gradle.kts，产物 libshared.so + libshared_api.h
// 新增 Kuikly 页面子模块时：commonMain 加依赖 + ksp 的 subModules 追加（& 分隔），见 CLAUDE.md。
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.android.library)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.cocoapods)
}

val isMacHost: Boolean by rootProject.extra

kotlin {
    androidTarget { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
    if (isMacHost) {
        iosX64(); iosArm64(); iosSimulatorArm64()
    }

    cocoapods {
        // pod 名 = 生成的 podspec 文件名（shared.podspec），iosApp/Podfile 里用 pod 'shared'
        name = "shared"
        summary = "App shared module (Kuikly umbrella)"
        homepage = "https://github.com/kirin233x/app-future"
        version = "1.0"
        ios.deploymentTarget = "15.0"
        framework {
            // Kuikly iOS 渲染器按这个名字找业务 framework（iosApp KuiklyRenderViewController 的 fetchContextCode）
            baseName = "shared"
            isStatic = true
        }
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":shared-core"))
            api(project(":shared-domain"))
            api(project(":shared-uikit"))
            api(project(":shared-ui-kuikly"))
            implementation(libs.kuikly.core)
            implementation(libs.kuikly.annotations)
            implementation(libs.kuikly.compose)
        }
    }
}

ksp {
    arg("moduleId", "app")
    arg("isMainModule", "true")
    arg("subModules", "ui")          // 所有含 @Page 的子模块的 moduleId，& 分隔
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
    namespace = "com.carai.app.umbrella"
    compileSdk = 34
    defaultConfig { minSdk = 24 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
