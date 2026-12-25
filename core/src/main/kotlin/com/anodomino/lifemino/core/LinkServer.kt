package com.anodomino.lifemino.core

import java.io.*
import java.net.*
import java.util.concurrent.*
import kotlinx.serialization.json.*

/** A very small web server: it hands out the files of one page, and passes locked messages to the [desk]. Nothing else can be asked for. */
class LinkServer(private val desk: LinkDesk, private val allowed: (InetAddress) -> Boolean, private val file: (String) -> Pair<String, ByteArray>?) {
    private var socket: ServerSocket? = null
    private var workers: ExecutorService? = null
    private val open: MutableSet<Socket> = ConcurrentHashMap.newKeySet()

    /** Gives the number of the door it listens at. The usual one is easy to type; if it is taken, the next is used. */
    @Synchronized fun start(ports: Iterable<Int> = PORTS): Int {
        socket?.let { return it.localPort }
        val door = ports.firstNotNullOfOrNull { port -> val s = ServerSocket(); try { s.reuseAddress = true; s.bind(InetSocketAddress(port), 16); s } catch (_: IOException) { s.close(); null } } ?: throw InputProblem("Lifemino could not open the connection. Please try again.")
        val pool = ThreadPoolExecutor(2, 8, 10, TimeUnit.SECONDS, ArrayBlockingQueue(16)) { Thread(it, "link").apply { isDaemon = true } }
        socket = door; workers = pool
        Thread({ while (!door.isClosed) { val client = try { door.accept() } catch (_: IOException) { break }
            open += client
            try { pool.execute { serve(client) } } catch (_: RejectedExecutionException) { close(client) } } }, "link-door").apply { isDaemon = true }.start()
        return door.localPort
    }

    @Synchronized fun stop() { socket?.close(); socket = null; open.toList().forEach(::close); workers?.shutdown(); workers = null }

    private fun close(client: Socket) { open -= client; runCatching { client.close() } }

    private fun serve(client: Socket) { try {
        if (allowed(client.localAddress)) { client.soTimeout = 20_000; answer(client.getInputStream().buffered(), client.getOutputStream().buffered()) }
    } catch (_: IOException) { } catch (_: RuntimeException) { } finally { close(client) } }

    private fun answer(input: InputStream, output: OutputStream) {
        val first = line(input).split(' ')
        if (first.size != 3) return reply(output, 400)
        val headers = HashMap<String, String>()
        while (true) { val l = line(input); if (l.isEmpty()) break; if (headers.size > 60) return reply(output, 400); headers[l.substringBefore(':').trim().lowercase()] = l.substringAfter(':', "").trim() }
        // Only a plain address may be used. This stops a website that points its own name at this phone.
        if (!ADDRESS.matches(headers["host"].orEmpty())) return reply(output, 403)
        val path = first[1].substringBefore('?')
        if (first[0] == "GET") {
            if (path == "/hello") return reply(output, 200, JSON, desk.hello().toString().encodeToByteArray())
            val (type, data) = file(if (path == "/") "index.html" else path.drop(1)) ?: return reply(output, 404)
            return reply(output, 200, type, data)
        }
        if (first[0] != "POST" || path != "/join" && path != "/call") return reply(output, 404)
        val size = headers["content-length"]?.toIntOrNull() ?: return reply(output, 400)
        if (size !in 1..(if (path == "/join") 1000 else LIMIT)) return reply(output, 413)
        val body = ByteArray(size).also { DataInputStream(input).readFully(it) }
        val result = try { Json.parseToJsonElement(body.decodeToString()).jsonObject.let { if (path == "/join") desk.join(it) else desk.call(it) } } catch (_: IllegalArgumentException) { null } catch (_: NoSuchElementException) { null }
        if (result == null) reply(output, 403) else reply(output, 200, JSON, result.toString().encodeToByteArray())
    }

    private fun line(input: InputStream): String {
        val text = StringBuilder()
        while (true) { val c = input.read(); if (c < 0) throw EOFException(); if (c == '\n'.code) return text.toString().trimEnd('\r'); text.append(c.toChar()); if (text.length > 8000) throw IOException("too long") }
    }

    private fun reply(output: OutputStream, status: Int, type: String = "text/plain", data: ByteArray = ByteArray(0)) {
        val word = mapOf(200 to "OK", 400 to "Bad Request", 403 to "Forbidden", 404 to "Not Found", 413 to "Content Too Large")[status]
        output.write(("HTTP/1.1 $status $word\r\nContent-Type: $type\r\nContent-Length: ${data.size}\r\nConnection: close\r\nCache-Control: no-store\r\nX-Content-Type-Options: nosniff\r\nReferrer-Policy: no-referrer\r\n" +
            "Content-Security-Policy: default-src 'none'; script-src 'self'; style-src 'self'; font-src 'self'; img-src blob: data:; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'\r\n\r\n").encodeToByteArray())
        output.write(data); output.flush()
    }

    companion object {
        val PORTS = 8765..8775
        /** The largest message: one picture that the page has made smaller. */
        const val LIMIT = 12_000_000
        private const val JSON = "application/json"
        private val ADDRESS = Regex("""(\d{1,3}(\.\d{1,3}){3}|localhost)(:\d{1,5})?""")
    }
}
