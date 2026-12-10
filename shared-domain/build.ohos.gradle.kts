plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    ohosArm64()
    sourceSets {
        commonMain.dependencies {
            api(project(":shared-core"))
        }
    }
}
