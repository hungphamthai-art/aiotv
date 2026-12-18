package vn.aio.provider.subsonic

import org.junit.Assert.assertEquals
import org.junit.Test

class SubsonicTest {
    /** Example from the Subsonic API documentation: md5("sesame" + "c19b2d") = 26719a1196d2a940705a59634eb18eab */
    @Test fun tokenMatchesSubsonicSpec() {
        assertEquals("26719a1196d2a940705a59634eb18eab", SubsonicProvider.md5("sesamec19b2d"))
    }

    @Test fun serverAddress() {
        assertEquals("http://nas:4533", SubsonicProvider.normalizeServer("nas:4533/"))
    }
}
