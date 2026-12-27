package com.indo

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.LoadResponse.Companion.addAniListId
import com.lagradost.cloudstream3.LoadResponse.Companion.addMalId
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.loadExtractor
import com.lagradost.cloudstream3.utils.newExtractorLink

class Otakudesu : MainAPI() {
    override var mainUrl = "https://otakudesu.blog"
    override var name = "Otakudesu"
    override val hasMainPage = true
    override var lang = "id"
    override val hasDownloadSupport = true
    override val supportedTypes = setOf(TvType.Anime, TvType.AnimeMovie, TvType.OVA)

    private val ua = mapOf(
        "User-Agent" to "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36",
        "Accept-Language" to "id-ID,id;q=0.9,en-US;q=0.8"
    )

    override val mainPage = mainPageOf(
        "$mainUrl/ongoing-anime/page/" to "Anime Ongoing",
        "$mainUrl/complete-anime/page/" to "Anime Completed",
        "$mainUrl/genres/action/page/" to "Action",
        "$mainUrl/genres/comedy/page/" to "Comedy",
        "$mainUrl/genres/drama/page/" to "Drama",
        "$mainUrl/genres/ecchi/page/" to "Ecchi",
        "$mainUrl/genres/horror/page/" to "Horror",
        "$mainUrl/genres/romance/page/" to "Romance"
    )

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        // Genre page: /genres/<name>/ (page 1) dan /genres/<name>/page/<n>/ (page>1)
        // Ongoing/complete: /ongoing-anime/page/<n> (redirect page 1 ke /ongoing-anime/ tapi ikut redirect)
        val url = if (request.data.contains("/genres/")) {
            if (page <= 1) request.data.removeSuffix("page/") else "${request.data}$page/"
        } else {
            request.data + page
        }
        val document = app.get(url, headers = ua).document

        // Struktur 1 (ongoing/complete): div.venz > ul > li
        val venzItems = document.select("div.venz > ul > li").mapNotNull { el ->
            val a = el.selectFirst("a[href]") ?: return@mapNotNull null
            val href = a.attr("href").ifBlank { null } ?: return@mapNotNull null
            val title = el.selectFirst("h2.jdlflm")?.text()?.trim()
                ?: a.attr("title").ifBlank { null } ?: return@mapNotNull null
            val poster = el.selectFirst("div.thumbz > img")?.attr("src")?.ifBlank { null }
            val epText = el.selectFirst("div.epz")?.text()?.trim() ?: ""
            val epNum = Regex("(\\d+)").find(epText)?.groupValues?.getOrNull(1)?.toIntOrNull()
            newAnimeSearchResponse(title, href, TvType.Anime) {
                this.posterUrl = poster
                addSub(epNum)
            }
        }.distinctBy { it.url }

        val home = if (venzItems.isNotEmpty()) {
            venzItems
        } else {
            // Struktur 2 (genre archive): .col-anime-con
            document.select(".col-anime-con").mapNotNull { el ->
                val titleLink = el.selectFirst(".col-anime-title a[href]") ?: return@mapNotNull null
                val href = titleLink.attr("href").ifBlank { null } ?: return@mapNotNull null
                val title = titleLink.text().trim().ifBlank { null } ?: return@mapNotNull null
                val poster = el.selectFirst(".col-anime-cover img")?.attr("src")?.ifBlank { null }
                val epText = el.selectFirst(".col-anime-eps")?.text()?.trim() ?: ""
                val epNum = Regex("(\\d+)").find(epText)?.groupValues?.getOrNull(1)?.toIntOrNull()
                newAnimeSearchResponse(title, href, TvType.Anime) {
                    this.posterUrl = poster
                    if (epNum != null) addSub(epNum)
                }
            }.distinctBy { it.url }
        }
        return newHomePageResponse(request.name, home)
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val document = app.get("$mainUrl/?s=$query&post_type=anime", headers = ua).document
        return document.select("ul.chivsrc > li").mapNotNull { el ->
            val a = el.selectFirst("h2 > a") ?: return@mapNotNull null
            val href = a.attr("href").ifBlank { null } ?: return@mapNotNull null
            val title = a.text().trim().ifBlank { null } ?: return@mapNotNull null
            val poster = el.selectFirst("img")?.attr("src")?.ifBlank { null }
            newAnimeSearchResponse(title, href, TvType.Anime) { this.posterUrl = poster }
        }
    }

    override suspend fun load(url: String): LoadResponse {
        val document = app.get(url, headers = ua).document

        val title = document.selectFirst("div.infozingle > p:nth-child(1) > span")
            ?.ownText()?.replace(":", "")?.trim()
            ?: document.selectFirst("h1")?.text()?.trim()
            ?: throw ErrorLoadingException("Title not found")

        val poster = document.selectFirst("div.fotoanime > img")?.attr("src")?.ifBlank { null }
        val description = document.select("div.sinopc > p").text().trim()
        val genres = document.select("div.infozingle > p:nth-child(11) > span > a").map { it.text() }
        val statusText = document.selectFirst("div.infozingle > p:nth-child(6) > span")
            ?.ownText()?.replace(":", "")?.trim() ?: ""
        val status = if (statusText.contains("Ongoing", true)) ShowStatus.Ongoing else ShowStatus.Completed
        val year = Regex("\\d, (\\d*)").find(
            document.select("div.infozingle > p:nth-child(9) > span").text()
        )?.groupValues?.get(1)?.toIntOrNull()

        // Episode list — Otakudesu: div.episodelist[1] (index 1 = daftar episode, bukan batch)
        val episodeLists = document.select("div.episodelist")
        val episodeList = if (episodeLists.size > 1) episodeLists[1] else episodeLists.firstOrNull()
        val episodes = episodeList?.select("ul > li")?.mapNotNull { li ->
            val a = li.selectFirst("a") ?: return@mapNotNull null
            val href = a.attr("href").ifBlank { null } ?: return@mapNotNull null
            val name = a.text().trim().ifBlank { null } ?: return@mapNotNull null
            val ep = Regex("Episode\\s?(\\d+)", RegexOption.IGNORE_CASE).find(name)?.groupValues?.getOrNull(1)?.toIntOrNull()
            newEpisode(href) { this.name = name; this.episode = ep }
        }?.reversed() ?: emptyList()

        val tracker = APIHolder.getTracker(listOf(title), TrackerType.getTypes(TvType.Anime), year, true)
        return newAnimeLoadResponse(title, url, TvType.Anime) {
            engName = title
            posterUrl = tracker?.image ?: poster
            backgroundPosterUrl = tracker?.cover
            this.year = year
            addEpisodes(DubStatus.Subbed, episodes)
            showStatus = status
            plot = description
            this.tags = genres
            addMalId(tracker?.malId)
            addAniListId(tracker?.aniId?.toIntOrNull())
        }
    }

    private suspend fun resolveDesuLink(url: String): String? {
        return try {
            val resp = app.get(url, headers = ua, allowRedirects = false)
            resp.headers["location"]?.ifBlank { null }
        } catch (e: Exception) { null }
    }

    // Beberapa host (mis. letsupload.io/<file>.mp4) punya ekstensi .mp4 tapi
    // halamannya HTML landing page, bukan file media → ExoPlayer 3003.
    // Cek Content-Type (HEAD, fallback GET tanpa membaca body) sebelum emit.
    private suspend fun isHtmlLandingPage(url: String): Boolean {
        val uaStr = ua["User-Agent"].orEmpty()
        return try {
            val client = app.baseClient
            fun probe(method: String): String? {
                val builder = okhttp3.Request.Builder().url(url).header("User-Agent", uaStr)
                if (method == "HEAD") builder.head() else builder.get()
                val resp = client.newCall(builder.build()).execute()
                resp.use { r ->
                    if (!r.isSuccessful && r.code != 206) return null
                    return r.header("Content-Type")?.lowercase()
                }
            }
            val ct = probe("HEAD") ?: probe("GET")
            !ct.isNullOrBlank() && (ct.contains("text/html") || ct.contains("application/xhtml"))
        } catch (_: Exception) {
            false
        }
    }

    override suspend fun loadLinks(data: String, isCasting: Boolean, subtitleCallback: (SubtitleFile) -> Unit, callback: (ExtractorLink) -> Unit): Boolean {
        val document = app.get(data, headers = ua).document

        document.select("div.download li").forEach { li ->
            val qualityText = li.selectFirst("strong")?.text() ?: ""
            val quality = when {
                qualityText.contains("1080") -> Qualities.P1080.value
                qualityText.contains("720")  -> Qualities.P720.value
                qualityText.contains("480")  -> Qualities.P480.value
                qualityText.contains("360")  -> Qualities.P360.value
                qualityText.contains("240")  -> Qualities.P240.value
                else -> Qualities.Unknown.value
            }

            li.select("a[href]").forEach { a ->
                val href = a.attr("href").ifBlank { null } ?: return@forEach
                val serverName = a.text().trim().ifBlank { "Download" }

                val realUrl = if (href.contains("link.desustream.com")) {
                    resolveDesuLink(href) ?: return@forEach
                } else href

                val fixedUrl = fixUrl(realUrl)
                val lowerUrl = fixedUrl.lowercase()

                // Hanya bypass extractor kalau memang link media langsung.
                // Pixeldrain/KrakenFiles biasanya butuh extractor (halaman, bukan file stream langsung).
                val isDirectCandidate =
                    Regex("\\.(mp4|mkv|webm|m3u8)(\\?|$)", RegexOption.IGNORE_CASE).containsMatchIn(fixedUrl) ||
                    lowerUrl.contains("pixeldrain.com/api/file/")
                val isDirectMedia = isDirectCandidate && !isHtmlLandingPage(fixedUrl)

                if (isDirectMedia) {
                    callback(newExtractorLink(name, serverName, fixedUrl) {
                        this.quality = quality
                        this.referer = data
                    })
                } else {
                    when {
                        lowerUrl.contains("pixeldrain.com") -> {
                            val pdId = Regex("pixeldrain\\.com/(?:u|api/file|d)/(\\w+)")
                                .find(fixedUrl)
                                ?.groupValues
                                ?.getOrNull(1)
                            if (pdId != null) {
                                // Emis link media langsung ke /api/file/<id> agar CloudStream
                                // tidak me-rute ke built-in "PixelDrain" extractor yang error.
                                callback(newExtractorLink(name, serverName, "https://pixeldrain.com/api/file/$pdId") {
                                    this.quality = quality
                                    this.referer = "https://pixeldrain.com/"
                                    this.headers = mapOf("User-Agent" to ua["User-Agent"].orEmpty())
                                })
                            } else {
                                loadExtractor(fixedUrl, data, subtitleCallback, callback)
                            }
                        }

                        lowerUrl.contains("krakenfiles.com") -> {
                            try {
                                val kfDoc = app.get(fixedUrl).document
                                val streamUrl = kfDoc
                                    .selectFirst("source[src*=krakencloud], source[type=video/mp4]")
                                    ?.attr("src")
                                    ?.ifBlank { null }

                                if (streamUrl != null) {
                                    callback(newExtractorLink("KrakenFiles", serverName, streamUrl) {
                                        this.quality = quality
                                        this.referer = fixedUrl
                                    })
                                } else {
                                    loadExtractor(fixedUrl, data, subtitleCallback, callback)
                                }
                            } catch (_: Exception) {
                                loadExtractor(fixedUrl, data, subtitleCallback, callback)
                            }
                        }

                        else -> loadExtractor(fixedUrl, data, subtitleCallback, callback)
                    }
                }
            }
        }

        return true
    }

}
