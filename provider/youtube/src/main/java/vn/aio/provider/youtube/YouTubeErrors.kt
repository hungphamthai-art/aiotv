package vn.aio.provider.youtube

import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.exceptions.SignInConfirmNotBotException
import org.schabi.newpipe.extractor.exceptions.YoutubeMusicPremiumContentException

/** YouTube-specific failures in Vietnamese; null when the error is not a YouTube one. */
object YouTubeErrors {
    fun describe(e: Throwable): String? {
        var t: Throwable? = e
        while (t != null) {
            when (t) {
                is AgeRestrictedContentException -> return "Video giới hạn độ tuổi, cần đăng nhập để xem."
                is GeographicRestrictionException -> return "Nội dung này không xem được ở khu vực của bạn."
                is PaidContentException, is YoutubeMusicPremiumContentException -> return "Nội dung trả phí hoặc chỉ dành cho Premium."
                is PrivateContentException -> return "Video riêng tư."
                is SignInConfirmNotBotException, is ReCaptchaException -> return "YouTube đang yêu cầu xác minh. Thử lại sau ít phút."
                is ContentNotAvailableException -> return "Nội dung không còn hoặc không phát được."
            }
            t = t.cause
        }
        return null
    }
}
