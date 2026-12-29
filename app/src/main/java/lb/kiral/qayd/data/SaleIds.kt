package lb.kiral.qayd.data

import java.security.MessageDigest
import java.util.UUID

/**
 * The ids of the rows a sale derives. The phone and the server must produce the same id for the same
 * sale, or the debt written on the phone and the debt written by the server would be two rows.
 *
 * UUIDv5: SHA-1 over the namespace bytes followed by the UTF-8 name, then the version and variant
 * bits. Java's `UUID.nameUUIDFromBytes` is v3/MD5 and does not match, so it is not used here.
 */
object SaleIds {

    /** The namespace the contract fixes for everything a sale derives. */
    const val NAMESPACE = "6f2f9a3c-1b7e-5c8d-9e0a-3d5b7c9e1f20"

    /** The debt a credit sale writes, as one entry in the customer's ledger. */
    fun debtEntry(saleId: String): String = v5("$saleId:debt")

    /** The reversal written when a sale is voided. */
    fun voidEntry(saleId: String): String = v5("$saleId:void")

    /** RFC 4122 name-based UUID, version 5. */
    fun v5(name: String, namespace: String = NAMESPACE): String {
        val ns = UUID.fromString(namespace)
        val digest = MessageDigest.getInstance("SHA-1")
        digest.update(bytesOf(ns))
        digest.update(name.toByteArray(Charsets.UTF_8))
        val hash = digest.digest()
        hash[6] = ((hash[6].toInt() and 0x0F) or 0x50).toByte()
        hash[8] = ((hash[8].toInt() and 0x3F) or 0x80).toByte()
        return format(hash)
    }

    private fun bytesOf(uuid: UUID): ByteArray {
        val out = ByteArray(16)
        var most = uuid.mostSignificantBits
        var least = uuid.leastSignificantBits
        for (i in 7 downTo 0) {
            out[i] = (most and 0xFF).toByte()
            most = most ushr 8
        }
        for (i in 15 downTo 8) {
            out[i] = (least and 0xFF).toByte()
            least = least ushr 8
        }
        return out
    }

    private fun format(hash: ByteArray): String {
        val hex = StringBuilder(36)
        for (i in 0 until 16) {
            if (i == 4 || i == 6 || i == 8 || i == 10) hex.append('-')
            hex.append("%02x".format(hash[i]))
        }
        return hex.toString()
    }
}
