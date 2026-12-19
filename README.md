<p align="center">
  <a href="https://github.com/asop-linu/csrepo">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset="https://cdn-icons-png.flaticon.com/512/2920/2920297.png">
      <source media="(prefers-color-scheme: light)" srcset="https://cdn-icons-png.flaticon.com/512/3136/3136684.png">
      <img src="https://cdn-icons-png.flaticon.com/512/3136/3136684.png" alt="Logo" width="80" height="80">
    </picture>
  </a>

  <h3 align="center">MiraCsX</h3>

  <p align="center">
    CloudStream 4 Extensions untuk Situs Streaming Indonesia
    <br />
    Nonton anime dan film favoritmu langsung dari CloudStream
  </p>

  <p align="center">
    <a href="https://github.com/asop-linu/csrepo/issues">Report Bug</a>
    ·
    <a href="https://github.com/asop-linu/csrepo/issues">Request Situs</a>
  </p>
</p>

---

## Tentang

**MiraCsX** adalah kumpulan plugin [CloudStream 4](https://github.com/recloudstream/cloudstream) untuk situs streaming populer di Indonesia. Plugin ini memungkinkan kamu menonton anime, film, dan drama langsung dari aplikasi CloudStream di Android.

### Fitur

- Streaming anime subtitle Indonesia
- Film dan drama Indonesia
- Support multiple server
- Download support
- Gratis dan open source

---

## Daftar Plugin

### Anime

<div style="overflow-x: auto;">

| Plugin | Situs | Status |
| :--- | :--- | :--- |
| Anichin | [anichin.moe](https://anichin.moe) | ✅ Stable |
| AnimeIndo | [anime-indo.lol](https://anime-indo.lol) | ✅ Stable |
| Donghub | [donghive.vip](https://donghive.vip) | ✅ Stable |
| Kuramanime | [v21.kuramanime.bet](https://v21.kuramanime.bet) | ✅ Stable |
| Kuronime | [kuronime.sbs](https://kuronime.sbs) | ✅ Stable |
| Nimegami | [nimegami.id](https://nimegami.id) | ✅ Stable |
| Oploverz | [oploverz.mov](https://oploverz.mov) | ✅ Stable |
| Otakudesu | [otakudesu.show](https://otakudesu.show) | ✅ Stable |
| Sokuja | [x6.sokuja.uk](https://x6.sokuja.uk) | ✅ Stable |

</div>

### Film & Series

<div style="overflow-x: auto;">

| Plugin | Situs | Status |
| :--- | :--- | :--- |
| ArrowTV | [arrowtv.net](https://arrowtv.net) | ✅ Stable |
| BlurayUFR | [blurayufr.site](https://blurayufr.site) | ✅ Stable |
| GfyMultimedx | [gfymultimedx.online](https://gfymultimedx.online) | ⚠️ Butuh login + Turnstile |
| Idlix | [z4.idlixku.com](https://z4.idlixku.com) | ✅ Stable (ekstraktor lambat) |
| Indomax21 | [idmxl.ink](https://idmxl.ink) | ⚠️ Sementara (domain berubah) |
| KlikXXI | [klikxxi.app](https://klikxxi.app) | ✅ Stable |
| LayarAsia | [server-1.layar.asia](https://server-1.layar.asia) | ⚠️ Cloudflare challenge (cek 2026-12-19) |
| LK21 | [tv13.lk21official.cc](https://tv13.lk21official.cc) | ✅ Stable |
| MovieBox | [officialmoviebox.com](https://officialmoviebox.com) | ✅ Stable |
| NGEFILM21 | [new39.ngefilm.site](https://new39.ngefilm.site) | ✅ Stable |
| PusatFilm | [pusatfilm21.asia](https://pusatfilm21.asia) | ✅ Stable |
| Sarangfilm | [sarangfilm.global](https://sarangfilm.global) | ✅ Stable |
| Sflix | [sflix.film](https://sflix.film) | ✅ Stable |
| WGFilm21 | [alternatif3.wgfilm21.net](https://alternatif3.wgfilm21.net) | ✅ Stable |

</div>

> ⚠️ **Catatan ArrowTV:** plugin ini bergantung pada proxy/host pihak ketiga untuk sumber stream (`proxy1.flikhub.net`, `proxy.yenime.net`, fallback `punkflix.net`, referer player `player.cinezo.live`) yang dapat rotasi domain atau mati sewaktu-waktu. Jika pemutaran gagal, biasanya penyebabnya di sisi proxy tersebut (bukan API katalog `arrowtv.net`). **Cek 2026-12-19:** API katalog (trending/categories/search/tv-episodes) dan endpoint sumber (flikhub movie/tv SSE, yenime JSON, punkflix TV legacy, subtitle) merespons normal.

> ⚠️ **Catatan LayarAsia:** smoke check 2026-12-19 (`curl` + browser UA): `server-1.layar.asia` redirect ke `server-2.layar.asia` dan semua domain yang dicoba (`server-1/2/3.layar.asia`, `layar.asia`) menampilkan tantangan Cloudflare "Just a moment..." (403). Plugin saat ini belum punya bypass CF; kemungkinan gagal ambil data sampai domain/akses stabil atau ada penanganan CF.

> ℹ️ **Smoke check domain (2026-12-19):** beberapa domain di README diperbarui ke domain final yang teramati (redirect 301/302, HTTP 200). Ini **bukan** jaminan extractor/playback aman; `mainUrl` di kode beberapa modul masih bisa tertinggal dan butuh verifikasi+update per modul bila benar-benar gagal.

---

## Instalasi

### Prasyarat

- [CloudStream 4](https://github.com/recloudstream/cloudstream) terinstall di Android

### Cara Install

1. Buka CloudStream
2. Masuk ke **Settings** > **Repository**
3. Tambahkan URL repository berikut:

```
https://raw.githubusercontent.com/asop-linu/csrepo/builds/repo.json
```

4. Kembali ke halaman utama, plugin akan muncul di tab **Extensions**
5. Install plugin yang diinginkan

---

## Cara Build

### Prasyarat

- JDK 17+
- Android SDK

### Build

```bash
# Clone repository
git clone https://github.com/asop-linu/csrepo.git
cd csrepo

# Build semua plugin
./gradlew assembleRelease

# Build satu plugin
./gradlew :AnimeIndo:assembleRelease
```

File `.cs3` akan dihasilkan di folder `build/` masing-masing plugin.

---

## Kontribusi

Kontribusi sangat diterima. Berikut cara berkontribusi:

1. Fork repository ini
2. Buat branch baru (`git checkout -b feature/situs-baru`)
3. Commit perubahan (`git commit -m 'Tambah plugin SitusBaru'`)
4. Push ke branch (`git push origin feature/situs-baru`)
5. Buat Pull Request

### Menambah Plugin Baru

1. Buat folder baru di root repository
2. Buat `build.gradle.kts` dengan konfigurasi plugin
3. Buat class provider yang extends `MainAPI()`
4. Buat class plugin yang extends `Plugin()`
5. Tambahkan plugin ke `settings.gradle.kts`

Lihat contoh plugin yang sudah ada untuk referensi.

---

## Disclaimer

- Plugin ini hanya menyediakan interface untuk mengakses situs publik
- Konten disediakan oleh situs pihak ketiga, bukan oleh kami
- Gunakan dengan bijak dan sesuai hukum yang berlaku

---

## Lisensi

MIT License - lihat [LICENSE](LICENSE) untuk detail.

---

## Credit

- [CloudStream 4](https://github.com/recloudstream/cloudstream) - Platform
- [ExtremeBoyGG](https://github.com/ExtremeBoyGG/nonton-indo) - Repo asli / referensi extension

---

## Star History

<a href="https://star-history.com/#asop-linu/csrepo&Date">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="https://api.star-history.com/svg?repos=asop-linu/csrepo&type=Date&theme=dark" />
    <source media="(prefers-color-scheme: light)" srcset="https://api.star-history.com/svg?repos=asop-linu/csrepo&type=Date" />
    <img alt="Star History Chart" src="https://api.star-history.com/svg?repos=asop-linu/csrepo&type=Date" />
  </picture>
</a>
