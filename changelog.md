## Sflix
- Fix search rusak (override 1-arg mengembalikan kosong) + fallback search pakai home feed.
- Fix parse ranking-list (`subjectList/items/list`) agar fallback main/detail tidak kosong.
- Bump `version` 4 -> 5.

## Oploverz
- Fix tidak ada tautan: default domain ke `oploverz.xin` (bukan `oploverz.diy` redirect portal), fallback domain saat ambil halaman episode, fallback regex filedon embed.
- Bump `version` 7 -> 8.

## LK21
- Fix main page: hapus section series, tampilkan section film saja (terbaru/populer/top/rating/genre).

- Bump `version` 11 -> 12.

## ArrowTV
- Skip mirror Zendaya (`proxy.yenime.net/file?`, sering 403/410) dari SSE dan fallback yenime JSON; cegah link mati muncul/terpilih (HTTP 2004).
- Bump `version` 9 -> 10.

## Kuramanime
- Fix tidak ada pemutar: parse token auth JSON (`{"token":"..."}`) sebelum request stream; sebelumnya JSON mentah di-URL-encode -> server balas halaman penuh tanpa source.
- Bump `version` 9 -> 10.

## Kuronime
- Fix tidak ada pemutar: ganti flow lama (animeku `_0xa100d42aa`/sources API) ke API kuronime baru `POST /api/v1/episodes/{slug}/stream` (ECDH+HKDF+AES-GCM decrypt), emit VIP m3u8 + resolve mirror/blogger.
- Bump `version` 6 -> 7.

# Changelog

Semua perubahan pada repositori ini tercatat berdasarkan Conventional Commits.

## 2026-12-27 - fix player/detail resolution (ArrowTV, MovieBox, Sflix, Kuronime, Otakudesu, Oploverz, Anichin) + remove Donghub/Nimegami

### Fixed

- **ArrowTV** - per-source headers: flikhub/indostream pakai referer `player.cinezo.live`; source `proxy.yenime.net`/file/other pakai referer netral (`$mainUrl/`, UA-only). Fix `bad io http status(2004)`. Version 6->7.
- **MovieBox** - `load()` resolve subject dari cache ranking-list metadata + scan ranking IDs (sampai 3 halaman) + fallback `subject/search` by slug detailPath; series (type 1/3) jadi `TvSeriesLoadResponse` dengan episode list dari `maxEp`; `loadLinks()` pakai `subject/play/v2` signing (ECDH P-256 session, HKDF sign key, HMAC `wefeed-play-sign-v1`, header `X-Play-*`, `X-Play-Fingerprint`, `X-Client-Token`), session cache sampai `expires_at`; `mainUrl` -> `officialmoviebox.com`. Version 5->6.
- **Sflix** - port aoneroom sama seperti MovieBox (cache subject, ranking scan + search fallback, series episode list, play/v2 signed); hapus `USER_AGENT` undefined. Version 2->3.
- **Kuronime** - selector episode update ke DOM saat ini: `li[data-episode] a[href]`, fallback `a[href*=-episode-]` (selector `nonton-`/`bixbox` lama dihapus). Version 5->6.
- **Otakudesu** - emit direct-media `.mp4/.m3u8/.mpd` hanya jika content-type bukan HTML (HEAD, fallback GET header probe); cegah landing page HTML (desustream->letsupload) ter-emit sebagai video (ExoPlayer 3003). Version 2->3.
- **Oploverz** - `loadLinks` ambil `streamUrl` dari API episode; jika kosong, scrape halaman episode SvelteKit (`/series/<slug>/episode/<n>`) untuk inline `streamUrl:[...]`; tambah handler Filedon (baca `data-page` props signed R2 URL / `hls_url`, emit direct/HLS). Handler abyssplayer + loadExtractor tetap. Version 6->7.
- **Anichin** - `loadLinks` kumpulkan iframe dari area konten + opsi mirror (decode base64 iframe) + fallback `loadExtractor`; unescape HTML entity `data-options` ok.ru; tambah handler abyssplayer (decrypt via `enc-dec.app/api/dec-abyss`), rubyvid/streamruby (m3u8 dari halaman), dood-like (playmogo/my3cloud, origin-aware); hapus `return true` konstan. Version 5->6.
- **KlikXXI/WGFilm21/Sarangfilm** - tambah handler `streamasia.live` (parse iframe wrapper -> `qv/src` m3u8, referer header) dan resolver redirect JS `voe.sx` sebelum `loadExtractor`; update domain WGFilm21 -> `alternatif2.wgfilm21.net`, Sarangfilm -> `sarangfilm.baby`. Version KlikXXI 3->4, WGFilm21 3->4, Sarangfilm 3->4.
- **PusatFilm** - update `mainUrl` -> `https://new3.pusatfilm21info.com` (domain rotate). Version 3->4.
- **Kuramanime** - update `mainUrl` -> `https://v21.kuramanime.bet` (domain rotate). Version 8->9.

### Removed

- **Donghub, Nimegami** - dihapus dari source (`modules.txt`, `README.md`, direktori modul). Artefak `.cs3` di branch `builds` dikelola CI.

Semua perubahan pada repositori ini tercatat berdasarkan Conventional Commits.

## 2026-12-25 - perbaikan playback aoneroom (MovieBox, Sflix) + PixelDrain (Otakudesu, Kuramanime)

### Fixed

- **MovieBox** - `mainUrl` dipindah ke `officialmoviebox.com` (`themoviebox.org` sudah rotate domain). `load()` dan `loadLinks()` tidak lagi bergantung pada `/detail` (403 untuk non-browser) maupun v1 `subject/play` unsigned (streamSignType=0, sudah mati). Metadata subject diambil dari `ranking-list/content` yang sudah lengkap; player menggunakan `subject/play/v2` dengan signing protokol aoneroom (ECDH P-256 session, HKDF sign key, HMAC `wefeed-play-sign-v1`, header `X-Play-*`, `X-Play-Fingerprint`, `X-Client-Token`). Session di-cache hingga `expires_at`. Version 5→6.
- **Sflix** - `load()` dan `loadLinks()` diarahkan dari `/detail` (403) + v1 unsigned play ke `ranking-list/content` metadata + `subject/play/v2` signed sama seperti MovieBox. `USER_AGENT` yang belum didefinisikan diganti dengan UA lokal. Version 2→3.
- **Otakudesu** & **Kuramanime** - link PixelDrain (`link.desustream.com/?id=<b64>` → 302 ke pixeldrain) sebelumnya diekstrak sebagai `ExtractorLink` yang gagal diputar oleh built-in extractor CloudStream. Sekarang diemit sebagai direct-media link (nama plugin, URL `https://pixeldrain.com/api/file/<id>`, header `User-Agent` browser, referer `https://pixeldrain.com/`) sehingga diputar langsung.

### Version

- MovieBox 5->6, Sflix 2->3.

## 2026-12-24 - genre horror di mainpage semua plugin

### Added

Genre "Horor" ditambahkan ke `mainPage` seluruh plugin, sehingga setiap modul punya shelf horror.

- **Anichin** - `?genre%5B%5D=horror` (pola query site).
- **AnimeIndo** - `/genres/horror/`.
- **Donghub** - `/genres/horor/` (ejaan site memakai "horor", bukan "horror").
- **Kuramanime** - `properties/genre/horror?order_by=updated&page=`.
- **NGEFILM21** - `/Genre/horror/` (huruf besar, pola site).
- **Sokuja** - `/genre/horror/?page=` (memperbaiki pola lama `/genres/` yang 404; semua entry genre diselaraskan ke `/genre/`).
- **Nimegami** - `?genre=Horror&sort=updated`.
- **Oploverz** - `genre-horror` (filter lokal atas genre "Horror" dari API).
- **Kuronime** - `/genres/horror/page/` (catatan: site JS-render, shelf bisa tipis).
- **LK21** - `/genre/horror` di sisi movie (catatan: mainUrl `lk21.de` redirect ke `tv14.lk21official.cc`, perlu di-verify).
- **LayarAsia** - `?genre%5B%5D=horror` (catatan: saat ini diblokir Cloudflare).
- **Sflix** & **MovieBox** - API aoneroom tidak punya tab genre horror; ditambahkan entry `genre-horror` yang mengambil ranking base lalu filter lokal via field `genre` (verified: katalog aoneroom memuat judul bertag "Horror").

Sudah punya horror sebelumnya (tidak diubah): ArrowTV, Idlix, BlurayUFR, GfyMultimedx, Indomax21, KlikXXI, Otakudesu, PusatFilm, Sarangfilm, WGFilm21.

### Version

- Anichin 4->5, AnimeIndo 4->5, Donghub 4->5, Kuramanime 7->8, NGEFILM21 4->5, Sokuja 5->6, Nimegami 4->5, Oploverz 5->6, Kuronime 4->5, LK21 10->11, LayarAsia 2->3, Sflix 1->2, MovieBox 4->5.

## 2026-12-19 - perbaikan judul ArrowTV + cek kesehatan endpoint

### Fixed

- **ArrowTV** - `load()` tidak lagi bergantung hanya pada `<title>` halaman; judul diambil dulu dari payload RSC tertanam (`t.title`/`t.name`), lalu fallback ke `<title>`, lalu `ArrowTV {id}`. Mencegah judul tampil sebagai kode/ID saat title tag tidak terbaca.
- **Sflix** - perbaiki `load()` detail menghandle respons API yang berubah; kode menambahkan pengecekan null pada `root["data"]` agar tidak throw error "Missing data" ketika API mengembalikan struktur tidak terduga (code 403 Forbidden).

### Docs

- **Sflix** - update catatan error handling di kode detail load.

### Docs

- **ArrowTV** - tambah catatan peringatan di README: sumber stream bergantung pada proxy pihak ketiga (`proxy1.flikhub.net`, `proxy.yenime.net`, fallback `punkflix.net` / player `player.cinezo.live`) yang bisa rotasi/mati.

### Verification (2026-12-19, live)

- API katalog ArrowTV OK: `trending`, `categories` (movie/tv), `platform`, `search`, `tv-episodes`.
- Sumber stream OK: flikhub movie/tv (SSE, sumber zendaya/berlin), yenime movie/tv (JSON), punkflix TV legacy (HLS), subtitle flikhub.
- `./gradlew :ArrowTV:assembleDebug` BUILD SUCCESSFUL.

### Version

- ArrowTV 5 -> 6

## 2026-12-13 - perbaikan link ekstraktor PusatFilm

### Fixed

- **PusatFilm** - pipeline ekstraktor diperbaiki:
  - Semua share player di halaman (bukan hanya satu) diproses berurutan, maksimal 5, dengan dedupe URL.
  - `CloudflareKiller` dipakai saat mengambil halaman player `kotakajaib.me` dan `playhydrax.com`.
  - Fallback `loadExtractor` ditambahkan untuk player HydraX/Abyss bila `dec-abyss` gagal, dan untuk provider lain (StreamTape, GDrivePlayer, VikingFile).
  - `loadLinks()` sekarang mengembalikan status `found` yang sebenarnya, bukan selalu `true`.

### Version

- PusatFilm 2 -> 3

## 2026-12-12 - perbaikan mainpage, ikon, dan pembersihan modul

### Added

- **Kuramanime** – mainpage diperluas (Ongoing/Completed/Populer/Film Anime + genre Action, Drama, Romance, Komedi, Fantasy, Isekai).
- **Kuronime** – mainpage diperluas (Episode Terbaru, Ongoing, Daftar Anime + genre Action, Drama, Fantasy, Romance, Komedi) dengan parser layout baru (`article.group`) dan fallback selector lama.
- **Nimegami** – tambah section Tamat (Completed) dan urutan mainpage dirapikan.
- **Oploverz** – tambah section Ongoing, Completed, Film Anime, dan genre (Action, Drama, Romance, Komedi, Harem, Ecchi) dengan filter client-side terbatas dari API series.
- **Sokuja** – tambah genre Action, Drama, Romance, Komedi, Harem, Ecchi.
- **NGEFILM21** – tambah genre Action, Komedi, Drama di mainpage.

### Fixed

- **BlurayUFR / Sarangfilm / WGFilm21** – perbaiki `iconUrl` favicon (domain normal, tanpa scheme ganda / subdomain rotator yang tidak stabil).
- **ArrowTV** – perbaiki mapping judul/search response (fallback `title/name/original_title/original_name`, tolak judul numerik kosong, gunakan constructor TV/Movie yang sesuai) untuk mencegah judul item tidak valid.
- **PusatFilm** – perketat filter item slider/home dan normalisasi judul agar badge "Sub Indo" tidak tampil sebagai judul kartu.
- **KlikXXI / Sarangfilm / WGFilm21 / NGEFILM21** – normalisasi URL poster (termasuk protocol-relative `//` dan abaikan placeholder `data:`) agar poster mainpage/detail lebih stabil.
- **Sokuja** – hapus duplikat section "Anime Terbaru" (overlap dengan "Update Terbaru") dan rapikan urutan mainpage.
- **WGFilm21** – hapus section Drama dari mainpage dan rapikan urutan section.

### Removed

- **CA3D** – dihapus dari repo, `modules.txt`, dan `README.md`.
- **YunshanID** – dihapus dari repo, `modules.txt`, dan `README.md`.

### Version

- ArrowTV 4 -> 5
- BlurayUFR 1 -> 2
- KlikXXI 2 -> 3
- Kuramanime 6 -> 7
- Kuronime 3 -> 4
- NGEFILM21 3 -> 4
- Nimegami 3 -> 4
- Oploverz 4 -> 5
- PusatFilm 1 -> 2
- Sarangfilm 2 -> 3
- Sokuja 4 -> 5
- WGFilm21 2 -> 3

## 2026-12-12 - hapus Rebahin

### Removed

- **Rebahin** – plugin dihapus dari repo (`Rebahin/`), dihapus dari `modules.txt` dan tabel status `README.md`. Riwayat perubahan Rebahin tetap ada di entri changelog sebelumnya.

## 2026-12-12 - fitur mainpage & Indomax21 improvements

### Added

- **Indomax21** – 12 section mainpage (Terbaru, Film, Serial TV, Action, Drama, Horor, Komedi, Anime, Donghua, Box Office, Indonesia, Korea); `supportedTypes` ditambah `TvSeries`; `load()` mendeteksi series & daftar episode dari `/eps/`; `loadLinks` multi-server iterasi (`#p1..#p5` AJAX tabs + `?player=N`) + `extractGeneric` best-effort untuk host tak dikenal; versi 2.
- **KlikXXI** – mainUrl `klikxxi.app`; 8 section (Film Terbaru, Series TV, Action, Drama, Horor, Komedi, Korea, Dracin); `supportedTypes` ditambah `TvSeries`.
- **Sarangfilm** – 11 section (Film Terbaru, Series TV, 6 genre + 2 country); `supportedTypes` ditambah `TvSeries`.
- **WGFilm21** – 12 section (Film Terbaru, Series TV, 9 genre + Box Office + Anime + 2 country); `supportedTypes` ditambah `TvSeries`.
- **NGEFILM21** – 8 section (Film Terbaru, Series TV, 7 country); `supportedTypes` ditambah `TvSeries`.
- **BlurayUFR** – 12 section (Film Terbaru, TV Series, 6 genre + 3 country); sudah stabil `TvSeries`.
- **Donghub** – 13 section (Popular Today + 10 genre); parser `getMainPage` fallback ke `div.listupd article.bs` pada genre page.
- **PusatFilm** – 9 section (Home + Film Populer + Film Terbaru + Serial Populer + Serial Terbaru + 4 genre).
- **Nimegami** – 4 section (Anime Terbaru, Sedang Tayang, Paling Populer, Film Anime); versi 3.
- **Penghapusan Nomat** – plugin dihapus karenabutuhan captcha; dihapus dari `UNSTABLE_MODULES`, `AGENTS.md`, `README.md`, dan seluruh repository.

### Fixed

- **Indomax21** – structure `getMainPage` kini membedakan series vs movie berdasarkan URL `/tv/` atau adanya link `/eps/`; `newTvSeriesLoadResponse` dengan episode yang terurut berdasarkan season/episode number.
- **KlikXXI / Sarangfilm / WGFilm21 / NGEFILM21** – `load()` kini mendeteksi series dan menampilkan daftar episode dari link `/eps/`.
- **Donghub** – `getMainPage` kini mendeteksi genre page (`/genres/...`) dan menggunakan selector `div.listupd article.bs`.
- **PusatFilm** – section mainpage diperbaharui: Home, Film Populer, Film Terbaru, Serial Populer, Serial Terbaru, plus 4 genre (Action/Drama/Horor/Komedi).
- **Nimedami** – entry baru "Film Anime" di mainpage (`/anime/?format=MOVIE&sort=updated`).

### Version

- Indomax21 1 -> 2
- KlikXXI 1 -> 2
- Sarangfilm 1 -> 2
- WGFilm21 1 -> 2
- NGEFILM21 2 -> 3
- BlurayUFR 1 (tanpa perubahan major)
- Donghub 3 -> 4 (penambahan genre section)
- Nimegami 3 (diamalkan stabil)
- Nomat — Dihapus dari repo

## 2026-12-12 - ArrowTV: kategori genre mainpage & perbaikan pipeline ekstraktor

### Added

- **ArrowTV** – 6 kategori genre di mainpage: Film Horror (`genre=27&type=movie`), Film Action (`28`), Film Drama (`18`), Drama Anime (`16,18&type=tv`), Comedy Anime (`16,35`), Action Anime (`16,10759`). Paginasi mengikuti `total_pages` API.

### Fixed

- **ArrowTV (root cause)** – semua link film/serial gagal karena endpoint JSON lama `punkflix.net/movie/{id}.json` sudah mati (`movie not found`); `player.cinezo.live` sebenarnya masih hidup sebagai host embed/Referer (kesan 403 muncul saat Referer tidak dikirim).
  - `loadLinks()` sekarang berurutan: (1) agregator SSE `proxy1.flikhub.net/movie|tv?id=...` (multi-sumber: dash/mp4/hls), (2) JSON sumber tunggal `proxy.yenime.net` (`mode=json&sources=zendaya&hevc=1`), (3) JSON legacy `punkflix.net/tv/{id}/{s}/{e}.json` (khusus serial, `stream.hls`).
  - Satu `ExtractorLink` per sumber (DASH/M3U8/VIDEO), dedupe per URL, `Referer: https://player.cinezo.live/`; resolusi diparse dari URL bila backend tidak memberi kualitas.
  - Subtitle diambil terpisah dari `proxy1.flikhub.net/subtitles/...` (best effort; kegagalan subtitle tidak menghapus link video).
  - Total gagal → `loadLinks()` mengembalikan `false` tanpa link palsu.

### Version

- ArrowTV 3 -> 4

## 2026-12-09 - fix: Otakudesu genre kosong & AnimeIndo Harem kosong

### Fixed

- **Otakudesu (root cause)**: Section genre (Action/Comedy/Drama/Ecchi/Horror/Romance) tampil kosong karena halaman genre memakai struktur HTML berbeda dari ongoing/completed.
  - Ongoing/complete: `div.venz > ul > li` (ada `h2.jdlflm`, `div.thumbz img`, `div.epz`).
  - Genre archive (`/genres/<name>/`): kartu `.col-anime-con` (judul `.col-anime-title a`, poster `.col-anime-cover img`, eps `.col-anime-eps`) — selector lama tidak cocok.
  - Fix: `getMainPage` sekarang fallback ke parser `.col-anime-con` bila selector venz kosong; URL genre page 1 pakai `/genres/<name>/`, page>1 pakai `/genres/<name>/page/<n>/` (diverifikasi live).
- **AnimeIndo (root cause)**: Section Harem kosong karena slug ` /genres/harem/ ` (lowercase) di-redirect 302 ke `/list-genre/` oleh situs. Slug yang valid adalah `/genres/Harem/` (HTTP 200, berisi item). Diverifikasi live.
  - Fix: ganti slug Harem ke `/genres/Harem/`.

### Version

- Otakudesu 1 -> 2
- AnimeIndo 3 -> 4

## 2026-12-08 - AnimeIndo: genre section di mainpage

### Added

- **AnimeIndo** – 5 section genre baru di mainpage: Action, Erotica, Harem, Drama, Romance (`/genres/<genre>/` + pagination `/genres/<genre>/page/<n>/`), dengan item dari blok `table.otable`.

## 2026-12-08 - ArrowTV: fix section konten duplikat (root cause)

### Fixed

- **Root cause**: section baru (Now Showing/Top/TV Airing/On Air/Anime On Air/Top Anime/Film Indonesia/provider) menampilkan konten identik karena endpoint ` /api/categories ` **mengabaikan** parameter `sort`, `country`, `provider` (hanya memproses `genre` + `type` + `page`). Diverifikasi via curl live: semua variasi query mengembalikan ID hasil yang sama.

### Changed

- Hapus section berbasis param yang tidak didukung endpoint.
- Tambah **Trending Minggu Ini** via endpoint nyata `/api/trending?window=week` (list, diverifikasi).
- Pindahkan provider ke endpoint nyata `/api/platform?platform=<key>&type=movie|tv&page=N` (diverifikasi konten berbeda per platform). Key: `netflix`, `hbo`, `prime` (Amazon Prime), `disney`, `crunchyroll` (type=tv).
- Section `movie`/`tv`/`anime` (genre=16&type=tv) tetap pakai `/api/categories` (didukung).

### Version

- ArrowTV 2 -> 3

## 2026-12-08 - Anichin: poster, search & genre mainpage

### Fixed

- **Anichin** – poster tidak muncul di mainpage, search, dan halaman detail. Gambar di `anichin.moe` dilindungi hotlink (balas `403` tanpa `Referer`); `posterHeaders` (`Referer: https://anichin.moe/`) kini dipasang di setiap `SearchResponse`/`LoadResponse`.
- **Anichin** – search tidak berfungsi: request search kini mengirim header browser (User-Agent + Accept + Accept-Language) agar tidak diblokir Cloudflare; selector hasil disederhanakan ke `.listupd article.bs`.
- **Anichin** – selector "Latest Release" dibatasi ke blok `.releases.latesthome + .listupd` agar rekomendasi tidak ikut tercampur.

### Added

- **Anichin** – 5 section genre baru di mainpage: Action, Drama, Comedy, Ecchi, Romance.

### Changed

- **Anichin** – pagination genre benar: halaman 1 `?genre[]=X`, halaman berikutnya `?page=N&genre[]=X` (overflow halaman dibalas kosong, jadi aman).

## 2026-12-07 - Idlix mainpage: section genre, trending & network

### Added

- **Idlix** – 10 section baru di mainpage (sebelumnya hanya Movies & TV Series):
  - **Genre**: Drama, Action, Comedy, Horror – helper `getGenreSection` menggabungkan `api/movies?genre=X` + `api/series?genre=X` agar shelf tidak sepi (mis. Horror hanya punya movie, tidak ada series).
  - **Trending Now** – `api/browse?sort=popular` (urutan sesuai homepage site).
  - **Trending in Indonesia** – `api/browse?country=ID&sort=popular` (otomatis disembunyikan sampai Idlix punya konten Indonesia di katalog).
  - **Network**: SBS Originals (`network=sbs&sort=popular`), Netflix (`network=netflix`), Prime Video (`network=prime-video`), HBO (`network=hbo`).
- Shelf berbasis `api/browse` memakai helper `getBrowseSection` baru: href per item dari field `contentType` (karena respons browse mencampur movie + series).

### Changed

- **Idlix** – pagination mainpage stabil: section genre otomatis hilang saat melebihi `totalPages` (API balas data kosong), dan section `api/browse` berhenti eksplisit saat `page > totalPages` karena API-nya clamp ke halaman terakhir alih-alih membalas kosong.

## 2026-12-06 - align repo to CloudStream 4 & adopt features

### Added

- **Sflix** – paginated search: `search(query, page)` + delegasi `search(query)` 1-arg, loop pengambilan halaman, `hasNext` dari `pager.hasMore`.
- **GfyMultimedx** – setting screen baru: `GfySettingsFragment.kt`, `res/layout/fragment_gfy_multimedx_settings.xml`, `res/values/strings.xml`, pref plugin baru (`gfy_multimedx_prefs`), migration dari `nonton_indo_prefs` / `gfy_session_cookie`, dan `getAuthHeaders()` di `GfyMultimedx.kt` diperbarui.
- **27 modul** – field `description = "CloudStream {}"` di block `cloudstream {}` masing-masing `build.gradle.kts`.
- **Toolchain upgrade** (root `build.gradle.kts`):
  - AGP `8.7.3`, compileSdk/targetSdk `35`
  - jackson `2.13.1`
  - Gradle wrapper `8.5 → 8.12`
  - pin plugin `com.github.recloudstream:gradle` ke commit `32895aedb6366f5075d9e5bca3ef8902ee45f06b`
- `repo.json`: deskripsi kini "CloudStream 4 extensions untuk situs streaming Indonesia".

### Changed

- **Sflix** – `search()` fix: gunakan `items` mapping (bukan `.list`) untuk type mismatch.
- **.gitignore** – abaikan `openspec/*`.
- **README.md** – diperbarui (status plugin, plugin baru).

## [Sebelumnya]

### Added

- Initial import of MiraCsX extensions (29 plugin module).
- **ArrowTV** – plugin baru `arrowtv.net`.
- **Idlix** – fallback `WebViewResolver` + failover domain mirror.

### Changed

- **NGEFILM21** & **Rebahin** – naikkan versi.
- **Indomax21** – tandai warning dan kecualikan dari build.
- CI – kecualikan modul belum stabil (Nomat, Pahe, GfyMultimedx, SontolFilm, SontolFilmDubIndo) dari `make` dan `writeCacheEntry`.
- CI (`builds`) – validasi artefak build sebelum publish, hentikan force-push ke branch `builds`.
- **.gitignore** – abaikan `.kotlin/`.

### Fixed

- **Kuronime** – pulihkan link streaming via API animeku (AES-CBC).
- **YunshanID** – dukung server Abyss & StreamRuby (ganti Dailymotion usang).
- **Rebahin** – player pindah ke Abyss, ekstrak via enc-dec.app; daftar beranda ikut homepage, sembunyikan judul tanpa pemutar, blok beranda sesuai situs, utamakan judul yang punya pemutar.
- **Oploverz** – domain dari portal, API baru, tambah extractor UpBolt; ekstraksi Abyss.
- **Donghub** – perbaiki ekstraksi Dailymotion dan daftar beranda.
- **NGEFILM21** – baca semua tab server dan pakai sumber yang masih live.

### Removed

- Plugin **Pahe**.
- Plugin **SontolFilm** dan **SontolFilmDubIndo**.
- `plugins.json` di root.

## Catatan

- Artefak build (`*.cs3`, `plugins.json`) tidak di-commit; dihasilkan di branch `builds` oleh CI.
- `openspec/` di-ignore di `.gitignore`.
