# AIO TV — Kiến trúc (P2)

Trạng thái: P2 hoàn thành. P3–P10 đã triển khai ở bản 1.5.0, chờ kiểm thử trên TV.
Ngày: 18/12/2026 · Phiên bản: 1.5.0 (versionCode 8) · applicationId `vn.songtv.app` · cùng khóa ký với 1.0.0.

## 1. Sơ đồ module

```
:app  (UI Compose for TV theo 3 khu vực, player Media3, IPTV, LRCLib, video/nhạc trên TV)
  ├── :core:designsystem   token màu/chữ, logo (vector), MediaCard, Pill, TvTextField, Motion (chế độ hiệu năng)
  ├── :core:data           Media (repository thống nhất), Library, Accounts
  │     ├── :core:provider    MediaProvider, Section, SearchScope, AppError, AuthProvider
  │     │     └── :core:model  Item, Row, Paged, TitleDetails, Episode, StreamOption, SubtitleRef, Progress
  │     └── :core:storage     JsonFileStore, Migrator, SecureStore (Android Keystore)
  ├── :provider:youtube    YouTube + YouTube Music (NewPipe Extractor, PoToken)
  ├── :provider:cinemeta   metadata phim/series
  ├── :provider:stremio    tài khoản Stremio, add-on (catalog, meta, stream)
  ├── :provider:jellyfin   máy chủ Jellyfin
  ├── :provider:subsonic   Navidrome / Subsonic
  └── :provider:radio      Radio Browser
:benchmark  (Macrobenchmark: cold start, cuộn Home bằng D-pad)
```

Quy tắc phụ thuộc: `core:*` không biết `app` hay provider nào. UI chỉ gọi `Media`, `Library`, và
các màn hình cài đặt của từng provider (đăng nhập, add-on). Player gọi `YouTubeApi` cho YouTube,
còn mọi nguồn khác đi qua `Media.streams(item)` → `StreamOption` → phát trực tiếp.

## 2. Provider

| Provider | Năng lực | Đăng nhập | Item url |
|---|---|---|---|
| YouTube | catalog, search, gợi ý, kênh, playlist, live | chưa (theo dõi kênh cục bộ) | youtube.com/… |
| YouTube Music | catalog, search, album, nghệ sĩ, radio | chưa | music.youtube.com/… |
| Cinemeta | catalog, search, metadata (không có link phát) | không | `cinemeta:<type>:<imdb>[:s:e]` |
| Stremio | add-on catalog, search, meta, **stream** | email + mật khẩu một lần → authKey | `stremio:<addon>|<type>|<id>` |
| Jellyfin | thư viện, tiếp tục xem, search, phát trực tiếp | server + user + mật khẩu → token | `jellyfin:<type>:<id>[:s:e]` |
| Navidrome/Subsonic | album, bài hát, search, phát | server + user + mật khẩu → md5 token | `subsonic:album|song:<id>` |
| Radio Browser | đài VN, thế giới, theo thể loại | không | `radio:<stream url>` |
| IPTV (M3U) | kênh theo nhóm | không | `iptv:<stream url>` |
| Thiết bị này | video/nhạc trên TV, USB | quyền đọc media | `local:content://…` |
| LRCLib | lời bài hát | không | — |

## 3. Repository thống nhất (`Media`)

- `section(Section)`: gọi song song mọi provider, mỗi provider có timeout 20 s. Provider nào lỗi
  thì bị bỏ qua và lỗi được ghi vào `lastErrors` (hiện trong Chẩn đoán). Chỉ khi không còn hàng
  nào mới ném lỗi. Hàng được xếp theo thứ tự biên tập (Home kiểu Netflix) và ghép thêm hàng cục bộ
  (Tiếp tục xem, Danh sách của tôi).
- `search(query, scope)`, `searchPaged`, `suggestions`
- `details(item)`, `playlist(item)`, `channel(item)`, `lyrics(item)`: định tuyến theo `owner(item)`
- Mọi lỗi đổi sang `AppError` có câu tiếng Việt hiển thị được.

Player (P4) vẫn gọi trực tiếp `YouTubeApi.stream/mix/sponsorSegments`. Đây là phần tích hợp phát
của provider YouTube, không phải UI; Universal Player ở P4 sẽ thay bằng interface phát chung.

## 4. Lưu trữ cục bộ

Thư mục `files/library/` (giữ nguyên tên file từ Sóng 1.0.0):
`history, favorites, watchlist, playlists, channels, searches, progress` (.json) + `schema.json`.

- Ghi an toàn: `.tmp` → fsync → giữ bản trước làm `.bak` → rename. Đọc lỗi thì tự lấy `.bak`.
- Một luồng ghi nền, đúng thứ tự; đọc lần đầu ở luồng nền (`Library.ready`).
- Migration có phiên bản:
  - v1 = dữ liệu Sóng 1.0.0 → AIO TV 1.2.0 (chưa có `schema.json`).
  - v2 = thêm `watchlist.json` ("Danh sách của tôi"). Phim/series đã lưu vào "yêu thích" ở bản 1.2.0
    được chuyển sang watchlist. Bỏ mục trùng (cùng video qua link nhạc và link thường).
  - Trước khi nâng cấp, chép toàn bộ sang `backup-v<cũ>/`. Nếu một bước lỗi thì khôi phục và giữ
    phiên bản cũ (rollback). Kết quả hiện trong Chẩn đoán.
- Cài đặt (`Prefs`): SharedPreferences `settings`, giữ nguyên khóa.
- Tên enum lưu trong file (`Kind`) được giữ khỏi R8 (`proguard-rules.pro`).

## 5. Tài khoản và bảo mật

- Không có tài khoản AIO TV, không đồng bộ lên máy chủ nào.
- `SecureStore`: AES-256-GCM, khóa không xuất được nằm trong Android Keystore, giá trị lưu ở
  SharedPreferences `aio_secure` dạng mã hóa. Không lưu mật khẩu, chỉ lưu token.
- `Accounts`: mỗi provider một tiền tố khóa (`youtube.*`, `stremio.*`, `jellyfin.*`…) nên đăng nhập
  Google, quyền YouTube OAuth và phiên Stremio tách riêng, đăng xuất từng cái.
- `AuthProvider` hỗ trợ hai kiểu: DEVICE_CODE (mã hiện trên TV, xác nhận bằng điện thoại) và
  SERVER_LOGIN (Jellyfin/Subsonic). Chưa provider nào cài đăng nhập; việc này thuộc P6/P8/P9.

## 6. Kiểm thử (34 test, chạy `./gradlew testDebugUnitTest`)

| Module | Test | Nội dung |
|---|---|---|
| core:model | 4 | JSON round-trip, đọc định dạng 1.0.0, enum lạ, cửa sổ resume |
| core:storage | 7 | .bak khi file hỏng, thứ tự ghi nền, migration v1→v2, rollback khi lỗi, cài mới, SecureStore không lưu plaintext, khóa đổi thì không giải mã |
| core:data | 5 | nâng cấp thư viện v1 thật, ghi rồi khởi động lại, xếp hàng Home + cô lập provider lỗi/chậm, lỗi khi không có gì, định tuyến owner |
| provider:cinemeta | 3 | parse catalog, meta/tập/trailer, url |
| app | 15 | StreamRules, lyrics/item, định tuyến provider thật, khởi động app (Robolectric API 28 và 33) |

Chưa kiểm thử được trong môi trường build: mạng thật tới YouTube/Cinemeta (bị chặn), Keystore thật
(chỉ có trên máy Android), chạy trên TV thật.

## 7. Việc còn lại sau P2 nền

- P2.b: chuyển provider YouTube sang module riêng `:provider:youtube` (kéo theo NewPipe, PoToken, WebView).
- P2.b: tách `:core:designsystem` (đang nằm trong `app/ui`: Theme, Cards, TopNav).
- P4: interface phát chung (Universal Player), bỏ việc player gọi thẳng YouTubeApi.
