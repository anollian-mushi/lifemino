package com.anodomino.lifemino.core

import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.serialization.json.*
import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.engines.XSalsa20Engine
import org.bouncycastle.crypto.macs.Poly1305
import org.bouncycastle.crypto.params.*

/**
 * Locks what a computer and the phone tell each other. A browser offers its own encryption only to pages with
 * a certificate, which a phone at home cannot have, so the page brings TweetNaCl along. This is the same on our side:
 * both make a fresh key pair (X25519), and the messages are NaCl's "secretbox" (XSalsa20 with Poly1305).
 *
 * It protects against everyone who only listens on the same network. It cannot protect against someone who
 * controls the network and swaps the page itself.
 */
object LinkCipher {
    private const val NONCE = 24; private const val TAG = 16
    private val random = SecureRandom()

    class Pair(val secret: ByteArray, val public: ByteArray)
    /** [up] is for what the computer sends, [down] for what the phone answers. */
    class Keys(val up: ByteArray, val down: ByteArray)

    fun pair(): Pair { val key = X25519PrivateKeyParameters(random); return Pair(key.encoded, key.generatePublicKey().encoded) }

    /** The code goes into the keys. Without it nothing can be opened. */
    fun keys(mySecret: ByteArray, theirPublic: ByteArray, computer: ByteArray, phone: ByteArray, code: String): Keys {
        require(theirPublic.size == 32)
        val shared = ByteArray(32)
        X25519Agreement().apply { init(X25519PrivateKeyParameters(mySecret, 0)) }.calculateAgreement(X25519PublicKeyParameters(theirPublic, 0), shared, 0)
        val hash = MessageDigest.getInstance("SHA-512").run { update("lifemino-link-1".encodeToByteArray()); update(shared); update(computer); update(phone); digest(code.encodeToByteArray()) }
        return Keys(hash.copyOfRange(0, 32), hash.copyOfRange(32, 64))
    }

    fun seal(message: ByteArray, key: ByteArray): ByteArray {
        val nonce = ByteArray(NONCE).also(random::nextBytes)
        val stream = stream(key, nonce); val first = ByteArray(32).also { stream.processBytes(it, 0, 32, it, 0) }
        val out = ByteArray(NONCE + TAG + message.size)
        nonce.copyInto(out)
        stream.processBytes(message, 0, message.size, out, NONCE + TAG)
        tag(first, out).copyInto(out, NONCE)
        return out
    }

    /** Null when the key is another one or anything was changed. */
    fun open(data: ByteArray, key: ByteArray): ByteArray? {
        if (data.size < NONCE + TAG) return null
        val stream = stream(key, data.copyOf(NONCE)); val first = ByteArray(32).also { stream.processBytes(it, 0, 32, it, 0) }
        if (!MessageDigest.isEqual(tag(first, data), data.copyOfRange(NONCE, NONCE + TAG))) return null
        return ByteArray(data.size - NONCE - TAG).also { stream.processBytes(data, NONCE + TAG, it.size, it, 0) }
    }

    private fun stream(key: ByteArray, nonce: ByteArray) = XSalsa20Engine().apply { init(true, ParametersWithIV(KeyParameter(key), nonce)) }
    private fun tag(key: ByteArray, data: ByteArray) = ByteArray(TAG).also { out -> Poly1305().run { init(KeyParameter(key)); update(data, NONCE + TAG, data.size - NONCE - TAG); doFinal(out, 0) } }
}

/** What the phone's side remembers: its code, and the one computer that is connected. */
class LinkDesk(private val answer: (what: String, asked: JsonObject) -> JsonElement, private val changed: () -> Unit = {}) {
    private class Session(val id: String, val keys: LinkCipher.Keys) { var last = 0L }
    private val pair = LinkCipher.pair()
    private var session: Session? = null
    private var wrong = 0
    @Volatile var code = newCode(); private set
    @Volatile var lastHeard = 0L; private set
    val joined @Synchronized get() = session != null

    fun hello(): JsonObject = buildJsonObject { put("phone", Crypto.base64(pair.public)) }

    /** A code can be used once. After five wrong tries there is a new one, so guessing leads nowhere. */
    @Synchronized fun join(asked: JsonObject): JsonObject? {
        val computer = Crypto.unbase64(asked.text("computer")); if (computer.size != 32) return null
        val keys = runCatching { LinkCipher.keys(pair.secret, computer, computer, pair.public, code) }.getOrNull() ?: return null
        if (LinkCipher.open(Crypto.unbase64(asked.text("data")), keys.up)?.decodeToString() != "join") {
            if (++wrong >= TRIES) { wrong = 0; code = newCode() }
            changed(); return null
        }
        val new = Session(Crypto.hex(Crypto.random(16)), keys)
        session = new; wrong = 0; code = newCode(); lastHeard = System.currentTimeMillis(); changed()
        return buildJsonObject { put("id", new.id); put("data", Crypto.base64(LinkCipher.seal("joined".encodeToByteArray(), keys.down))) }
    }

    /** Null when the computer is not, or no longer, connected. */
    fun call(asked: JsonObject): JsonObject? {
        val current = synchronized(this) { session }?.takeIf { it.id == asked.text("id") } ?: return null
        val message = LinkCipher.open(Crypto.unbase64(asked.text("data")), current.keys.up) ?: return null
        val request = Json.parseToJsonElement(message.decodeToString()).jsonObject
        val number = request["n"]!!.jsonPrimitive.long
        // A message that was recorded and sent again has an old number.
        synchronized(this) { if (number <= current.last) return null; current.last = number }
        // "bye" comes when the browser's page closes; it may be loaded again. After "leave" a new code is needed.
        val leaving = request.text("do") == "bye" || request.text("do") == "leave"
        if (request.text("do") == "leave") disconnect()
        lastHeard = if (leaving) 0 else System.currentTimeMillis()
        val result = buildJsonObject {
            put("n", number)
            if (leaving) put("ok", true) else try { put("ok", answer(request.text("do"), request["with"] as? JsonObject ?: JsonObject(emptyMap()))) } catch (problem: InputProblem) { put("problem", problem.message) }
        }
        return buildJsonObject { put("data", Crypto.base64(LinkCipher.seal(result.toString().encodeToByteArray(), current.keys.down))) }
    }

    @Synchronized fun disconnect() { session = null; code = newCode(); changed() }

    private fun JsonObject.text(name: String) = getValue(name).jsonPrimitive.content

    companion object {
        const val TRIES = 5
        private fun newCode() = "%06d".format(java.util.Locale.ROOT, SecureRandom().nextInt(1_000_000))
    }
}

/** The ways a computer can reach this phone directly. Mobile data and VPNs are never among them. */
enum class LinkKind(val title: String) {
    BLUETOOTH("Bluetooth"), WIFI("Wi-Fi"), HOTSPOT("This phone's hotspot"), CABLE("USB cable");

    companion object {
        /** From the name Android gives a connection. Null for one that leads out into the world. */
        fun of(name: String): LinkKind? = name.lowercase().let { n -> when {
            n.startsWith("bt-pan") || n.startsWith("bt_pan") || n.startsWith("bnep") -> BLUETOOTH
            n.startsWith("rndis") || n.startsWith("usb") || n.startsWith("ncm") || n.startsWith("eth") -> CABLE
            n.startsWith("ap_br") || n.startsWith("ap") || n.startsWith("swlan") || n.startsWith("softap") || n.startsWith("wlan") && n != "wlan0" -> HOTSPOT
            n == "wlan0" -> WIFI
            else -> null
        } }
    }
}
