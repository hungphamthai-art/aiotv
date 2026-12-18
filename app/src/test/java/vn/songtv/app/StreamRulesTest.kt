package vn.songtv.app

import vn.aio.core.designsystem.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import vn.songtv.app.player.StreamRules
import vn.songtv.app.player.StreamRules.AudioCand
import vn.songtv.app.player.StreamRules.VideoCand

class StreamRulesTest {
    private val v = listOf(
        VideoCand(0, "avc1.640028", 1920, 1080, 30, 4_000_000),
        VideoCand(1, "vp09.00.40.08", 1920, 1080, 30, 2_500_000),
        VideoCand(2, "vp09.00.51.08", 3840, 2160, 60, 18_000_000),
        VideoCand(3, "av01.0.12M.08", 3840, 2160, 60, 12_000_000),
        VideoCand(4, "vp09.02.51.10", 3840, 2160, 60, 20_000_000),
        VideoCand(5, "avc1.4d401f", 1280, 720, 60, 2_000_000),
    )

    @Test
    fun picksMostEfficientCodecAtSameResolution() {
        val all = { _: String, _: Int, _: Int, _: Int -> true }
        val pick = StreamRules.pickVideo(v, 2160, all) { _, _ -> false }
        assertEquals(3, pick!!.key) // AV1 4K60 beats VP9 4K60; HDR VP9 excluded
    }

    @Test
    fun neverPicksWhatTheDecoderCannotHandle() {
        // A box whose VP9 decoder stops at 1080p and has no AV1
        val box = { mime: String, _: Int, h: Int, _: Int ->
            when (mime) {
                "video/x-vnd.on2.vp9" -> h <= 1080
                "video/avc" -> h <= 1080
                else -> false
            }
        }
        val pick = StreamRules.pickVideo(v, 2160, box) { _, _ -> false }
        assertEquals(1, pick!!.key) // VP9 1080p, not the 4K stream
    }

    @Test
    fun respectsQualityLimit() {
        val all = { _: String, _: Int, _: Int, _: Int -> true }
        assertEquals(5, StreamRules.pickVideo(v, 720, all) { _, _ -> false }!!.key)
    }

    @Test
    fun hdrOnlyWhenAllowed() {
        val all = { _: String, _: Int, _: Int, _: Int -> true }
        val pick = StreamRules.pickVideo(v, 2160, all) { mime, _ -> mime == "video/x-vnd.on2.vp9" }
        assertEquals(4, pick!!.key) // on an HDR-capable TV the HDR stream wins at equal resolution/fps
    }

    @Test
    fun nothingDecodableReturnsNull() {
        assertNull(StreamRules.pickVideo(v, 2160, { _, _, _, _ -> false }) { _, _ -> false })
    }

    @Test
    fun preferredLanguageFirstThenOriginal() {
        val a = listOf(
            AudioCand(0, "es.1", false, "es", 128_000),
            AudioCand(1, "en.4", true, "en", 128_000),
            AudioCand(2, "en.4", true, "en", 160_000),
            AudioCand(3, "vi.1", false, "vi", 128_000),
        )
        // Vietnamese dub first (default preference), then the original track
        assertEquals(listOf(3, 2, 0), StreamRules.pickAudioTracks(a, "vi").map { it.key })
        // "Bản gốc" setting: no preferred language → original first
        assertEquals(2, StreamRules.pickAudioTracks(a, "").first().key)
    }
}
