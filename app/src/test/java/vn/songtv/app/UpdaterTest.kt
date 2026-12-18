package vn.songtv.app

import org.junit.Assert.assertEquals
import org.junit.Test
import vn.songtv.app.data.Updater

class UpdaterTest {
    @Test fun parsesManifest() {
        val r = Updater.parse("""{"versionCode":11,"versionName":"1.8.0","notes":"Sửa lỗi","apk":"AIO-TV.apk","sha256":"ABCDEF","size":5000000}""")
        assertEquals(11, r.versionCode); assertEquals("abcdef", r.sha256); assertEquals("AIO-TV.apk", r.apk)
    }
}
