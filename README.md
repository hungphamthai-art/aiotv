# AIO TV

**ONE APP. ALL ENTERTAINMENT.** An entertainment app for Android TV / TV boxes (Kotlin + Jetpack Compose for TV + Media3).

- **Phim & Series:** Netflix-style UI, Cinemeta catalogs, film browsing with filters, Stremio add-ons (account, sources, subtitles, watch history), Jellyfin.
- **YouTube & YouTube Music:** ad-free through NewPipe Extractor, comments, chapters, SponsorBlock (skip button), lyrics.
- **Truyền hình:** YouTube Live, Internet radio (Radio Browser), your own IPTV playlist (M3U).
- **Player:** AFR/MEMC, HDR, Dolby/DTS tracks (HDMI passthrough), subtitles with timing offset, source switching, technical info.
- **Your own media:** Jellyfin, Navidrome/Subsonic, videos and music on the TV / USB drives.

## Install / update
- First time: download `AIO-TV.apk` from the [`update`](../../tree/update) branch and install it on the TV.
- After that: **Cài đặt → Cập nhật ứng dụng** (or the "Có bản mới" button on the start screen).
  The app only installs an update signed with the same key as the installed app.

## Build
JDK 21, Android SDK (compileSdk 37.2). `./gradlew :app:assembleDebug`.
A release build needs a private signing key (not in this repo): `AIO_SIGNING=/path/signing.properties ./gradlew :app:assembleRelease`.
Architecture: [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## License
GPL-3.0 (see `LICENSE`), because it uses NewPipe Extractor and code ported from NewPipe.
Content belongs to its providers; the add-ons, servers and IPTV lists you add are your own responsibility.
AIO TV runs no server and collects no data.
