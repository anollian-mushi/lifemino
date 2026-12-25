package com.anodomino.lifemino.core

import java.net.HttpURLConnection
import java.net.Socket
import java.net.URL
import kotlinx.serialization.json.*
import org.junit.*
import org.junit.Assert.*

/** The computer's side, as the browser page does it. */
class TestComputer(private val address: String) {
    private val mine = LinkCipher.pair(); private lateinit var keys: LinkCipher.Keys; private lateinit var id: String; var n = 0L; var lastBody = ""
    fun raw(method: String, path: String, body: String? = null): Pair<Int, String> = (URL(address + path).openConnection() as HttpURLConnection).run {
        requestMethod = method; if (body != null) { doOutput = true; outputStream.use { it.write(body.encodeToByteArray()) } }
        responseCode to runCatching { inputStream.readBytes().decodeToString() }.getOrDefault("")
    }
    fun join(code: String): Boolean {
        val phone = Crypto.unbase64(Json.parseToJsonElement(raw("GET", "/hello").second).jsonObject["phone"]!!.jsonPrimitive.content)
        keys = LinkCipher.keys(mine.secret, phone, mine.public, phone, code)
        val (status, text) = raw("POST", "/join", buildJsonObject { put("computer", Crypto.base64(mine.public)); put("data", Crypto.base64(LinkCipher.seal("join".encodeToByteArray(), keys.up))) }.toString())
        if (status != 200) return false
        id = Json.parseToJsonElement(text).jsonObject["id"]!!.jsonPrimitive.content; return true
    }
    fun ask(what: String, with: JsonObject = JsonObject(emptyMap())): JsonObject? {
        lastBody = buildJsonObject { put("id", id); put("data", Crypto.base64(LinkCipher.seal(buildJsonObject { put("n", ++n); put("do", what); put("with", with) }.toString().encodeToByteArray(), keys.up))) }.toString()
        val (status, text) = raw("POST", "/call", lastBody); if (status != 200) return null
        return Json.parseToJsonElement(LinkCipher.open(Crypto.unbase64(Json.parseToJsonElement(text).jsonObject["data"]!!.jsonPrimitive.content), keys.down)!!.decodeToString()).jsonObject
    }
}

class LinkTest {
    private var asked = 0
    private val desk = LinkDesk({ what, with -> asked++; if (what == "bad") throw InputProblem("Please add a title.") else buildJsonObject { put("said", what); put("back", with) } })
    private var open = true
    private val server = LinkServer(desk, { open }) { if (it == "index.html") "text/html" to "<p>Hi</p>".encodeToByteArray() else null }
    private val computer by lazy { TestComputer("http://127.0.0.1:${server.start(listOf(0))}") }
    @After fun stop() = server.stop()

    @Test fun talksOnlyAfterTheRightCode() {
        assertEquals("<p>Hi</p>", computer.raw("GET", "/").second)
        val code = desk.code
        assertFalse(computer.join(if (code == "000000") "000001" else "000000")); assertFalse(desk.joined)
        assertTrue(computer.join(code)); assertTrue(desk.joined)
        assertEquals("tasks", computer.ask("tasks", buildJsonObject { put("text", "Ünï – ✓") })!!["ok"]!!.jsonObject["said"]!!.jsonPrimitive.content)
        assertEquals("Please add a title.", computer.ask("bad")!!["problem"]!!.jsonPrimitive.content)
        assertFalse("a code works once", TestComputer(computer.let { "http://127.0.0.1:${server.start()}" }).join(code))
    }

    @Test fun guessingGetsANewCode() {
        val code = desk.code; val wrong = if (code == "000000") "000001" else "000000"
        repeat(LinkDesk.TRIES - 1) { computer.join(wrong) }; assertEquals(code, desk.code)
        computer.join(wrong); assertFalse(desk.joined); assertTrue("a new code (the same one comes up once in a million)", code != desk.code)
    }

    @Test fun anOldMessageIsNotAcceptedAgain() {
        computer.join(desk.code); computer.ask("one"); val recorded = computer.lastBody
        assertEquals(403, computer.raw("POST", "/call", recorded).first); assertEquals(1, asked)
        desk.disconnect(); assertNull(computer.ask("two"))
    }

    @Test fun nothingReadableTravels() {
        computer.join(desk.code); computer.ask("secret-word", buildJsonObject { put("diary", "secret-word") })
        assertFalse("secret-word" in computer.lastBody); assertFalse("secret-word" in String(Crypto.unbase64(Json.parseToJsonElement(computer.lastBody).jsonObject["data"]!!.jsonPrimitive.content), Charsets.ISO_8859_1))
    }

    @Test fun strangeRequestsAreRefused() {
        val port = server.start(listOf(0))
        fun say(text: String) = Socket("127.0.0.1", port).use { it.getOutputStream().write(text.encodeToByteArray()); it.getOutputStream().flush(); it.shutdownOutput(); it.getInputStream().readBytes().decodeToString().substringBefore("\r\n") }
        assertTrue("another name for the phone", "403" in say("GET / HTTP/1.1\r\nHost: evil.example\r\n\r\n"))
        assertTrue("404" in say("GET /../../data HTTP/1.1\r\nHost: 192.168.1.2:$port\r\n\r\n"))
        assertTrue("413" in say("POST /call HTTP/1.1\r\nHost: 192.168.1.2\r\nContent-Length: 999999999\r\n\r\n"))
        assertTrue("403" in say("POST /call HTTP/1.1\r\nHost: 192.168.1.2\r\nContent-Length: 2\r\n\r\n{}"))
        assertTrue("403" in say("POST /join HTTP/1.1\r\nHost: 192.168.1.2\r\nContent-Length: 4\r\n\r\nrubb"))
        open = false; assertEquals("", say("GET / HTTP/1.1\r\nHost: 192.168.1.2\r\n\r\n"))
    }

    @Test fun changedMessagesDoNotOpen() {
        val key = Crypto.random(32); val sealed = LinkCipher.seal("hello".encodeToByteArray(), key)
        assertEquals("hello", LinkCipher.open(sealed, key)!!.decodeToString())
        for (i in sealed.indices) assertNull(LinkCipher.open(sealed.clone().also { it[i] = (it[i] + 1).toByte() }, key))
        assertNull(LinkCipher.open(ByteArray(3), key))
        assertEquals("", LinkCipher.open(LinkCipher.seal(ByteArray(0), key), key)!!.decodeToString())
    }

    @Test fun mobileDataIsNoWayIn() {
        assertEquals(listOf(LinkKind.BLUETOOTH, LinkKind.WIFI, LinkKind.HOTSPOT, LinkKind.CABLE), listOf("bt-pan", "wlan0", "wlan1", "rndis0").map(LinkKind::of))
        for (name in listOf("rmnet_data0", "rmnet1", "ccmni0", "tun0", "clat4", "v4-rmnet_data0", "dummy0", "lo", "p2p0")) assertNull(name, LinkKind.of(name))
    }
}
