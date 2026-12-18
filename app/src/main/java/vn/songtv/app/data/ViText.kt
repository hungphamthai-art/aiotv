package vn.songtv.app.data

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.nl.translate.TranslateLanguage
import com.google.mlkit.nl.translate.Translation
import com.google.mlkit.nl.translate.Translator
import com.google.mlkit.nl.translate.TranslatorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/**
 * Synopses in Vietnamese: catalogs (Cinemeta) only have English, so English text is translated on
 * the TV with Google ML Kit (free, offline once its ~30 MB English→Vietnamese model is downloaded).
 * Results are kept on disk, so a synopsis is translated only once. Until the model is ready, or if
 * translating fails, the original text is shown — never an empty space.
 */
object ViText {
    private var dir: File? = null
    private val mem = LinkedHashMap<String, String>(512, 0.75f, true)
    private val lock = Mutex()
    private var translator: Translator? = null
    @Volatile private var ready = false
    @Volatile private var failed = false

    @Volatile private var appCtx: Context? = null

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
        dir = File(ctx.filesDir, "vi_text").apply { mkdirs() }; load()
        // ML Kit normally starts itself from its manifest provider; make sure, and never crash.
        runCatching { com.google.mlkit.common.sdkinternal.MlKitContext.initializeIfNeeded(ctx.applicationContext) }
    }

    private fun file() = dir?.let { File(it, "cache.json") }

    private fun load() = runCatching {
        val f = file() ?: return@runCatching
        if (!f.exists()) return@runCatching
        val o = JSONObject(f.readText())
        o.keys().forEach { k -> mem[k] = o.getString(k) }
    }

    private fun save() = runCatching {
        val o = JSONObject()
        synchronized(mem) { mem.entries.toList() }.takeLast(4000).forEach { (k, v) -> o.put(k, v) }
        file()?.writeText(o.toString())
    }

    // Written at most once every few seconds (rewriting the whole cache after every title made
    // scrolling stutter while a screenful of titles was being translated).
    @Volatile private var saveQueued = false
    private fun saveSoon() {
        if (saveQueued) return
        saveQueued = true
        Thread { runCatching { Thread.sleep(5000) }; saveQueued = false; save() }.apply { priority = Thread.MIN_PRIORITY }.start()
    }

    private val viChars = Regex("[ăâđêôơưạảấầẩẫậắằẳẵặẹẻẽếềểễệỉịọỏốồổỗộớờởỡợụủứừửữựỳỵỷỹ]", RegexOption.IGNORE_CASE)

    private val enWords = setOf("the", "a", "an", "of", "to", "in", "is", "and", "my", "you", "how", "why", "what", "with", "for", "after",
        "days", "this", "i", "we", "your", "vs", "best", "most", "new", "when", "who", "will", "can", "on", "at", "from", "first", "ever")

    /** Mostly plain Latin letters and a few common English words: an English title. */
    fun looksEnglish(t: String): Boolean {
        val letters = t.filter { it.isLetter() }
        if (letters.length < 6) return false
        val ascii = letters.count { it in 'a'..'z' || it in 'A'..'Z' }
        if (ascii < letters.length * 0.97) return false
        val words = t.lowercase().split(Regex("[^a-z']+")).filter { it.isNotEmpty() }
        return words.count { it in enWords } >= 1 && words.size >= 3
    }

    /** Already Vietnamese (or not really text): leave it alone. */
    fun looksVietnamese(t: String) = viChars.findAll(t).take(3).count() >= 3

    /** Cached translation, if this text was translated before (no work). */
    fun cached(text: String?): String? = text?.let { synchronized(mem) { mem[it.trim()] } }

    // A failure here (e.g. ML Kit not started yet) only skips this translation; the next one retries.
    private suspend fun client(): Translator? = runCatching {
        appCtx?.let { com.google.mlkit.common.sdkinternal.MlKitContext.initializeIfNeeded(it) }
        clientOrThrow()
    }.getOrElse { translator = null; null }

    private suspend fun clientOrThrow(): Translator? {
        if (failed) return null
        translator?.let { if (ready) return it }
        val t = translator ?: Translation.getClient(
            TranslatorOptions.Builder().setSourceLanguage(TranslateLanguage.ENGLISH).setTargetLanguage(TranslateLanguage.VIETNAMESE).build()
        ).also { translator = it }
        val ok = suspendCoroutine<Boolean> { c ->
            t.downloadModelIfNeeded(DownloadConditions.Builder().build())
                .addOnSuccessListener { c.resume(true) }.addOnFailureListener { c.resume(false) }
        }
        ready = ok
        if (!ok) failed = true
        return if (ok) t else null
    }

    /** [text] in Vietnamese (translated once, then from the cache); the original on any problem. */
    suspend fun vi(text: String?): String? {
        if (text.isNullOrBlank() || !Prefs.translateVi) return text
        val key = text.trim()
        cached(key)?.let { return it }
        if (looksVietnamese(key)) return text
        return lock.withLock {
            cached(key)?.let { return@withLock it }
            val t = client() ?: return@withLock text
            val out = runCatching {
                suspendCoroutine<String?> { c ->
                    t.translate(key).addOnSuccessListener { c.resume(it) }.addOnFailureListener { c.resume(null) }
                }
            }.getOrNull()
            if (out.isNullOrBlank()) text
            else {
                synchronized(mem) { mem[key] = out }
                saveSoon()
                out
            }
        }
    }
}

/** Video titles: only those clearly in English are translated (others stay as written). */
@Composable
fun rememberViTitle(text: String?): State<String?> = produceState(ViText.cached(text) ?: text, text) {
    value = if (text != null && ViText.looksEnglish(text)) {
        try { ViText.vi(text) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { text }
    } else text
}

/** Shows [text] at once (or its cached Vietnamese), then switches to the Vietnamese when ready. */
@Composable
fun rememberVi(text: String?): State<String?> = produceState(ViText.cached(text) ?: text, text) {
    value = try { ViText.vi(text) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Throwable) { text }
}
