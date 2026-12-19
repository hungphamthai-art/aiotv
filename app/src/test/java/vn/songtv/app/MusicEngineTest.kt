package vn.songtv.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import vn.aio.core.model.Item
import vn.aio.core.model.Kind
import vn.aio.core.model.LyricLine
import vn.songtv.app.music.Genre
import vn.songtv.app.music.LyricsTiming
import vn.songtv.app.music.MusicMood
import vn.songtv.app.music.Scenes
import vn.songtv.app.provider.lyrics.Lyrics

class MusicEngineTest {
    @Test
    fun estimatedWordTimesCoverTheLineInOrder() {
        val line = LyricLine(10_000, "Em đi qua phố đêm")
        val (w, estimated) = LyricsTiming.words(line, 14_000)
        assertTrue(estimated)
        assertEquals(5, w.size)
        assertEquals(10_000, w.first().t0)
        assertTrue(w.zipWithNext().all { (a, b) -> a.t1 <= b.t0 + 1 && a.t0 < b.t0 })
        assertTrue(w.last().t1 <= 14_000)
        assertEquals("phố", line.text.substring(w[3].c0, w[3].c1))
    }

    @Test
    fun exactWordTimesWhenTheLyricsHaveThem() {
        val lines = Lyrics.parse("[00:12.00]<00:12.00>Hello <00:12.50>dark<00:13.10>ness", "")
        assertNotNull(lines)
        val l = lines!!.first()
        assertEquals("Hello darkness", l.text)
        val (w, estimated) = LyricsTiming.words(l, 15_000)
        assertFalse(estimated)
        assertEquals(12_500, w[1].t0)
        assertEquals("dark", l.text.substring(w[1].c0, w[1].c1))
    }

    @Test
    fun plainLrcStillParsesWithoutWords() {
        val l = Lyrics.parse("[00:01.00]Một\n[00:03.50]Hai", "")!!
        assertEquals(listOf(1000L, 3500L), l.map { it.timeMs })
        assertEquals(null, l.first().words)
    }

    @Test
    fun lineEndStopsAtTheNextLineOrANaturalLength() {
        val lines = listOf(LyricLine(0, "ngắn"), LyricLine(60_000, "sau đoạn nhạc dạo"))
        assertEquals(1_800, LyricsTiming.lineEnd(lines, 0)) // long gap: not stretched over the solo
    }

    @Test
    fun genreFromTheSongsOwnWords() {
        assertEquals(Genre.LOFI, MusicMood.genreOf(Item("u", "Mưa Đêm (Lofi Chill)", "x", kind = Kind.SONG)))
        assertEquals(Genre.EDM, MusicMood.genreOf(Item("u", "Ai Chung Tình Được Mãi (Remix)", "y", kind = Kind.SONG)))
        assertEquals(null, MusicMood.genreOf(Item("u", "Nơi này có anh", "Sơn Tùng", kind = Kind.SONG)))
        // Whole words only: "Lost" is not "ost", "Rockstar" is not rock.
        assertEquals(null, MusicMood.genreOf(Item("u", "Lost Stars", "Adam Levine", kind = Kind.SONG)))
        assertEquals(null, MusicMood.genreOf(Item("u", "Rockstar", "Post Malone", kind = Kind.SONG)))
        assertEquals(Genre.AMBIENT, MusicMood.genreOf(Item("u", "Hạ Còn Vương Nắng (OST)", "x", kind = Kind.SONG)))
        assertEquals(Genre.CITYPOP, MusicMood.genreOf(Item("u", "Plastic Love (City Pop)", "Mariya Takeuchi", kind = Kind.SONG)))
    }

    /** Every scene is a complete GLSL ES 1.00 program body, with ids unique. */
    @Test
    fun scenesAreWellFormed() {
        assertEquals(Scenes.ALL.size, Scenes.ALL.map { it.id }.toSet().size)
        assertTrue(Scenes.ALL.size >= 25)
        for (s in Scenes.ALL) {
            assertTrue(s.id, s.glsl.contains("vec3 scene(vec2 uv, vec2 p)"))
            assertEquals(s.id, s.glsl.count { it == '{' }, s.glsl.count { it == '}' })
            assertEquals(s.id, s.glsl.count { it == '(' }, s.glsl.count { it == ')' })
        }
    }

    /** GLSL ES leaves smoothstep(a, b, x) undefined for a ≥ b: no literal reversed edges anywhere. */
    @Test
    fun noReversedSmoothstepEdges() {
        val re = Regex("smoothstep\\(\\s*(-?[0-9.]+)\\s*,\\s*(-?[0-9.]+)\\s*,")
        val all = Scenes.HEADER + Scenes.MAIN + Scenes.ALL.joinToString("\n") { it.glsl }
        re.findAll(all).forEach { m ->
            val (a, b) = m.destructured
            assertTrue("reversed: ${m.value}", a.toFloat() < b.toFloat())
        }
    }

    /** GLSL ES 1.00 has no implicit int→float: no bare integer literals as float operands in common spots. */
    @Test
    fun noIntegerLiteralsInFloatMath() {
        val all = Scenes.HEADER + Scenes.MAIN + Scenes.ALL.joinToString("\n") { it.glsl }
        val code = all.lines().filterNot { it.trimStart().startsWith("#") }.joinToString("\n")
        // e.g. "x * 2" or "(1 -" — integers next to arithmetic (loop counters use "int i = 0; i < 4; i++").
        val bad = Regex("[*/+-]\\s*(?<![.\\d])\\b\\d+\\b(?![.\\d])|(?<![.\\d\\w])\\d+\\b(?![.\\d])\\s*[*/]").findAll(code)
            .filterNot { m -> code.substring(maxOf(0, m.range.first - 20), m.range.first).contains("for (int") }
            .map { it.value }.toList()
        assertTrue("integer literals in float math: $bad", bad.isEmpty())
    }
}
