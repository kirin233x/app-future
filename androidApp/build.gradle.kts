import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
}

// 环境配置 / 大模型密钥从 local.properties 读取（该文件不提交到 git）
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun llmProp(key: String): String = (localProps.getProperty(key) ?: "").replace("\\", "\\\\").replace("\"", "\\\"")

android {
    namespace = "com.carai.app.android"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.carai.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"

        // 业务接口：app.apiBaseUrl / app.useMockApi（后端未就绪时默认走共享层的 MockApi）
        buildConfigField("String", "API_BASE_URL", "\"${llmProp("app.apiBaseUrl").ifBlank { "https://api.example.com/v1" }}\"")
        buildConfigField("String", "API_ACCESS_KEY", "\"${llmProp("app.apiAccessKey")}\"")
        buildConfigField("String", "API_SECRET_KEY", "\"${llmProp("app.apiSecretKey")}\"")
        buildConfigField("boolean", "USE_MOCK_API", llmProp("app.useMockApi").ifBlank { "true" })
        // useMockApi 打开时，仍然走真服务器的业务，逗号分隔
        buildConfigField("String", "REAL_APIS", "\"${llmProp("app.realApis")}\"")
        // 渠道：打包时 -Papp.channel=xiaomi
        buildConfigField("String", "CHANNEL", "\"${providers.gradleProperty("app.channel").getOrElse("official")}\"")
        buildConfigField("String", "LLM_BASE_URL", "\"${llmProp("llm.baseUrl")}\"")
        buildConfigField("String", "LLM_API_KEY", "\"${llmProp("llm.apiKey")}\"")
        buildConfigField("String", "LLM_MODEL", "\"${llmProp("llm.model")}\"")
    }

    // 三端共用的车模、场景和 Lottie 动画，在安装包里的路径是 scene3d/...、lottie/...
    sourceSets["main"].assets.srcDir(rootProject.file("assets"))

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
    // 页面截图预览（src/test 的 PagePreviewTest，用法见 docs/guide/page-preview.md）
    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.maxHeapSize = "3g"
            // Robolectric 用的 TLS 实现（与真机相同）在新版 JDK 上当服务器时要反射访问 java.net
            it.jvmArgs("--add-opens=java.base/java.net=ALL-UNNAMED")
            listOf("preview.pages", "preview.out", "preview.theme", "preview.guest", "preview.lang", "preview.skin", "preview.font", "preview.size", "preview.baseline").forEach { k ->
                providers.gradleProperty(k).orNull?.let { v -> it.systemProperty(k, v) }
            }
            it.testLogging.showStandardStreams = true
        }
    }
}

dependencies {
    // 共享层统一从伞形模块引入（KSP 生成的 KuiklyCoreEntry 也在这里）
    implementation(project(":shared-umbrella"))
    implementation(libs.kuikly.render.android)
    implementation(libs.kuikly.core)
    // 原生 KV：MMKV（通过 Kuikly 自定义 Module「KRKVModule」暴露给共享层）
    implementation(libs.mmkv)
    implementation(libs.okhttp)
    implementation(libs.androidx.window.java)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.ktx)
    // core-render-android 运行时用到但 POM 里没有声明的依赖（缺了会在列表/动画处崩溃）
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.dynamicanimation)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.exifinterface)
    // 扫码（ScanActivity）
    implementation(libs.zxing.embedded)
    // 图片加载（adapter/KRImageAdapter）
    implementation(libs.glide)
    // 3D 车模（view/scene3d）
    implementation(libs.filament.android)
    implementation(libs.filament.gltfio)
    // 只用它读环境光文件；它声明的协程版本更高，不跟着升级
    implementation(libs.filament.utils) { isTransitive = false }
    // Lottie 动画（view/KRLottieView）
    implementation(libs.lottie)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
}
