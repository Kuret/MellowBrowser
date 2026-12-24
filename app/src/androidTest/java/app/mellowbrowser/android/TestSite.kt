package app.mellowbrowser.android

import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import kotlin.concurrent.thread

/** Device-local fixture, kept independent of network connectivity and production services. */
internal class TestSite(private val page: (String) -> String) : Closeable {
    private val server = ServerSocket(0, 20, InetAddress.getByName("127.0.0.1"))
    val origin = "http://127.0.0.1:${server.localPort}"

    init {
        thread(name = "test-site", isDaemon = true) {
            while (!server.isClosed) {
                val client = try { server.accept() } catch (_: SocketException) { return@thread }
                thread(isDaemon = true) {
                    client.use {
                        it.soTimeout = 4000
                        runCatching {
                            val request = it.getInputStream().bufferedReader()
                            val path = request.readLine().split(" ")[1]
                            while (!request.readLine().isNullOrEmpty()) { /* drain headers */ }
                            val body = page(path).toByteArray()
                            val head = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                                "Cache-Control: no-store\r\nConnection: close\r\nContent-Length: ${body.size}\r\n\r\n"
                            it.getOutputStream().apply { write(head.toByteArray()); write(body); flush() }
                        }
                    }
                }
            }
        }
    }

    override fun close() = server.close()
}
