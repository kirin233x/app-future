// 由 tools/protocol/gen.py 根据 shared-core/protocol/KRFilesModule.json 生成，不要手改
package com.carai.app.core.bridge.protocol

import com.carai.app.core.bridge.FakeNativeChannel

/** 协议里每个方法的样例，和按样例回答的假原生 */
internal object FileSamples {
    const val CACHE_DIR_PARAMS = """{}"""
    const val CACHE_DIR = """/data/cache"""
    const val FILES_DIR_PARAMS = """{}"""
    const val FILES_DIR = """/data/files"""
    const val EXISTS_PARAMS = """{"path": "/data/a.txt"}"""
    const val EXISTS = """1"""
    const val READ_TEXT_PARAMS = """{"path": "/data/a.txt"}"""
    const val READ_TEXT = """hello"""
    const val WRITE_TEXT_PARAMS = """{"path": "/data/a.txt", "text": "hello", "append": true}"""
    const val WRITE_TEXT = """1"""
    const val DELETE_PARAMS = """{"path": "/data/a.txt"}"""
    const val DELETE = """1"""
    const val MOVE_PARAMS = """{"path": "/data/a.txt", "to": "/data/b.txt"}"""
    const val MOVE = """1"""
    const val SIZE_PARAMS = """{"path": "/data/a.txt"}"""
    const val SIZE = """5"""
    const val LIST_PARAMS = """{"path": "/data/a.txt"}"""
    const val LIST = """["a.txt"]"""
    const val MKDIRS_PARAMS = """{"path": "/data/a.txt"}"""
    const val MKDIRS = """1"""

    fun channel() = FakeNativeChannel()
        .onSync("KRFilesModule.cacheDir") { CACHE_DIR }
        .onSync("KRFilesModule.filesDir") { FILES_DIR }
        .onSync("KRFilesModule.exists") { EXISTS }
        .onSync("KRFilesModule.readText") { READ_TEXT }
        .onSync("KRFilesModule.writeText") { WRITE_TEXT }
        .onSync("KRFilesModule.delete") { DELETE }
        .onSync("KRFilesModule.move") { MOVE }
        .onSync("KRFilesModule.size") { SIZE }
        .onSync("KRFilesModule.list") { LIST }
        .onSync("KRFilesModule.mkdirs") { MKDIRS }
}
