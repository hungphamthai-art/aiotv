package vn.aio.core.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec

class StorageTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun store() = JsonFileStore(tmp.root)

    @Test fun writeKeepsBackupAndReadFallsBackWhenCorrupted() {
        val s = store()
        s.write("a.json", "[1]")
        s.write("a.json", "[1,2]")
        assertEquals("[1]", s.file("a.json.bak").readText())
        s.file("a.json").writeText("{broken") // simulate corruption
        val v = s.read("a.json") { org.json.JSONArray(it).length() }
        assertEquals(1, v) // recovered from backup
    }

    @Test fun asyncWritesLandInOrder() {
        val s = store()
        repeat(50) { s.writeAsync("n.json", "[$it]") }
        s.flush()
        assertEquals("[49]", s.file("n.json").readText())
        assertFalse(s.file("n.json.tmp").exists())
    }

    @Test fun legacyDataIsVersion1AndMigrates() {
        val s = store()
        s.write("history.json", "[1,1,2]")
        val m = Migrator(s, 2, listOf(Migration(1, "dedupe") { st ->
            val a = org.json.JSONArray(st.file("history.json").readText())
            val set = (0 until a.length()).map { a.getInt(it) }.distinct()
            st.write("history.json", org.json.JSONArray(set).toString())
        }))
        assertEquals(1, m.currentVersion())
        val r = m.migrate()
        assertEquals(2, r.to); assertFalse(r.rolledBack)
        assertEquals("[1,2]", s.file("history.json").readText())
        assertEquals(2, m.currentVersion())
        assertTrue(s.file("backup-v1/history.json").exists())
        // second run is a no-op
        assertTrue(m.migrate().applied.isEmpty())
    }

    @Test fun failedMigrationRollsBack() {
        val s = store()
        s.write("favorites.json", "[\"keep me\"]")
        val m = Migrator(s, 3, listOf(
            Migration(1, "ok") { it.write("favorites.json", "[\"changed\"]") },
            Migration(2, "boom") { error("disk full") },
        ))
        val r = m.migrate()
        assertTrue(r.rolledBack)
        assertEquals("[\"keep me\"]", s.file("favorites.json").readText())
        assertEquals(1, m.currentVersion())
    }

    @Test fun freshInstallStartsAtTarget() {
        val m = Migrator(store(), 2, emptyList())
        assertEquals(0, m.currentVersion())
        m.migrate()
        assertEquals(2, m.currentVersion())
    }

    /** Same AES-GCM scheme as KeystoreCrypto, with an in-memory key (no Keystore on the JVM). */
    private class TestCrypto : Crypto {
        private val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        override fun encrypt(plain: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/GCM/NoPadding"); c.init(Cipher.ENCRYPT_MODE, key)
            return c.iv + c.doFinal(plain)
        }
        override fun decrypt(data: ByteArray): ByteArray {
            val c = Cipher.getInstance("AES/GCM/NoPadding")
            c.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, data, 0, 12))
            return c.doFinal(data, 12, data.size - 12)
        }
    }

    private class MapBacking : SecureStore.Backing {
        val m = HashMap<String, String>()
        override fun get(key: String) = m[key]
        override fun put(key: String, value: String?) { if (value == null) m.remove(key) else m[key] = value }
        override fun keys() = m.keys.toSet()
    }

    @Test fun secureStoreNeverWritesPlaintext() {
        val b = MapBacking()
        val s = SecureStore(b, TestCrypto())
        s.put("stremio.token", "secret-token-123")
        assertNotEquals("secret-token-123", b.m["stremio.token"])
        assertFalse(b.m["stremio.token"]!!.contains("secret"))
        assertEquals("secret-token-123", s.get("stremio.token"))
        s.remove("stremio.")
        assertNull(s.get("stremio.token"))
    }

    @Test fun secureStoreReturnsNullWhenKeyChanged() {
        val b = MapBacking()
        SecureStore(b, TestCrypto()).put("t", "x")
        assertNull(SecureStore(b, TestCrypto()).get("t")) // different key cannot decrypt
    }
}
