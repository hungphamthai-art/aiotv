package vn.aio.core.model

/** Genre names from catalogs (English) → Vietnamese, for every place that shows genres. */
object GenreVi {
    private val map = mapOf(
        "action" to "Hành động", "adventure" to "Phiêu lưu", "animation" to "Hoạt hình", "anime" to "Anime",
        "biography" to "Tiểu sử", "comedy" to "Hài", "crime" to "Hình sự", "documentary" to "Tài liệu",
        "drama" to "Chính kịch", "family" to "Gia đình", "fantasy" to "Giả tưởng", "film-noir" to "Phim đen",
        "game-show" to "Game show", "history" to "Lịch sử", "horror" to "Kinh dị", "music" to "Âm nhạc",
        "musical" to "Nhạc kịch", "mystery" to "Bí ẩn", "news" to "Tin tức", "reality-tv" to "Truyền hình thực tế",
        "reality" to "Truyền hình thực tế", "romance" to "Tình cảm", "sci-fi" to "Khoa học viễn tưởng",
        "science fiction" to "Khoa học viễn tưởng", "sci-fi & fantasy" to "Viễn tưởng & giả tưởng", "short" to "Phim ngắn",
        "sport" to "Thể thao", "talk-show" to "Talk show", "thriller" to "Giật gân", "war" to "Chiến tranh",
        "war & politics" to "Chiến tranh & chính trị", "western" to "Viễn Tây", "kids" to "Thiếu nhi", "soap" to "Truyền hình dài tập",
        "action & adventure" to "Hành động & phiêu lưu", "tv movie" to "Phim truyền hình", "superhero" to "Siêu anh hùng",
    )

    fun name(g: String): String = map[g.trim().lowercase()] ?: g.trim()

    /** "Crime, Drama" → "Hình sự, Chính kịch" */
    fun list(csv: String): String = csv.split(",").map { it.trim() }.filter { it.isNotEmpty() }.joinToString(", ") { name(it) }
}
