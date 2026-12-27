package com.indo

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.newExtractorLink
import java.net.URLDecoder
import java.net.URLEncoder
import org.json.JSONArray
import org.json.JSONObject

/**
 * ArrowTV (arrowtv.net) — katalog TMDB + player iframe player.cinezo.live.
 *
 * Player sekarang memakai backend proxy; semua URL hanya mau dilayani bila
 * Referer-nya player.cinezo.live:
 *  - film : {FLIKHUB}/movie?id={tmdbId}  (SSE, multi-sumber: dash/mp4/hls)
 *  - serial: {FLIKHUB}/tv?id={tmdbId}&season={s}&episode={e}  (SSE)
 *  - cadangan JSON: {YENIME}/movie|tv?...&mode=json&sources=zendaya&hevc=1
 *  - cadangan TV  : punkflix.net/tv/{tmdbId}/{s}/{e}.json  -> stream.hls (legacy)
 *
 * Catatan: endpoint punkflix movie JSON tidak dipakai (movie mengandalkan flikhub/yenime).
 */
class ArrowTV : MainAPI() {
    override var mainUrl = "https://arrowtv.net"
    override var name = "ArrowTV"
    override val hasMainPage = true
    override var lang = "en"
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries, TvType.Anime)

    private val ua = mapOf(
        "User-Agent" to USER_AGENT,
        "Accept" to "application/json, text/plain, */*",
        "Referer" to "$mainUrl/"
    )

    private val streamHeaders = mapOf(
        "User-Agent" to USER_AGENT,
        "Accept" to "*/*",
        "Origin" to PLAYER_URL,
        "Referer" to "$PLAYER_URL/"
    )

    private val proxyHeaders = mapOf(
        "User-Agent" to USER_AGENT,
        "Accept" to "application/json, text/plain, */*"
    )

    override val mainPage = mainPageOf(
        "trending" to "Trending Minggu Ini",
        "movie" to "Film Terbaru",
        "tv" to "Serial TV",
        "anime" to "Anime",
        "netflix" to "Netflix",
        "hbo" to "HBO Max",
        "prime" to "Amazon Prime Video",
        "disney" to "Disney+",
        "crunchyroll" to "Crunchyroll",
        "movie-horror" to "Film Horror",
        "movie-action" to "Film Action",
        "movie-drama" to "Film Drama",
        "anime-drama" to "Drama Anime",
        "anime-comedy" to "Comedy Anime",
        "anime-action" to "Action Anime"
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        // Endpoint nyata yang dipakai frontend ArrowTV (diverifikasi):
        // - /api/categories?genre=&type=movie|tv&page=N  -> {results,total_pages} (genre browse)
        // - /api/trending?window=week                    -> [ ...items ] (tanpa pagination)
        // - /api/platform?platform=<key>&type=movie|tv&page=N -> {results,total_pages}
        // CATATAN: /api/categories MENGABAIKAN param sort/country/provider, jadi jangan pakai itu.
        val key = request.data
        if (key == "trending") {
            val arr = runCatching { JSONArray(app.get("$mainUrl/api/trending?window=week", headers = ua).text) }.getOrNull()
                ?: return newHomePageResponse(request, emptyList(), false)
            val items = (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let { toSearchResponse(it, null) }
            }
            return newHomePageResponse(request, items, false)
        }

        val isPlatform = key in PLATFORM_KEYS
        val api = if (isPlatform) {
            val platformType = if (key == "crunchyroll") "tv" else "movie"
            "$mainUrl/api/platform?platform=$key&type=$platformType&page=$page"
        } else {
            val baseQuery = when (key) {
                "movie" -> "genre=&type=movie"
                "tv" -> "genre=&type=tv"
                "anime" -> "genre=16&type=tv" // anime = serial bergenre Animation (16)
                "movie-horror" -> "genre=27&type=movie"
                "movie-action" -> "genre=28&type=movie"
                "movie-drama" -> "genre=18&type=movie"
                "anime-drama" -> "genre=16,18&type=tv"
                "anime-comedy" -> "genre=16,35&type=tv"
                "anime-action" -> "genre=16,10759&type=tv"
                else -> "genre=&type=tv"
            }
            "$mainUrl/api/categories?$baseQuery&page=$page"
        }

        val json = runCatching { JSONObject(app.get(api, headers = ua).text) }.getOrNull()
        val results = json?.optJSONArray("results") ?: JSONArray()
        val totalPages = json?.optInt("total_pages", 0) ?: 0
        val kind = when {
            key == "movie" || key.startsWith("movie-") || (isPlatform && key != "crunchyroll") -> "movie"
            else -> "tv"
        }
        val items = (0 until results.length()).mapNotNull { i ->
            results.optJSONObject(i)?.let { toSearchResponse(it, kind) }
        }
        return newHomePageResponse(request, items, page < totalPages)
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val api = "$mainUrl/api/search?q=${URLEncoder.encode(query, "UTF-8")}"
        val arr = runCatching { JSONArray(app.get(api, headers = ua).text) }.getOrNull()
            ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            arr.optJSONObject(i)?.let { toSearchResponse(it, null) }
        }
    }

    override suspend fun load(url: String): LoadResponse {
        val isTv = url.contains("/tv/")
        val id = Regex("/(?:movie|tv)/(\\d+)").find(url)?.groupValues?.get(1)

        val doc = app.get(url, headers = ua).document
        val raw = doc.html().replace("\\\"", "\"").replace("\\u0026", "&")

        val embeddedTitle = id?.let {
            Regex("\"t\":\\{\"id\":$it[^}]*\"title\":\"((?:[^\"\\\\]|\\\\.)*)\"").find(raw)?.groupValues?.get(1)
                ?: Regex("\"t\":\\{\"id\":$it[^}]*\"name\":\"((?:[^\"\\\\]|\\\\.)*)\"").find(raw)?.groupValues?.get(1)
        }?.replace("\\\"", "\"")?.replace("\\n", " ")?.trim()

        val title = embeddedTitle?.takeIf { it.isNotBlank() && !it.all(Char::isDigit) }
            ?: doc.title().substringBefore(" — ").substringBefore(" - ArrowTV").trim()
                .takeIf { it.isNotBlank() && !it.equals("ArrowTV", true) && !it.all(Char::isDigit) }
            ?: "ArrowTV $id"
        val poster = tmdbImage(Regex("\"poster\":\"(/[^\"]+)\"").find(raw)?.groupValues?.get(1))
        val genres = Regex("\"genres\":\\[([^\\]]*)\\]").find(raw)?.groupValues?.get(1)
            ?.let { group -> Regex("\"([^\"]+)\"").findAll(group).map { it.groupValues[1] }.toList() }
            ?: emptyList()
        val year = Regex("\"years\":\"(\\d{4})").find(raw)?.groupValues?.get(1)?.toIntOrNull()
        val vote = Regex("\"vote\":([0-9.]+)").find(raw)?.groupValues?.get(1)?.toDoubleOrNull()
        val voteIndex = raw.indexOf("\"vote\":")
        val plot = if (voteIndex >= 0) {
            Regex("\"overview\":\"((?:[^\"\\\\]|\\\\.)*)\"")
                .find(raw.substring(voteIndex))?.groupValues?.get(1)
                ?.replace("\\n", "\n")
                ?.replace("\\\"", "\"")
        } else {
            null
        }

        if (isTv) {
            val seasonsCount = Regex("\"seasonsCount\":(\\d+)").find(raw)
                ?.groupValues?.get(1)?.toIntOrNull() ?: 1
            val episodes = mutableListOf<Episode>()
            for (season in 1..seasonsCount.coerceAtLeast(1)) {
                episodes.addAll(fetchEpisodes(id.orEmpty(), season))
            }
            return newTvSeriesLoadResponse(title, url, TvType.TvSeries, episodes) {
                this.posterUrl = poster
                this.year = year
                this.plot = plot
                this.tags = genres
                if (vote != null && vote in 0.1..10.0) this.score = Score.from10(vote)
            }
        }

        return newMovieLoadResponse(title, url, TvType.Movie, url) {
            this.posterUrl = poster
            this.year = year
            this.plot = plot
            this.tags = genres
            if (vote != null && vote in 0.1..10.0) this.score = Score.from10(vote)
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val isTv = data.contains("/tv/")
        val id = Regex("/(?:movie|tv)/(\\d+)").find(data)?.groupValues?.get(1) ?: return false
        val season = if (isTv) Regex("[?&]season=(\\d+)").find(data)?.groupValues?.get(1) ?: "1" else "0"
        val episode = if (isTv) Regex("[?&]episode=(\\d+)").find(data)?.groupValues?.get(1) ?: "1" else "0"
        val embed = if (isTv) "$PLAYER_URL/embed/tv/$id/$season/$episode" else "$PLAYER_URL/embed/movie/$id"

        val emitted = mutableSetOf<String>()

        suspend fun emit(srcKey: String, srcLabel: String?, url: String?, type: String?, quality: Int, referer: String = "$PLAYER_URL/", headers: Map<String, String> = streamHeaders) {
            if (url.isNullOrBlank() || !emitted.add(url)) return
            val lower = url.lowercase()
            val isYenimeProxy = lower.contains("proxy.yenime.net")
            val isFlikhubProxy = lower.contains("flikhub.net") || lower.contains("cindragakure.xyz")
            val finalReferer = when {
                isYenimeProxy -> "$mainUrl/"
                isFlikhubProxy -> "$PLAYER_URL/"
                else -> referer
            }
            val finalHeaders = when {
                isYenimeProxy -> mapOf("User-Agent" to USER_AGENT)
                isFlikhubProxy -> streamHeaders
                else -> headers
            }
            val linkType = when {
                type.equals("dash", true) || url.contains(".mpd", true) -> ExtractorLinkType.DASH
                type.equals("hls", true) || type.equals("m3u8", true) || url.contains(".m3u8", true) ->
                    ExtractorLinkType.M3U8
                else -> ExtractorLinkType.VIDEO
            }
            val label = srcLabel?.takeIf { it.isNotBlank() } ?: srcKey.ifBlank { "ArrowTV" }
            val q = quality.takeIf { it > 0 } ?: heightFromUrl(url)
            callback(
                newExtractorLink(
                    name,
                    if (q > 0) "$name $label ${q}p" else "$name $label",
                    url,
                    type = linkType
                ) {
                    this.referer = finalReferer
                    this.headers = finalHeaders
                    if (q > 0) this.quality = q
                }
            )
        }

        var found = false

        // 1) flikhub SSE: agregator multi-sumber (dash / mp4 / hls).
        val flikhubPath = if (isTv) {
            "$FLIKHUB_API/tv?id=$id&season=$season&episode=$episode"
        } else {
            "$FLIKHUB_API/movie?id=$id"
        }
        val sse = runCatching {
            app.get(flikhubPath, headers = proxyHeaders + mapOf("Accept" to "text/event-stream"), referer = embed).text
        }.getOrNull()
        if (sse != null) {
            data class Src(val key: String, val label: String, val url: String, val type: String, val q: Int)
            val collected = mutableListOf<Src>()
            for (rawLine in sse.lineSequence()) {
                val line = rawLine.trim()
                if (!line.startsWith("data:")) continue
                val payload = line.removePrefix("data:").trim()
                val obj = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                if (obj.optString("type") != "source") continue
                val src = obj.optJSONObject("source") ?: continue
                val srcKey = src.optString("source")
                val srcLabel = src.optString("label")
                val srcUrl = src.optString("url")
                if (srcUrl.isNotBlank()) {
                    collected.add(Src(srcKey, srcLabel, srcUrl, src.optString("type"), 0))
                } else {
                    val qualities = src.optJSONObject("qualities") ?: continue
                    for (key in qualities.keys()) {
                        val item = qualities.optJSONObject(key) ?: continue
                        val itemUrl = item.optString("url")
                        if (itemUrl.isBlank()) continue
                        collected.add(Src(srcKey, srcLabel, itemUrl, item.optString("type"), heightFromUrl(key)))
                    }
                }
            }
            // Emit flikhub-proxied sources dulu; zendaya/proxy.yenime.net/file sering 403/410.
            val ordered = collected.sortedBy { s ->
                val l = s.url.lowercase()
                when {
                    l.contains("proxy.yenime.net/file?") -> 2
                    l.contains("flikhub.net") -> 0
                    else -> 1
                }
            }
            for (s in ordered) {
                val l = s.url.lowercase()
                val isBrokenZendaya = s.key.equals("zendaya", true) || l.contains("proxy.yenime.net/file?")
                if (isBrokenZendaya) continue
                emit(s.key, s.label, s.url, s.type, s.q)
                found = true
            }
        }

        // 2) yenime JSON: satu sumber per panggilan.
        if (!found) {
            val yenimePath = if (isTv) {
                "$YENIME_API/tv?id=$id&season=$season&episode=$episode&mode=json&sources=zendaya&hevc=1"
            } else {
                "$YENIME_API/movie?id=$id&mode=json&sources=zendaya&hevc=1"
            }
            val body = runCatching {
                app.get(yenimePath, headers = proxyHeaders, referer = embed).text
            }.getOrNull()
            val src = body?.let { runCatching { JSONObject(it).optJSONObject("source") }.getOrNull() }
            if (src != null) {
                val srcUrl = src.optString("url")
                val srcKey = src.optString("source")
                val isBrokenZendaya = srcKey.equals("zendaya", true) || srcUrl.contains("proxy.yenime.net/file?", true)
                if (srcUrl.isNotBlank() && !isBrokenZendaya) {
                    val isYenimeFile = srcUrl.contains("proxy.yenime.net") || src.optString("type") == "file"
                    if (isYenimeFile) {
                        emit(srcKey, src.optString("label"), srcUrl, src.optString("type"), 0,
                            referer = "$mainUrl/", headers = mapOf("User-Agent" to USER_AGENT))
                    } else {
                        emit(srcKey, src.optString("label"), srcUrl, src.optString("type"), 0)
                    }
                    found = true
                }
            }
        }

        // 3) punkflix legacy JSON (TV masih hidup, HLS).
        if (!found && isTv) {
            val body = runCatching {
                app.get("$PUNKFLIX_API/tv/$id/$season/$episode.json", headers = streamHeaders, referer = "$PLAYER_URL/").text
            }.getOrNull()
            val json = body?.let { runCatching { JSONObject(it) }.getOrNull() }
            val stream = json?.optJSONObject("stream")
            val hls = stream?.optString("hls")?.ifBlank { stream.optString("original") }
            if (!hls.isNullOrBlank()) {
                val resolution = json.optJSONObject("quality")?.optString("resolution").orEmpty()
                val height = resolution.substringAfter('x', "").toIntOrNull() ?: 0
                emit("punkflix", "HLS", hls, "hls", height)
                found = true
            }
        }

        // Subtitle (best effort, tidak menggagalkan playlist bila kosong).
        val subtitlePath = if (isTv) {
            "$FLIKHUB_API/subtitles/tv/$id/$season/$episode"
        } else {
            "$FLIKHUB_API/subtitles/movie/$id"
        }
        val subBody = runCatching {
            app.get(subtitlePath, headers = proxyHeaders, referer = embed).text
        }.getOrNull()
        val subs = subBody?.let { runCatching { JSONArray(it) }.getOrNull() }
        if (subs != null) {
            for (i in 0 until subs.length()) {
                val sub = subs.optJSONObject(i) ?: continue
                val subUrl = sub.optString("file")
                    .ifBlank { sub.optString("url") }
                    .ifBlank { sub.optString("src") }
                if (subUrl.isBlank()) continue
                val label = sub.optString("label").ifBlank { sub.optString("language") }
                subtitleCallback(newSubtitleFile(label.ifBlank { "Subtitle" }, subUrl))
            }
        }

        return found
    }

    /** Ambil tinggi (px) dari URL stream proxy: `_480_h265_`, `/720/index`, `1080p`. */
    private fun heightFromUrl(raw: String): Int {
        if (raw.isBlank()) return 0
        val decoded = runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
        val bare = decoded.trim().toIntOrNull()
        if (bare != null) return if (bare in 240..2160) bare else 0
        val match = Regex("[_/](\\d{3,4})(?:_h\\d{3}|/index|p\\b)", RegexOption.IGNORE_CASE).find(decoded)
            ?: return 0
        val height = match.groupValues[1].toIntOrNull() ?: return 0
        return if (height in 240..2160) height else 0
    }

    private suspend fun fetchEpisodes(id: String, season: Int): List<Episode> {
        if (id.isBlank()) return emptyList()
        val api = "$mainUrl/api/tv-episodes?id=$id&season=$season"
        val json = runCatching { JSONObject(app.get(api, headers = ua).text) }.getOrNull()
            ?: return emptyList()
        val episodes = json.optJSONArray("episodes") ?: return emptyList()
        return (0 until episodes.length()).mapNotNull { i ->
            val ep = episodes.optJSONObject(i) ?: return@mapNotNull null
            val number = ep.optInt("episode_number", i + 1)
            newEpisode("$mainUrl/tv/$id?season=$season&episode=$number") {
                this.name = ep.optString("name").ifBlank { "Episode $number" }
                this.season = season
                this.episode = number
                this.posterUrl = tmdbImage(ep.optString("still_path"))
                this.description = ep.optString("overview").ifBlank { null }
                this.runTime = ep.optInt("runtime", 0).takeIf { it > 0 }
            }
        }
    }

    private fun toSearchResponse(obj: JSONObject, kind: String?): SearchResponse? {
        val id = obj.optInt("id", 0)
        if (id <= 0) return null
        val mediaType = obj.optString("media_type").ifBlank {
            when {
                kind == "movie" -> "movie"
                obj.has("first_air_date") -> "tv"
                obj.has("release_date") -> "movie"
                else -> "tv"
            }
        }
        val isTv = mediaType == "tv"
        val title = obj.optString("title").ifBlank { obj.optString("name") }
            .ifBlank { obj.optString("original_title") }
            .ifBlank { obj.optString("original_name") }
            .trim()
        if (title.isBlank() || title.all { it.isDigit() }) return null
        val href = "$mainUrl/${if (isTv) "tv" else "movie"}/$id"
        val date = obj.optString("release_date").ifBlank { obj.optString("first_air_date") }
        val vote = obj.optDouble("vote_average", 0.0)
        val poster = tmdbImage(obj.optString("poster_path"))
        val year = date.take(4).toIntOrNull()
        return if (isTv) {
            newTvSeriesSearchResponse(title, href, TvType.TvSeries) {
                this.posterUrl = poster
                this.year = year
                if (vote in 0.1..10.0) this.score = Score.from10(vote)
            }
        } else {
            newMovieSearchResponse(title, href, TvType.Movie) {
                this.posterUrl = poster
                this.year = year
                if (vote in 0.1..10.0) this.score = Score.from10(vote)
            }
        }
    }

    private fun tmdbImage(path: String?, size: String = "w500"): String? {
        if (path.isNullOrBlank()) return null
        if (path.startsWith("http")) return path
        return "https://image.tmdb.org/t/p/$size/${path.trimStart('/')}"
    }

    companion object {
        private const val PLAYER_URL = "https://player.cinezo.live"
        // Backend proxy player.cinezo.live (rotasi domain — lihat spec extractor-pipeline).
        private const val FLIKHUB_API = "https://proxy1.flikhub.net"
        private const val YENIME_API = "https://proxy.yenime.net"
        private const val PUNKFLIX_API = "https://punkflix.net"
        private const val USER_AGENT =
            "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
        // Key platform sesuai frontend ArrowTV (/api/platform?platform=<key>&type=movie|tv)
        private val PLATFORM_KEYS = setOf(
            "netflix", "prime", "disney", "apple", "hulu", "hbo", "paramount", "peacock", "crunchyroll", "starz", "amc"
        )
    }
}
