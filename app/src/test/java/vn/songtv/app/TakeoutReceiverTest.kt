package vn.songtv.app

import org.junit.Assert.assertTrue
import org.junit.Test
import vn.songtv.app.net.TakeoutReceiver
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Opt-in (TAKEOUT_ZIP=…): sends a real Takeout zip to the receiver like the phone page does. */
class TakeoutReceiverTest {
    @Test fun phoneUploadIsImported() {
        val zip = System.getenv("TAKEOUT_ZIP")?.let(::File) ?: return
        val dir = kotlin.io.path.createTempDirectory().toFile()
        TakeoutReceiver.importer = { f -> val r = vn.aio.provider.youtube.Takeout.read(f); "Đã nhập ${r.history.size} mục, ${r.library.size} bài thư viện, ${r.subscriptions.size} kênh" }
        TakeoutReceiver.hostForTest = "127.0.0.1"
        TakeoutReceiver.start(dir)
        val st = TakeoutReceiver.state.value
        val url = (st as? TakeoutReceiver.State.Waiting)?.url ?: error("receiver not waiting: $st")
        val page = (URL(url).openConnection() as HttpURLConnection).inputStream.readBytes().toString(Charsets.UTF_8)
        assertTrue(page.contains("Gửi tới TV"))
        val c = URL(url).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.doOutput = true; c.setFixedLengthStreamingMode(zip.length()); c.readTimeout = 120_000
        zip.inputStream().use { it.copyTo(c.outputStream) }
        val reply = c.inputStream.readBytes().toString(Charsets.UTF_8)
        println("PHONE SEES: $reply  | TV STATE: ${TakeoutReceiver.state.value}")
        assertTrue(reply.startsWith("Đã nhập"))
        assertTrue(TakeoutReceiver.state.value is TakeoutReceiver.State.Done)
        TakeoutReceiver.stop()
    }
}
