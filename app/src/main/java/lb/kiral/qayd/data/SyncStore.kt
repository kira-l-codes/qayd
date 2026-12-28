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
                data = row.optJSONObject("data")
            )
        }

        return SyncState(
            baseUrl = root.optString("baseUrl", SyncState.DEFAULT_BASE_URL).ifBlank { SyncState.DEFAULT_BASE_URL },
            token = root.optString("token"),
            userName = root.optString("userName"),
            userEmail = root.optString("userEmail"),
            role = root.optString("role"),
            shopName = root.optString("shopName"),
            lastRev = root.optLong("lastRev", 0L),
            lastSyncAt = root.optLong("lastSyncAt", 0L),
            pending = pending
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
            put("lastRev", state.lastRev)
            put("lastSyncAt", state.lastSyncAt)
            val array = JSONArray()
            for (m in state.pending) {
                val row = JSONObject().apply {
                    put("type", m.type)
                    put("op", m.op)
                    put("id", m.id)
                    put("base_rev", m.baseRev)
                    if (m.data != null) put("data", m.data)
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
