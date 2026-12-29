package lb.kiral.qayd.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The server link's small memory file: token, account, the revision cursor and the queued changes.
 * Kept apart from qayd.json so a backup or the ledger file never carries the session token.
 */
class SyncStore(private val dir: File) {

    private val file = File(dir, "sync.json")

    fun load(): SyncState {
        val text = runCatching { if (file.exists()) file.readText() else null }.getOrNull() ?: return SyncState()
        val root = runCatching { JSONObject(text) }.getOrNull() ?: return SyncState()

        val pending = ArrayList<PendingMutation>()
        val array = root.optJSONArray("pending") ?: JSONArray()
        for (i in 0 until array.length()) {
            val row = array.optJSONObject(i) ?: continue
            val type = row.optString("type")
            val op = row.optString("op")
            val id = row.optString("id")
            if (type.isBlank() || op.isBlank() || id.isBlank()) continue
            pending += PendingMutation(
                type = type,
                op = op,
                id = id,
                baseRev = row.optLong("base_rev", 0L),
                data = row.optJSONObject("data"),
                shop = row.optString("shop"),
                attempts = row.optInt("attempts", 0),
                nextTryAt = row.optLong("next_try_at", 0L),
                problem = row.optString("problem").ifBlank { null }
            )
        }

        val conflicts = ArrayList<SyncConflict>()
        val kept = root.optJSONArray("conflicts") ?: JSONArray()
        for (i in 0 until kept.length()) {
            val row = kept.optJSONObject(i) ?: continue
            val type = row.optString("type")
            val id = row.optString("id")
            if (type.isBlank() || id.isBlank()) continue
            conflicts += SyncConflict(
                type = type,
                id = id,
                local = row.optJSONObject("local"),
                server = row.optJSONObject("server"),
                at = row.optLong("at", 0L)
            )
        }

        return SyncState(
            baseUrl = root.optString("baseUrl", SyncState.DEFAULT_BASE_URL).ifBlank { SyncState.DEFAULT_BASE_URL },
            token = root.optString("token"),
            userName = root.optString("userName"),
            userEmail = root.optString("userEmail"),
            role = root.optString("role"),
            shopName = root.optString("shopName"),
            shopId = root.optString("shopId"),
            variantsEnabled = root.optBoolean("variantsEnabled", false),
            canDiscount = if (root.has("canDiscount")) root.optBoolean("canDiscount", false) else null,
            canCredit = if (root.has("canCredit")) root.optBoolean("canCredit", false) else null,
            canManageProducts = if (root.has("canManageProducts")) root.optBoolean("canManageProducts", false) else null,
            lastRev = root.optLong("lastRev", 0L),
            lastSyncAt = root.optLong("lastSyncAt", 0L),
            shopRev = root.optLong("shopRev", 0L),
            pending = pending,
            conflicts = conflicts
        )
    }

    fun save(state: SyncState): Boolean {
        val root = JSONObject().apply {
            put("baseUrl", state.baseUrl)
            put("token", state.token)
            put("userName", state.userName)
            put("userEmail", state.userEmail)
            put("role", state.role)
            put("shopName", state.shopName)
            put("shopId", state.shopId)
            put("variantsEnabled", state.variantsEnabled)
            state.canDiscount?.let { put("canDiscount", it) }
            state.canCredit?.let { put("canCredit", it) }
            state.canManageProducts?.let { put("canManageProducts", it) }
            put("lastRev", state.lastRev)
            put("lastSyncAt", state.lastSyncAt)
            put("shopRev", state.shopRev)
            val kept = JSONArray()
            for (c in state.conflicts) {
                val row = JSONObject().apply {
                    put("type", c.type)
                    put("id", c.id)
                    if (c.local != null) put("local", c.local)
                    if (c.server != null) put("server", c.server)
                    put("at", c.at)
                }
                kept.put(row)
            }
            put("conflicts", kept)
            val array = JSONArray()
            for (m in state.pending) {
                val row = JSONObject().apply {
                    put("type", m.type)
                    put("op", m.op)
                    put("id", m.id)
                    put("base_rev", m.baseRev)
                    if (m.data != null) put("data", m.data)
                    put("shop", m.shop)
                    put("attempts", m.attempts)
                    put("next_try_at", m.nextTryAt)
                    if (m.problem != null) put("problem", m.problem)
                }
                array.put(row)
            }
            put("pending", array)
        }

        return runCatching {
            if (!dir.exists()) dir.mkdirs()
            val temp = File(dir, "sync.json.tmp")
            temp.writeText(root.toString())
            temp.renameTo(file)
        }.getOrDefault(false)
    }
}
