package com.carai.app.domain

import com.carai.app.core.CoreGraph
import com.carai.app.core.result.AppResult
import com.carai.app.core.result.getOrNull
import com.carai.app.domain.contract.Author
import com.carai.app.domain.contract.CarBrief
import com.carai.app.domain.mall.Product
import com.carai.app.domain.mall.ProductFit
import com.carai.app.domain.mall.fitFor
import com.carai.app.domain.session.Session
import com.carai.app.domain.session.User
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** 模块对外接口（domain/contract）：别的模块看到的内容要和模块自己的数据一致 */
class ModuleContractTest {
    private fun graph() = AppGraph(CoreGraph.forTest(), AppConfig()).also { it.sessionManager.login(Session("t", user = User("u1", "测试", "13800138000"))) }

    @Test
    fun carApiFollowsTheGarage() = runTest {
        val g = graph()
        assertFalse(g.carApi.garageNow.loaded)
        assertNull(g.carApi.destinationTarget())
        assertIs<AppResult.Success<Unit>>(g.carApi.ensureLoaded())
        val garage = g.carApi.garage.first()
        assertTrue(garage.loaded)
        assertEquals(g.vehicles.garage.value.current?.vin, garage.current?.vin)
        assertEquals(garage.current, g.carApi.destinationTarget())
        // 绑定后自动切到新车，别的模块马上能看到
        val other = g.vehicles.bind("LCARA100000000002").getOrNull()!!
        assertEquals(other.vin, g.carApi.garage.first().current?.vin)
        assertEquals(2, g.carApi.garageNow.cars.size)
        g.sessionManager.logout()
        assertNull(g.carApi.garageNow.current)
    }

    @Test
    fun messageApiSharesTheBlockList() = runTest {
        val g = graph()
        g.messageApi.block(Author("a9", "某人"))
        assertEquals(setOf("a9"), g.messageApi.blocked.first())
        assertTrue(g.message.notificationSettings.prefs.value.isBlocked("a9"))
        g.messageApi.unblock("a9")
        assertTrue(g.messageApi.blockedNow.isEmpty())
    }

    @Test
    fun productFitsTheCurrentCar() {
        val car = CarBrief("v", "我的座驾", "CarAI S1 长续航版")
        val product = Product("p", "脚垫", "", 100, fitModels = listOf("CarAI S1"))
        assertEquals(ProductFit.Fits(car), product.fitFor(car))
        assertIs<ProductFit.NotFits>(product.fitFor(car.copy(model = "CarAI S10")))
        assertNull(product.fitFor(null))
        assertNull(product.copy(fitModels = emptyList()).fitFor(car))
    }
}
