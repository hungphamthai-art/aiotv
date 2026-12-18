package vn.songtv.app.data

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import vn.songtv.app.BuildConfig
import vn.songtv.app.net.Net
import java.io.File
import java.security.MessageDigest

/**
 * In-app update from the project's public GitHub repository.
 *
 * The "update" branch holds `latest.json` and the newest signed APK. An update is installed only
 * if its SHA-256 matches latest.json, its package is vn.songtv.app, its version is newer AND it is
 * signed with the same certificate as the installed app (Android enforces that too). The system
 * installer always asks the viewer to confirm.
 */
object Updater {
    const val REPO = "hungphamthai-art/aiotv"
    private const val BASE = "https://raw.githubusercontent.com/$REPO/update"

    data class Release(val versionCode: Int, val versionName: String, val notes: String, val apk: String, val sha256: String, val size: Long)

    val available = MutableStateFlow<Release?>(null)
    val progress = MutableStateFlow<Float?>(null)
    val status = MutableStateFlow<String?>(null)

    fun parse(json: String): Release {
        val o = JSONObject(json)
        return Release(o.getInt("versionCode"), o.getString("versionName"), o.optString("notes"), o.getString("apk"), o.getString("sha256").lowercase(), o.optLong("size", -1))
    }

    /** Looks for a newer version (at most every 6 h unless [force]). Returns it, or null. */
    suspend fun check(force: Boolean = false): Release? = withContext(Dispatchers.IO) {
        if (!force && System.currentTimeMillis() - Prefs.lastUpdateCheck < 6 * 3600_000L) return@withContext available.value
        runCatching {
            val txt = Net.client.newCall(Request.Builder().url("$BASE/latest.json?t=${System.currentTimeMillis() / 60_000}").build()).execute().use {
                if (!it.isSuccessful) error("HTTP ${it.code}"); it.body.string()
            }
            Prefs.lastUpdateCheck = System.currentTimeMillis()
            parse(txt).takeIf { it.versionCode > BuildConfig.VERSION_CODE }.also { available.value = it }
        }.onFailure { if (force) status.value = "Không kiểm tra được bản mới: ${it.message}" }.getOrNull()
    }

    private fun certSha(info: PackageInfo?): Set<String> {
        if (info == null) return emptySet()
        val sigs = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners?.toList() ?: emptyList()
        else @Suppress("DEPRECATION") info.signatures?.toList() ?: emptyList()
        return sigs.map { MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString("") { b -> "%02x".format(b) } }.toSet()
    }

    @Suppress("DEPRECATION")
    private fun flags() = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES

    private fun download(url: String, r: Release, file: File) {
        Net.client.newCall(Request.Builder().url(url).build()).execute().use { resp ->
            if (!resp.isSuccessful) error("HTTP ${resp.code}")
            val total = resp.body.contentLength().takeIf { it > 0 } ?: r.size
            val md = MessageDigest.getInstance("SHA-256")
            resp.body.byteStream().use { input ->
                file.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024); var done = 0L
                    while (true) {
                        val n = input.read(buf); if (n < 0) break
                        out.write(buf, 0, n); md.update(buf, 0, n); done += n
                        if (total > 0) progress.value = done.toFloat() / total
                    }
                }
            }
            val sha = md.digest().joinToString("") { "%02x".format(it) }
            if (sha != r.sha256) error("Tệp tải về bị lỗi (SHA-256 không khớp).")
        }
    }

    /** Downloads, verifies and hands the APK to the system installer. */
    suspend fun install(activity: Activity, r: Release) {
        val pm = activity.packageManager
        if (Build.VERSION.SDK_INT >= 26 && !pm.canRequestPackageInstalls()) {
            status.value = "Cho phép \"Cài ứng dụng không rõ nguồn\" cho NEXORA (chỉ một lần), rồi bấm Cập nhật lại."
            activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")))
            return
        }
        val file = File(activity.cacheDir, "update/AIO-TV-${r.versionName}.apk")
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                file.parentFile?.mkdirs(); file.parentFile?.listFiles()?.forEach { it.delete() }
                status.value = "Đang tải bản ${r.versionName}…"; progress.value = 0f
                // The version in the address makes GitHub's cache serve this exact file (right after a
                // release it could still hand out the previous APK, which then failed the SHA check).
                // If that address fails, the same file through github.com.
                val urls = listOf("$BASE/${r.apk}?v=${r.versionCode}", "https://github.com/$REPO/raw/update/${r.apk}?v=${r.versionCode}")
                var lastErr: Throwable? = null
                val got = urls.any { url -> runCatching { download(url, r, file) }.onFailure { lastErr = it }.isSuccess }
                if (!got) throw lastErr ?: error("Không tải được")
                val archive = pm.getPackageArchiveInfo(file.path, flags()) ?: error("Tệp không phải APK hợp lệ.")
                if (archive.packageName != activity.packageName) error("Sai ứng dụng (${archive.packageName}).")
                @Suppress("DEPRECATION") val code = if (Build.VERSION.SDK_INT >= 28) archive.longVersionCode.toInt() else archive.versionCode
                if (code <= BuildConfig.VERSION_CODE) error("Bản tải về không mới hơn bản đang dùng.")
                val mine = certSha(pm.getPackageInfo(activity.packageName, flags()))
                val theirs = certSha(archive)
                if (mine.isEmpty() || theirs != mine) error("Chữ ký không khớp khoá của NEXORA — không cài.")
                true
            }.onFailure { status.value = "Cập nhật thất bại: ${it.message}"; file.delete() }.getOrDefault(false)
        }
        progress.value = null
        if (!ok) return
        status.value = "Đã tải và kiểm tra xong. Bấm Cài đặt trên màn hình hệ thống."
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", file)
        activity.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }

}
