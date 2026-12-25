package com.anodomino.lifemino.link

import com.anodomino.lifemino.Core
import com.anodomino.lifemino.R
import com.anodomino.lifemino.core.*
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking

/** Lets a computer nearby use Lifemino in its browser, for as long as the page "Use with a computer" is open. */
class Desk(private val core: Core) {
    data class Way(val kind: LinkKind, val address: String)
    data class State(val port: Int, val code: String, val connected: Boolean, val ways: List<Way>)

    /** Null while nobody can connect. */
    val state = MutableStateFlow<State?>(null)
    private val calls = DeskCalls(core)
    private val desk = LinkDesk({ what, with -> runBlocking { calls.answer(what, with) } }, ::refresh)
    private val server = LinkServer(desk, { it.isLoopbackAddress || ways().any { way -> way.address == it.hostAddress } }, ::file)
    @Volatile private var port = 0

    fun start() { port = server.start(); refresh() }
    /** The computer may come back with its key when the page is opened again shortly after. */
    fun pause() { server.stop(); port = 0; state.value = null }
    fun stop() { pause(); desk.disconnect(); calls.close() }
    fun disconnect() = desk.disconnect()

    /** Networks come and go, for example when Bluetooth is switched on. */
    fun refresh() { if (port != 0) state.value = State(port, desk.code, desk.joined && System.currentTimeMillis() - desk.lastHeard < QUIET, ways()) }

    private fun ways(): List<Way> = runCatching { NetworkInterface.getNetworkInterfaces().asSequence().filter { it.isUp && !it.isLoopback }
        .flatMap { net -> val kind = LinkKind.of(net.name); if (kind == null) emptySequence() else net.inetAddresses.asSequence().filter { it.isAtHome() }.map { Way(kind, it.hostAddress!!) } }.sortedBy { it.kind }.toList() }.getOrDefault(emptyList())
    private fun InetAddress.isAtHome() = this is Inet4Address && (isSiteLocalAddress || isLinkLocalAddress)

    private fun file(name: String): Pair<String, ByteArray>? = when (name) {
        "index.html" -> "text/html; charset=utf-8" to asset(name); "desk.css" -> "text/css; charset=utf-8" to asset(name)
        "desk.js", "shelf.js", "nacl.js" -> "text/javascript; charset=utf-8" to asset(name)
        "bricolage.ttf" -> "font/ttf" to font(R.font.bricolage); "fraunces.ttf" -> "font/ttf" to font(R.font.fraunces)
        "literata.ttf" -> "font/ttf" to font(R.font.literata); "literata-italic.ttf" -> "font/ttf" to font(R.font.literata_italic)
        else -> null
    }
    private fun asset(name: String) = core.context.assets.open("desk/$name").use { it.readBytes() }
    private fun font(id: Int) = core.context.resources.openRawResource(id).use { it.readBytes() }

    companion object { /** The browser asks every few seconds. A tab in the background asks once a minute. When it is silent longer, it was closed. */ const val QUIET = 80_000L }
}
