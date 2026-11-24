package hires.vppdangngoan.vthiresaudio.playback.mediaservice

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import javax.net.ServerSocketFactory
import javax.net.ssl.SSLContext
import kotlin.concurrent.thread

/**
 * A tiny HTTP/1.1 server for tests, on a loopback port, optionally over TLS. It answers one request per
 * connection (`Connection: close`). The Android unit-test classpath has no JDK HttpServer, so this
 * is built from plain sockets.
 */
internal class TestHttpServer(sslContext: SSLContext? = null, private val handler: (Request) -> Response) : AutoCloseable {
    class Request(val method: String, val path: String, val headers: Map<String, String>)
    class Response(val status: Int, val body: ByteArray = ByteArray(0), val headers: Map<String, String> = emptyMap())

    private val server: ServerSocket = (sslContext?.serverSocketFactory ?: ServerSocketFactory.getDefault())
        .createServerSocket(0, 50, InetAddress.getLoopbackAddress())

    val port: Int get() = server.localPort

    init {
        thread(isDaemon = true, name = "test-http-accept") {
            while (!server.isClosed) {
                val socket = try { server.accept() } catch (_: IOException) { break }
                thread(isDaemon = true, name = "test-http-serve") { serve(socket) }
            }
        }
    }

    private fun serve(socket: Socket) {
        socket.use {
            try {
                socket.soTimeout = 10_000
                val input = socket.getInputStream()
                val requestLine = readLine(input) ?: return
                val parts = requestLine.split(' ')
                val headers = HashMap<String, String>()
                while (true) {
                    val line = readLine(input) ?: return
                    if (line.isEmpty()) break
                    val colon = line.indexOf(':')
                    if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
                }
                val response = handler(Request(parts[0], parts.getOrElse(1) { "/" }, headers))
                val head = StringBuilder("HTTP/1.1 ${response.status} ${reason(response.status)}\r\n")
                head.append("Content-Length: ${response.body.size}\r\nConnection: close\r\n")
                response.headers.forEach { (name, value) -> head.append("$name: $value\r\n") }
                head.append("\r\n")
                val out = socket.getOutputStream()
                out.write(head.toString().toByteArray(Charsets.ISO_8859_1))
                out.write(response.body)
                out.flush()
            } catch (_: IOException) {
                // A client that aborts the handshake on purpose (certificate tests) ends up here.
            }
        }
    }

    private fun readLine(input: InputStream): String? {
        val line = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (line.size() == 0) null else line.toString(Charsets.ISO_8859_1.name())
            if (b == '\n'.code) return line.toString(Charsets.ISO_8859_1.name()).trimEnd('\r')
            line.write(b)
        }
    }

    private fun reason(status: Int) = when (status) {
        200 -> "OK"; 206 -> "Partial Content"; 301 -> "Moved Permanently"; 302 -> "Found"; 404 -> "Not Found"; 416 -> "Range Not Satisfiable"
        else -> "Status"
    }

    override fun close() { runCatching { server.close() } }
}
