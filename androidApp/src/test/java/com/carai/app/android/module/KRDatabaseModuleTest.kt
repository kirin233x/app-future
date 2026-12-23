package com.carai.app.android.module

import android.app.Application
import android.os.Looper
import com.carai.app.android.host.HostRuntime
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.TimeUnit

/** 数据库 Module 的真实 SQL 行为：类型、绑定、事务回滚（协议的 Kotlin 侧在 shared-core 的 PlatformExtTest） */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class KRDatabaseModuleTest {
    private val module = KRDatabaseModule()

    @Before
    fun setUp() {
        HostRuntime::class.java.getDeclaredField("app").apply { isAccessible = true }.set(HostRuntime, RuntimeEnvironment.getApplication())
    }

    private fun call(method: String, params: String): JSONObject {
        var out: String? = null
        module.call(method, params) { out = it as String }
        val end = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (out == null && System.nanoTime() < end) { Thread.sleep(5); shadowOf(Looper.getMainLooper()).idle() }
        return JSONObject(out ?: error("no reply"))
    }

    @Test
    fun typesBindingAndRollback() {
        assertTrue(call("batch", """{"db":"t","statements":[{"sql":"CREATE TABLE a(id TEXT PRIMARY KEY, n INTEGER, d REAL, s TEXT)"},{"sql":"INSERT INTO a VALUES(?,?,?,?)","args":["x",1700000000000,1.5,null]}]}""").getBoolean("ok"))
        val row = call("query", """{"db":"t","sql":"SELECT * FROM a WHERE n > ?","args":[5]}""").getJSONArray("rows").getJSONObject(0)
        assertEquals(1700000000000, row.getLong("n"))
        assertEquals(1.5, row.getDouble("d"), 0.0)
        assertTrue(row.isNull("s"))
        // 没有列类型可参照的比较：按字符串绑定会得到 0
        assertEquals(1, call("query", """{"db":"t","sql":"SELECT length(id) < ? AS r FROM a","args":[2]}""").getJSONArray("rows").getJSONObject(0).getInt("r"))

        // 第二条主键冲突，第一条也不能留下
        val failed = call("batch", """{"db":"t","statements":[{"sql":"INSERT INTO a(id) VALUES(?)","args":["y"]},{"sql":"INSERT INTO a(id) VALUES(?)","args":["x"]}]}""")
        assertFalse(failed.getBoolean("ok"))
        assertEquals("sql", failed.getString("code"))
        assertEquals(1, call("query", """{"db":"t","sql":"SELECT COUNT(*) AS c FROM a"}""").getJSONArray("rows").getJSONObject(0).getInt("c"))
        assertFalse(call("query", """{"db":"../x","sql":"SELECT 1"}""").getBoolean("ok"))
    }
}
