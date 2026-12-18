// 鸿蒙产物：./gradlew -c settings.ohos.gradle.kts :shared-umbrella:linkDebugSharedOhosArm64
//   -> shared-umbrella/build/bin/ohosArm64/debugShared/{libshared.so, libshared_api.h}
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

kotlin {
    ohosArm64 {
        binaries.sharedLib {
            baseName = "shared"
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
    arg("subModules", "ui")
    arg("enableMultiModule", "true")
}

dependencies {
    add("kspOhosArm64", libs.kuikly.ksp)
}
