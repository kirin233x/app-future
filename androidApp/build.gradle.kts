import java.util.Properties

plugins {
    id("com.android.application")
    kotlin("android")
}

val kuiklyVersion = providers.gradleProperty("kuikly.version").get()

// 大模型配置从 local.properties 读取（该文件不提交到 git）
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun llmProp(key: String): String = (localProps.getProperty(key) ?: "").replace("\\", "\\\\").replace("\"", "\\\"")

android {
    namespace = "com.carai.demo.android"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.carai.genui.demo"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"

        buildConfigField("String", "LLM_BASE_URL", "\"${llmProp("llm.baseUrl")}\"")
        buildConfigField("String", "LLM_API_KEY", "\"${llmProp("llm.apiKey")}\"")
        buildConfigField("String", "LLM_MODEL", "\"${llmProp("llm.model")}\"")
    }

    buildFeatures {
        buildConfig = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation(project(":shared"))
    implementation("com.tencent.kuikly-open:core-render-android:$kuiklyVersion")
    implementation("com.tencent.kuikly-open:core:$kuiklyVersion")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("androidx.core:core-ktx:1.12.0")
}
