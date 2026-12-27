package com.carai.app.core.storage

/**
 * 应用沙盒内的文件读写（SPI）。生产实现：uikit 的 KuiklyFileSystem → 原生 KRFilesModule。
 *
 * - 路径一律用绝对路径；用 [cacheDir] / [filesDir] + [Paths.join] 拼接，不要硬编码平台路径
 * - cacheDir：可被系统清理（下载缓存、临时文件）；filesDir：持久保存（用户数据）
 * - 同步调用，必须在 Kuikly 线程；只适合小文本文件，大文件走网络模块的 download
 */
interface FileSystem {
    val cacheDir: String
    val filesDir: String

    fun exists(path: String): Boolean

    /** 文件不存在或读取失败返回 null */
    fun readText(path: String): String?

    /** 自动创建父目录；成功返回 true */
    fun writeText(path: String, text: String, append: Boolean = false): Boolean

    /** 删除文件或目录（目录递归删除） */
    fun delete(path: String): Boolean

    /** 移动或改名，目标已存在时覆盖；成功返回 true */
    fun move(from: String, to: String): Boolean

    /** 文件字节数；不存在返回 -1。目录的大小用 `core.storage` 统计（在后台线程算） */
    fun size(path: String): Long

    /** 目录下的文件和子目录的名字（不含路径）；目录不存在返回空 */
    fun list(dir: String): List<String>

    fun mkdirs(dir: String): Boolean
}

object Paths {
    fun join(vararg parts: String): String =
        parts.filter { it.isNotEmpty() }.mapIndexed { i, p ->
            if (i == 0) p.trimEnd('/') else p.trim('/')
        }.joinToString("/")

    fun fileName(path: String): String = path.trimEnd('/').substringAfterLast('/')
    fun parent(path: String): String = path.trimEnd('/').substringBeforeLast('/', "")
    fun extension(path: String): String = fileName(path).substringAfterLast('.', "")
}

/** 内存实现：单测 / 预览用 */
class InMemoryFileSystem(
    override val cacheDir: String = "/mem/cache",
    override val filesDir: String = "/mem/files",
) : FileSystem {
    private val files = LinkedHashMap<String, String>()

    override fun exists(path: String) = files.containsKey(path) || files.keys.any { it.startsWith("$path/") }
    override fun readText(path: String) = files[path]
    override fun writeText(path: String, text: String, append: Boolean): Boolean {
        files[path] = if (append) (files[path] ?: "") + text else text
        return true
    }
    override fun delete(path: String): Boolean {
        val keys = files.keys.filter { it == path || it.startsWith("$path/") }
        keys.forEach { files.remove(it) }
        return keys.isNotEmpty()
    }
    override fun move(from: String, to: String): Boolean {
        files[to] = files.remove(from) ?: return false
        return true
    }
    override fun size(path: String): Long {
        files[path]?.let { return it.encodeToByteArray().size.toLong() }
        val children = files.filterKeys { it.startsWith("$path/") }
        return if (children.isEmpty()) -1 else children.values.sumOf { it.encodeToByteArray().size.toLong() }
    }
    override fun list(dir: String): List<String> {
        val root = dir.trimEnd('/') + "/"
        return files.keys.filter { it.startsWith(root) }.map { it.removePrefix(root).substringBefore('/') }.distinct()
    }
    override fun mkdirs(dir: String) = true
}
