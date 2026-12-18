plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
}

kotlin {
    ohosArm64()
    sourceSets {
        commonMain.dependencies {
            api(project(":shared-core"))
            api(libs.kuikly.core)
            api(libs.kuikly.compose)
        }
    }
}
