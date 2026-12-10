package com.carai.app

/**
 * 伞形模块本身不写业务：它只负责把 shared-core / shared-domain / shared-ui-kuikly 打包成一个产物，
 * 并作为 Kuikly 主模块生成入口（KuiklyCoreEntry / initKuikly）。
 * 这里放一个常量，保证模块有源码（KMP 对空模块的产物处理在各平台不一致）。
 */
object AppInfo {
    const val SHARED_MODULE = "shared"
}
