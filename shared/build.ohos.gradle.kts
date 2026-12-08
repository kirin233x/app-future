// shared 的鸿蒙构建（settings.ohos.gradle.kts），产物为 libshared.so + libshared_api.h：
//   ./gradlew -c settings.ohos.gradle.kts :shared:linkDebugSharedOhosArm64
//   -> shared/build/bin/ohosArm64/debugShared/
plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("com.google.devtools.ksp")
}

val kuiklyOhosVersion = "2.4.2-2.0.21-ohos"

kotlin {
    ohosArm64 {
        binaries.sharedLib {
            baseName = "shared"
        }
    }

    sourceSets {
        commonMain.dependencies {
            implementation(project(":genui-core"))
            implementation("com.tencent.kuikly-open:core:$kuiklyOhosVersion")
            implementation("com.tencent.kuikly-open:core-annotations:$kuiklyOhosVersion")
            implementation("com.tencent.kuikly-open:compose:$kuiklyOhosVersion")
            implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.1-KBA-003")
        }
    }
}

dependencies {
    // KSP 为 ohos 生成 Kuikly 入口（含 C 导出的 initKuikly()）
    add("kspOhosArm64", "com.tencent.kuikly-open:core-ksp:$kuiklyOhosVersion")
}
