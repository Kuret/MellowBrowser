package app.mellowbrowser.android

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.net.InetAddress
import java.net.ServerSocket
import java.net.SocketException
import kotlin.concurrent.thread
import org.junit.*
import org.junit.Assert.*
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoSession.PromptDelegate.PopupPrompt

/** Private HTTP fixture. Never sends a cookie or a request off the managed device. */
@RunWith(AndroidJUnit4::class)
class ContainerTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun serve(server: ServerSocket) = thread(name = "container-fixture", isDaemon = true) {
        while (!server.isClosed) {
            val client = try { server.accept() } catch (_: SocketException) { return@thread }
            client.use {
                it.soTimeout = 4000
                runCatching {
                    val request = it.getInputStream().bufferedReader()
                    val path = request.readLine().split(" ")[1]
                    while (!request.readLine().isNullOrEmpty()) { /* drain headers */ }
                    val html = if (path == "/first") {
                        """
                        <title>Parent</title>
                        <link rel="icon" href="data:image/svg+xml,%3Csvg xmlns='http://www.w3.org/2000/svg' width='24' height='24'%3E%3Ccircle cx='12' cy='12' r='8' fill='red'/%3E%3C/svg%3E">
                        <script>
                        document.cookie = 'sample=here;path=/;SameSite=Lax';
                        setTimeout(() => window.open('/second', '_blank'), 700);
                        </script>
                        """
                    } else {
                        """<script>document.title = document.cookie.includes('sample=here') ? 'Same jar' : 'Isolated'</script>"""
                    }
                    val body = html.toByteArray()
                    val headers = "HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\n" +
                        "Connection: close\r\nContent-Length: ${body.size}\r\n\r\n"
                    it.getOutputStream().apply { write(headers.toByteArray()); write(body); flush() }
                }
            }
        }
    }

    @Test fun popupsInheritCookiesAndOtherSpacesStayIsolated() {
        val model = ui.activity.model
        ui.waitUntil(20_000) { model.ready && model.pool.protection.applied == true }
        val original = model.sidebar
        ServerSocket(0, 6, InetAddress.getByName("127.0.0.1")).use { server ->
            serve(server)
            val host = "127.0.0.1:${server.localPort}"
            try {
                ui.runOnIdle {
                    model.change(original.createSpace("First", null, "builtin-1").open("http://$host/first"))
                }
                ui.waitUntil(20_000) {
                    model.pool.prompts.current is PopupPrompt || model.pool.active?.page?.title == "Same jar" ||
                        model.pool.active?.failed == true
                }
                assertFalse("Fixture did not load", model.pool.active!!.failed)
                if (model.pool.prompts.current is PopupPrompt) ui.onNodeWithText("Allow").performClick()
                ui.waitUntil(10_000) { model.pool.active?.page?.title == "Same jar" }
                ui.runOnIdle {
                    assertEquals(2, model.sidebar.normal.size)
                    assertEquals("builtin-1", model.pool.active!!.container)
                    assertNotNull("No in-page icon", model.profile.icons[host])
                    model.change(model.sidebar.createSpace("Second", null, "builtin-2").open("http://$host/second"))
                }
                ui.waitUntil(10_000) { model.pool.active?.page?.title == "Isolated" }
            } finally {
                ui.runOnIdle {
                    model.dismiss()
                    model.change(original)
                    model.forget()
                }
            }
        }
    }
}
