// Android / iOS 构建入口。鸿蒙构建见 settings.ohos.gradle.kts（定制 Kotlin 工具链，不能与本构建混用）。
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
        // Kuikly 2.5+ 只发布在腾讯镜像；限定 group，避免其他依赖也去这个源里查找
        maven("https://mirrors.tencent.com/nexus/repository/maven-tencent/") {
            content { includeGroupByRegex("com\\.tencent\\.kuikly.*") }
        }
    }
}

rootProject.name = "app-future"

// ── 跨端共享层（KMP）────────────────────────────────────────────────
include(":shared-core")       // 底层基建：网络、序列化、KV、日志、时间、工具（不依赖 Kuikly）
include(":shared-domain")     // 业务域：Model / Repository / UseCase / 登录态 / 全局状态
include(":shared-uikit")      // 底座 UI：Kuikly 桥接 / BasePage / 路由 / 主题 / 通用组件（不含业务）
include(":shared-ui-kuikly")  // 业务页面（Kuikly 子模块，含 @Page）
include(":shared-umbrella")   // 伞形导出：Kuikly 主模块，打包成 shared.framework / libshared.so
// ── 宿主 ─────────────────────────────────────────────────────────────
include(":androidApp")
