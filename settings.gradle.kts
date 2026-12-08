pluginManagement {
    repositories {
        google()
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "app-future"

// 纯 Kotlin 跨端逻辑：组件注册表、DSL 解析、数据绑定、动作分发、mock 工具、模型调用
include(":genui-core")
// Kuikly 共享模块：渲染器 + Demo 页面（Kuikly Compose DSL）
include(":shared")
// Android 宿主壳
include(":androidApp")
