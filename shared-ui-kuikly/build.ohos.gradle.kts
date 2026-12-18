plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

kotlin {
    ohosArm64()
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

ksp {
    arg("moduleId", "ui")
    arg("isMainModule", "false")
    arg("enableMultiModule", "true")
}

dependencies {
    add("kspOhosArm64", libs.kuikly.ksp)
}
