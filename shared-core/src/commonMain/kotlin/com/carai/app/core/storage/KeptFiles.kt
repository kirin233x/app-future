package com.carai.app.core.storage

import com.carai.app.core.util.Ids

/**
 * 还要用的文件：没传完的照片等。选好的图片在 `cacheDir` 里，3 天后会被自动清理，系统缺空间时也会删；
 * 移到这里（`filesDir/kept/归属/文件名`）就不会丢，用完由归属方 [release]。用户清理缓存也不影响。
 *
 * 需要保存到本地时只存 [归属, 文件名]，用的时候再 [path]：iOS 每次更新 App 后沙盒目录的绝对路径都会变。
 */
class KeptFiles(private val files: FileSystem) {
    private val root get() = Paths.join(files.filesDir, "kept")

    /** 把 [path] 移到 [owner] 名下，返回文件名；失败（文件没了、写不进去）返回 null。已经在这里的原样返回 */
    fun keep(owner: String, path: String): String? {
        val name = Paths.fileName(path)
        if (path == path(owner, name)) return name.takeIf { files.exists(path) }
        val ext = Paths.extension(path)
        val target = Ids.uuid() + if (ext.isEmpty()) "" else ".$ext"
        return target.takeIf { files.move(path, path(owner, target)) }
    }

    fun path(owner: String, name: String): String = Paths.join(dir(owner), checked(name))

    fun exists(owner: String, name: String) = files.exists(path(owner, name))

    fun release(owner: String, name: String) = files.delete(path(owner, name))

    fun release(owner: String) = files.delete(dir(owner))

    /** 删掉不属于 [alive] 的：进程在「移过来」和「记下来」之间被杀，会留下没人认领的文件 */
    fun sweep(alive: Set<String>) = files.list(root).filter { it !in alive }.forEach { release(it) }

    private fun dir(owner: String) = Paths.join(root, checked(owner))

    /** 名字要拼进路径，不能跳到别的目录 */
    private fun checked(name: String) = name.also { require(it.isNotEmpty() && '/' !in it && it != "." && it != "..") { "不能当文件名：$it" } }
}
