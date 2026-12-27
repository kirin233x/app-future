package com.carai.app.core

import com.carai.app.core.lifecycle.MemoryLevel
import com.carai.app.core.lifecycle.MemoryPressure
import com.carai.app.core.platform.FakeSystemService
import com.carai.app.core.platform.SystemState
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class MemoryPressureTest {
    private val system = FakeSystemService()
    private val memory = CoreGraph.forTest(systemService = system).also { it.observeSystem() }.memory

    private fun TestScope.record(): List<MemoryLevel> {
        memory.scope = backgroundScope
        val seen = mutableListOf<MemoryLevel>()
        backgroundScope.launch { memory.level.collect { seen += it } }
        runCurrent()
        return seen
    }

    private fun TestScope.send(level: MemoryLevel) { system.emit(SystemState(memory = level)); runCurrent() }

    @Test
    fun repeatedSignalsCountOnceAndRecoverAfterTheLast() = runTest {
        val seen = record()
        repeat(5) { send(MemoryLevel.CRITICAL); advanceTimeBy(MemoryPressure.HOLD_MS / 2) }
        send(MemoryLevel.LOW)
        assertEquals(listOf(MemoryLevel.NORMAL, MemoryLevel.CRITICAL), seen, "重复通知、压力期间变轻都不再触发一次")
        advanceTimeBy(MemoryPressure.HOLD_MS - 1)
        assertEquals(MemoryLevel.CRITICAL, memory.level.value)
        advanceTimeBy(2)
        assertEquals(MemoryLevel.NORMAL, memory.level.value)
        send(MemoryLevel.LOW); send(MemoryLevel.CRITICAL)
        assertEquals(listOf(MemoryLevel.LOW, MemoryLevel.CRITICAL), seen.takeLast(2), "变得更紧时要通知")
    }

    @Test
    fun otherSystemChangesDoNotTouchIt() = runTest {
        val seen = record()
        system.emit(SystemState(dark = true))
        runCurrent()
        assertEquals(listOf(MemoryLevel.NORMAL), seen)
    }
}
