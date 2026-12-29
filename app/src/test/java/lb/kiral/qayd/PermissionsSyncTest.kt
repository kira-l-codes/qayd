package lb.kiral.qayd

import kotlinx.coroutines.runBlocking
import lb.kiral.qayd.data.Store
import lb.kiral.qayd.data.SyncTransport
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * What the account may do is the server's to say. A grant made on the dashboard has to reach the
 * phone on the next sync, without the shopkeeper signing in again.
 */
class PermissionsSyncTest {

    @get:Rule
    val folder = TemporaryFolder()

    private class FakeServer : SyncTransport {
        var canDiscount = false
        var canCredit = false
        var meCalls = 0

        override suspend fun login(baseUrl: String, email: String, password: String, deviceName: String): JSONObject =
            JSONObject().apply {
                put("token", "tok-1")
                put("user", user())
                put("shop", JSONObject().apply { put("id", "shop-1"); put("name", "محل الهواتف") })
            }

        override suspend fun me(baseUrl: String, token: String): JSONObject {
            meCalls++
            return JSONObject().put("user", user())
        }

        override suspend fun pull(baseUrl: String, token: String, since: Long): JSONObject = JSONObject().apply {
            put("rev", 1)
            put("has_more", false)
            put("shop", JSONObject().apply { put("name", "محل الهواتف"); put("rev", 1) })
            put("customers", JSONArray())
            put("entries", JSONArray())
            put("products", JSONArray())
            put("variants", JSONArray())
            put("sales", JSONArray())
        }

        override suspend fun push(baseUrl: String, token: String, mutations: JSONArray): JSONObject =
            JSONObject().put("rev", 1).put("results", JSONArray())

        private fun user() = JSONObject().apply {
            put("id", 7)
            put("name", "سامر")
            put("email", "samer@shop.test")
            put("role", "employee")
            put("can_manage_products", false)
            put("can_discount", canDiscount)
            put("can_credit", canCredit)
        }
    }

    @Test
    fun aGrantMadeOnTheDashboardReachesThePhoneWithoutSigningOut() = runBlocking {
        val server = FakeServer()
        val state = QaydState(Store(File(folder.newFolder(), "qayd")), transport = server)
        state.load()

        assertTrue(state.signIn("https://qayd.test", "samer@shop.test", "secret", "Samsung A15"))
        assertFalse(state.canDiscount)
        assertFalse(state.canCredit)
        assertTrue(state.isEmployee)

        // The owner ticks the two boxes in the dashboard; the phone finds out on its next sync.
        server.canDiscount = true
        server.canCredit = true
        state.syncNow(announce = false)

        assertTrue(server.meCalls > 0)
        assertTrue(state.canDiscount)
        assertTrue(state.canCredit)

        // And taken away again, without a sign-out.
        server.canCredit = false
        state.syncNow(announce = false)
        assertTrue(state.canDiscount)
        assertFalse(state.canCredit)
        state.stopPolling()
    }
}
