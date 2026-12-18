package vn.songtv.app.player

import vn.aio.core.designsystem.*
import androidx.media3.common.PlaybackException
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** Turns technical errors into short Vietnamese messages for the viewer (P0). */
object Errors {
    fun describe(e: Throwable): String {
        vn.aio.provider.youtube.YouTubeErrors.describe(e)?.let { return it }
        var t: Throwable? = e
        while (t != null) {
            when (t) {
                is UnknownHostException -> return "Không có kết nối mạng."
                is SocketTimeoutException -> return "Mạng quá chậm, hết thời gian chờ."
                is PlaybackException -> return when (t.errorCode) {
                    PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED,
                    PlaybackException.ERROR_CODE_FAILED_RUNTIME_CHECK -> "Trình phát gặp lỗi nội bộ với nguồn này. Thử lại hoặc chọn nguồn/chất lượng khác."
                PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT -> "Mất kết nối khi đang phát."
                    PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS -> "Máy chủ từ chối luồng phát (mã HTTP)."
                    PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
                    PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                    PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES ->
                        "Thiết bị không giải mã được định dạng này. Thử giảm chất lượng."
                    PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED -> "Không mở được âm thanh."
                    else -> "Lỗi phát (${t.errorCodeName})."
                }
                is IOException -> return "Lỗi mạng: không tải được dữ liệu."
            }
            t = t.cause
        }
        return "Không phát được: ${e.message ?: e.javaClass.simpleName}"
    }
}
