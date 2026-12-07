# Changelog

Semua perubahan pada repositori ini tercatat berdasarkan Conventional Commits.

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
