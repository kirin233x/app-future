package com.carai.app.core

import com.carai.app.core.json.AppJson
import com.carai.app.core.json.LenientBoolean
import com.carai.app.core.json.LenientDouble
import com.carai.app.core.json.LenientInt
import com.carai.app.core.json.LenientListSerializer
import com.carai.app.core.json.LenientLong
import com.carai.app.core.json.LenientString
import com.carai.app.core.json.SafeEnumSerializer
import com.carai.app.core.json.ServerTime
import com.carai.app.core.json.TypedPolymorphicSerializer
import com.carai.app.core.json.decodeOrNull
import kotlinx.datetime.Instant
import kotlinx.serialization.Serializable
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull

class SerializationTest {
    enum class State(val code: String) {
        PAID("paid"), DONE("2"), UNKNOWN("");
        object Safe : SafeEnumSerializer<State>("State", entries, UNKNOWN, { it.code })
    }

    @Serializable
    data class Order(
        val id: LenientString = "none",
        val count: LenientInt = 0,
        val serial: LenientLong = 0,
        val price: LenientDouble = 0.0,
        val paid: LenientBoolean = false,
        val at: ServerTime? = null,
        @Serializable(with = LenientListSerializer::class) val tags: List<String> = listOf("default"),
        @Serializable(with = LenientListSerializer::class) val items: List<Item> = emptyList(),
        @Serializable(with = State.Safe::class) val state: State = State.UNKNOWN,
        val history: List<@Serializable(with = State.Safe::class) State> = emptyList(),
    )

    @Serializable
    data class Item(val name: String)

    private fun order(json: String) = AppJson.decodeFromString(Order.serializer(), json)

    @Test
    fun scalarsAcceptEachOthersForm() {
        val o = order("""{"id":1001,"count":"3","serial":"9007199254740993","price":"9.5","paid":1}""")
        assertEquals("1001", o.id)
        assertEquals(3, o.count)
        // 超过 2^53，经 Double 中转会变成 …992
        assertEquals(9007199254740993, o.serial)
        assertEquals(9.5, o.price)
        assertEquals(true, o.paid)

        val odd = order("""{"id":{"a":1},"count":3.0,"price":"abc","paid":"maybe"}""")
        assertEquals("", odd.id)
        assertEquals(3, odd.count)
        assertEquals(0.0, odd.price)
        assertEquals(false, odd.paid)
    }

    @Test
    fun missingFieldUsesDefault() {
        val o = order("{}")
        assertEquals("none", o.id)
        assertEquals(listOf("default"), o.tags)
    }

    @Test
    fun listDropsBrokenElementsAndNull() {
        assertEquals(listOf(Item("a"), Item("b")), order("""{"items":[{"name":"a"},{"x":1},null,{"name":"b"}]}""").items)
        assertEquals(emptyList(), order("""{"items":null}""").items)
        assertEquals(emptyList(), order("""{"items":""}""").items)
    }

    @Test
    fun enumFallsBackInsideList() {
        val o = order("""{"state":"PAID","history":["paid",2,"refunding",null]}""")
        assertEquals(State.PAID, o.state)
        assertEquals(listOf(State.PAID, State.DONE, State.UNKNOWN, State.UNKNOWN), o.history)
        assertEquals("\"paid\"", AppJson.encodeToString(State.Safe, State.PAID))
    }

    @Test
    fun serverTimeForms() {
        val expected = Instant.parse("2026-12-10T08:30:00Z")
        listOf("1796891400000", "1796891400", "\"1796891400000\"", "\"2026-12-10T08:30:00Z\"").forEach {
            assertEquals(expected, order("""{"at":$it}""").at, it)
        }
        assertNull(order("""{"at":null}""").at)
        assertNull(AppJson.decodeOrNull(Order.serializer(), """{"at":"昨天"}"""))
        assertEquals("1796891400000", AppJson.encodeToString(com.carai.app.core.json.ServerTimeSerializer, expected))
    }

    @Serializable(with = FloorSerializer::class)
    sealed interface Floor { val type: String }
    @Serializable
    data class BannerFloor(override val type: String = "banner", val images: List<String> = emptyList()) : Floor
    @Serializable
    data class UnknownFloor(override val type: String = "") : Floor
    object FloorSerializer : TypedPolymorphicSerializer<Floor>(Floor::class, UnknownFloor.serializer(), "banner" to BannerFloor.serializer())

    @Serializable
    data class Home(val floors: List<Floor> = emptyList())

    @Test
    fun unknownPolymorphicTypeKeepsRest() {
        val home = AppJson.decodeFromString(Home.serializer(), """{"floors":[{"type":"live","id":1},{"type":"banner","images":["a"]},{}]}""")
        assertEquals(UnknownFloor("live"), home.floors[0])
        assertEquals(listOf("a"), assertIs<BannerFloor>(home.floors[1]).images)
        assertEquals(UnknownFloor(""), home.floors[2])
        assertEquals(home, AppJson.decodeFromString(Home.serializer(), AppJson.encodeToString(Home.serializer(), home)))
    }
}
