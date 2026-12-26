// shared-core 的鸿蒙构建（settings.ohos.gradle.kts）。源码与主构建共用 commonMain。
plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

apply(from = "i18n.gradle.kts") // 文案：i18n/语言.json → generateStrings

kotlin {
    ohosArm64()
    sourceSets {
        commonMain { kotlin.srcDir(tasks.named("generateStrings")) }
        commonMain.dependencies {
            api(libs.kotlinx.serialization.json)
            api(libs.kotlinx.coroutines.core)
            api(libs.kotlinx.datetime)
        }
    }
}
