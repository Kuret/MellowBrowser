package app.mellowbrowser.android

import java.io.Closeable
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import kotlin.concurrent.thread

/** Device-local fixture, kept independent of network connectivity and production services. */
internal class TestSite(
    private val redirect: (String) -> String? = { null },
    private val inspect: (String, List<String>) -> Unit = { _, _ -> },
    private val mime: String = "text/html; charset=utf-8",
    private val binary: ((String) -> ByteArray)? = null,
    private val setCookie: (String) -> String? = { null },
    private val halfway: (() -> Unit)? = null,
    private val page: (String) -> String,
) : Closeable {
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
                            val headers = generateSequence { request.readLine() }.takeWhile { it.isNotEmpty() }.toList()
                            inspect(path, headers)
                            val target = redirect(path)
                            val body = if (target == null) binary?.invoke(path) ?: page(path).toByteArray() else byteArrayOf()
                            val status = if (target == null) "200 OK" else "302 Found\r\nLocation: $target"
                            val cookie = setCookie(path)?.let { "Set-Cookie: $it\r\n" }.orEmpty()
                            val head = "HTTP/1.1 $status\r\nContent-Type: $mime\r\n" + cookie +
                                "Cache-Control: no-store\r\nConnection: close\r\nContent-Length: ${body.size}\r\n\r\n"
                            it.getOutputStream().apply {
                                write(head.toByteArray())
                                val split = if (halfway == null) 0 else body.size / 2
                                if (halfway != null) {
                                    write(body, 0, split)
                                    flush()
                                    halfway.invoke()
                                }
                                write(body, split, body.size - split)
                                flush()
                            }
                        }
                    }
                }
            }
        }
    }

    override fun close() = server.close()
}
