package com.indo

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.loadExtractor
import com.lagradost.cloudstream3.utils.newExtractorLink
import com.lagradost.nicehttp.JsonAsString
import org.json.JSONObject
import org.jsoup.nodes.Element
import java.net.URLEncoder

open class MuviproBase : MainAPI() {
    override var mainUrl = "https://alternatif2.wgfilm21.net"
    override var name = "WGFilm21"
    override val hasMainPage = true
    override var lang = "id"
    override val hasDownloadSupport = true
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries)

    private val siteUrl = "https://alternatif2.wgfilm21.net"

    override val mainPage = mainPageOf(
        "$mainUrl/" to "Film Terbaru",
        "$siteUrl/tv/" to "Series TV",
        "$siteUrl/category/box-office/" to "Box Office",
        "$siteUrl/category/anime/" to "Anime",
        "$siteUrl/category/action/" to "Action",
        "$siteUrl/category/horror/" to "Horor",
        "$siteUrl/category/comedy/" to "Komedi",
        "$siteUrl/category/romance/" to "Romance",
        "$siteUrl/category/thriller/" to "Thriller",
        "$siteUrl/country/indonesia/" to "Indonesia",
        "$siteUrl/country/korea/" to "Korea"
    )

    private val userAgent = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/137.0.0.0 Safari/537.36"

    private fun headers(ref: String = "$siteUrl/") = mapOf(
        "User-Agent" to userAgent,
        "Referer" to ref
    )

    private fun isArticle(el: Element): Boolean =
        el.selectFirst("h2.entry-title a, a.gmr-slide-titlelink, a[itemprop=url], div.gmr-item-modulepost a[href]") != null

    private fun toSearchResponse(el: Element): SearchResponse? {
        val link = el.selectFirst("h2.entry-title a, a.gmr-slide-titlelink, a[itemprop=url], div.gmr-item-modulepost a[href]")
            ?: return null
        val href = fixUrlNull(link.attr("href").ifBlank { null }) ?: return null
        if (href.contains("/page/") || href.contains("/category/") || href.contains("/year/") ||
            href.contains("/quality/") || href.contains("/country/") || href.contains("/tag/") ||
            href.contains("wp-content") || href.contains("/feed") || href.contains("/author/")) return null

        val title = el.selectFirst("h2.entry-title")?.text()?.trim()
            ?.ifBlank { null }
            ?: el.selectFirst("div.gmr-slide-title a")?.text()?.trim()?.ifBlank { null }
            ?: link.text().trim().ifBlank { null }
            ?: link.attr("title").removePrefix("Permalink to: ").removePrefix("Permalink ke: ").trim().ifBlank { null }
            ?: return null

        val poster: String? = el.selectFirst("img[data-src], img[data-lazy-src], img[src]")?.let { img ->
            val raw = img.attr("data-src").ifBlank { img.attr("data-lazy-src") }.ifBlank { img.attr("src") }
            when {
                raw.isBlank() || raw.startsWith("data:") -> null
                raw.startsWith("//") -> "https:$raw"
                else -> fixUrlNull(raw) ?: raw
            }
        }

        return newMovieSearchResponse(title, href, TvType.Movie) {
            this.posterUrl = poster
        }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val base = request.data.trimEnd('/')
        val url = if (page <= 1) "$base/" else "$base/page/$page/"
        val doc = app.get(url, headers = headers()).document
        val items = doc.select("article.item, article.item-infinite, div.gmr-item-modulepost, div.gmr-slider-content")
            .filter(::isArticle)
            .mapNotNull(::toSearchResponse)
            .distinctBy { it.url }
        return newHomePageResponse(request.name, items)
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val q = URLEncoder.encode(query.trim(), "UTF-8")
        val doc = app.get("$siteUrl/?s=$q", headers = headers()).document
        return doc.select("article.item, article.item-infinite, div.gmr-item-modulepost, div.gmr-slider-content")
            .filter(::isArticle)
            .mapNotNull(::toSearchResponse)
            .distinctBy { it.url }
    }

    override suspend fun load(url: String): LoadResponse {
        val doc = app.get(url, headers = headers(url)).document
        val title = doc.selectFirst("h1.entry-title")?.text()?.trim()?.ifBlank { null }
            ?: doc.selectFirst("meta[property=og:title]")?.attr("content")?.trim()?.ifBlank { null }
            ?: throw ErrorLoadingException("Title not found")
        val poster: String? = doc.selectFirst("meta[property=og:image]")?.attr("content")?.ifBlank { null }
            ?: doc.selectFirst("div.gmr-movie-data img[data-src], div.gmr-movie-data img[src]")?.let { img ->
                img.attr("data-src").ifBlank { img.attr("src") }
            }?.ifBlank { null }
        val fixedPoster = when {
            poster.isNullOrBlank() || poster.startsWith("data:") -> null
            poster.startsWith("//") -> "https:$poster"
            else -> fixUrlNull(poster) ?: poster
        }
        val plot = doc.selectFirst("div.entry-content > p")?.text()?.trim()?.ifBlank { null }
            ?: doc.selectFirst("meta[name=description]")?.attr("content")?.ifBlank { null }
        val year = doc.selectFirst("a[href*='/year/']")?.text()?.trim()?.toIntOrNull()
            ?: Regex("\\b(19\\d{2}|20\\d{2})\\b").find(title)?.groupValues?.get(1)?.toIntOrNull()
        val tags = (doc.select("div.gmr-moviedata a[href*='/category/'], div.gmr-movie-data a[href*='/category/']")
            .map { it.text().trim() } + doc.select("a[href*='/country/']").map { it.text().trim() })
            .filter { it.isNotBlank() }
            .distinct()
            .take(12)

        // Serial TV halaman detail hanya menampilkan daftar episode (player ada di /eps/...).
        val isSeries = url.contains("/tv/") || doc.selectFirst("a[href*='/eps/']") != null
        if (!isSeries) {
            return newMovieLoadResponse(title, url, TvType.Movie, url) {
                this.posterUrl = fixedPoster
                this.plot = plot
                this.year = year
                this.tags = tags
            }
        }

        val episodes = doc.select("a[href*='/eps/']").mapNotNull { a ->
            val epHref = a.attr("href").trim()
            val epUrl = fixUrlNull(epHref) ?: return@mapNotNull null
            val slug = epHref.substringAfter("/eps/", "").trim('/')
            if (slug.isBlank() || slug.contains("?")) return@mapNotNull null
            val epText = a.text().trim()
            val season = Regex("""S(\d+)""", RegexOption.IGNORE_CASE).find(epText)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: Regex("""season-(\d+)""", RegexOption.IGNORE_CASE).find(epHref)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: 1
            val episode = Regex("""Eps?\s*(\d+)""", RegexOption.IGNORE_CASE).find(epText)?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: Regex("""episode-(\d+)""", RegexOption.IGNORE_CASE).find(epHref)?.groupValues?.getOrNull(1)?.toIntOrNull()
            newEpisode(epUrl) {
                this.name = epText.ifBlank { episode?.let { "Episode $it" } ?: "Episode" }
                this.season = season
                this.episode = episode
            }
        }.distinctBy { it.data }
            .sortedWith(compareBy({ it.season ?: 0 }, { it.episode ?: 0 }))

        val finalEpisodes = episodes.ifEmpty {
            listOf(newEpisode(url) {
                this.name = "Episode 1"
                this.season = 1
                this.episode = 1
            })
        }

        return newTvSeriesLoadResponse(title, url, TvType.TvSeries, finalEpisodes) {
            this.posterUrl = fixedPoster
            this.plot = plot
            this.year = year
            this.tags = tags
        }
    }

    // P.A.C.K.E.R unpacker (deterministik, tanpa mengeksekusi JS).
    private fun unpackPackedJs(html: String): String? {
        val start = html.indexOf("eval(function(p,a,c,k,e,d)")
        if (start < 0) return null
        val match = Regex(
            """\}\('((?:[^'\\]|\\.)*)',(\d+),(\d+),'((?:[^'\\]|\\.)*)'\.split\('\|'\)"""
        ).find(html, start) ?: return null
        val packed = match.groupValues[1]
            .replace("\\'", "'")
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
            .replace("\\n", "\n")
        val radix = match.groupValues[2].toIntOrNull() ?: return null
        val count = match.groupValues[3].toIntOrNull() ?: return null
        val words = match.groupValues[4].split("|")
        var result = packed
        for (index in count - 1 downTo 0) {
            val word = words.getOrNull(index) ?: continue
            if (word.isEmpty()) continue
            result = Regex("\\b${index.toString(radix)}\\b").replace(result) { word }
        }
        return result
    }

    private suspend fun extractAbyss(
        embedUrl: String,
        pageUrl: String,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val html = app.get(embedUrl, headers = headers(pageUrl)).text
        val enc = Regex("""datas\s*=\s*"([^"]+)"""").find(html)?.groupValues?.getOrNull(1) ?: return false
        val response = app.post(
            "https://enc-dec.app/api/dec-abyss",
            headers = mapOf(
                "User-Agent" to userAgent,
                "Content-Type" to "application/json",
                "Origin" to "https://abyssplayer.com",
                "Referer" to "https://abyssplayer.com/"
            ),
            json = JsonAsString(JSONObject().put("text", enc).toString())
        ).text
        val sources = JSONObject(response).optJSONObject("result")?.optJSONArray("sources") ?: return false
        var found = false
        for (i in 0 until sources.length()) {
            val item = sources.optJSONObject(i) ?: continue
            val url = item.optString("url")
            if (!url.startsWith("http")) continue
            val type = item.optString("type")
            val quality = when {
                type.contains("2160") || type.contains("4k") -> Qualities.P1080.value
                type.contains("1080") -> Qualities.P1080.value
                type.contains("720") -> Qualities.P720.value
                type.contains("480") -> Qualities.P480.value
                else -> Qualities.Unknown.value
            }
            callback(newExtractorLink("Abyss", "Abyss $type", url, type = ExtractorLinkType.VIDEO) {
                this.quality = quality
                this.referer = "https://abyssplayer.com/"
                this.headers = mapOf("Referer" to "https://abyssplayer.com/")
            })
            found = true
        }
        return found
    }

    private suspend fun extractStreamHg(
        embedUrl: String,
        pageUrl: String,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val first = app.get(embedUrl, headers = headers(pageUrl)).text
        val id = embedUrl.substringAfterLast("/").substringBefore("?")
        val target = if (embedUrl.contains("hgcloud") && first.length < 3000) {
            "https://audinifer.com/e/$id"
        } else embedUrl
        val html = if (target == embedUrl) first else app.get(target, headers = headers(embedUrl)).text
        val unpacked = unpackPackedJs(html) ?: return false
        val raw = listOf("hls4", "hls3", "hls2").firstNotNullOfOrNull { key ->
            Regex("""["']$key["']\s*:\s*["']([^"']+)["']""").find(unpacked)?.groupValues?.getOrNull(1)
        } ?: return false
        val hls = if (raw.startsWith("http")) raw else {
            "https://" + target.substringAfter("://").substringBefore("/") + raw
        }
        callback(newExtractorLink("StreamHG", "StreamHG HLS", hls) {
            this.referer = target
            this.headers = mapOf("Referer" to target)
            this.type = ExtractorLinkType.M3U8
        })
        return true
    }

    private suspend fun extractStreamOrigin(
        embedUrl: String,
        pageUrl: String,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val id = embedUrl.substringAfterLast("/").substringBefore("?")
        val api = "https://embedorigin.cc/app/v1/play/$id?embed=1"
        val json = JSONObject(app.get(api, headers = headers(pageUrl)).text)
        val origin = "https://embedorigin.cc"
        var found = false
        val hls = json.optString("hls")
        if (hls.startsWith("http")) {
            callback(newExtractorLink("Stream Origin", "Stream Origin HLS", hls) {
                this.referer = origin
                this.headers = mapOf("Referer" to origin)
                this.type = ExtractorLinkType.M3U8
            })
            found = true
        }
        val mp4 = json.optString("mp4")
        if (mp4.startsWith("http")) {
            callback(newExtractorLink("Stream Origin", "Stream Origin", mp4, type = ExtractorLinkType.VIDEO) {
                this.referer = origin
                this.headers = mapOf("Referer" to origin)
            })
            found = true
        }
        val subs = json.optJSONArray("subtitles")
        if (subs != null) {
            for (i in 0 until subs.length()) {
                val sub = subs.optJSONObject(i) ?: continue
                val rawSub = sub.optString("url").ifBlank { null } ?: continue
                val subUrl = if (rawSub.startsWith("http")) rawSub else "$origin$rawSub"
                subtitleCallback(newSubtitleFile(
                    sub.optString("label").ifBlank { "Indonesia" },
                    subUrl
                ))
            }
        }
        return found
    }

    // Player baru (embedpyrox, 4meplayer, dll.) belum punya ekstraktor bawaan.
    // Best-effort: baca HTML, unpack JS, ambil URL m3u8/mp4 yang tertanam.
    private suspend fun extractGeneric(
        embedUrl: String,
        pageUrl: String,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val html = try {
            app.get(embedUrl, headers = headers(pageUrl)).text
        } catch (_: Exception) {
            ""
        }
        val body = unpackPackedJs(html) ?: html
        val urls = Regex("""https?://[^"'\s<>]+\.(?:m3u8|mp4)(?:\?[^"'\s<>]*)?""", RegexOption.IGNORE_CASE)
            .findAll(body)
            .map { it.value.replace("\\/", "/") }
            .distinct()
            .toList()
        var found = false
        for (url in urls) {
            callback(newExtractorLink(
                "Embed",
                "Embed",
                url,
                type = if (url.contains(".m3u8", true)) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO
            ) {
                this.referer = embedUrl
                this.headers = mapOf("Referer" to embedUrl)
            })
            found = true
        }
        if (!found) {
            found = try {
                loadExtractor(embedUrl, pageUrl, subtitleCallback, callback)
            } catch (_: Exception) {
                false
            }
        }
        return found
    }



    private suspend fun extractVoe(
        embedUrl: String,
        pageUrl: String,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        // voe.sx sering redirect JS ke domain rotating (brittanytotalunder.com dll).
        // Ikuti redirect JS, lalu coba loadExtractor pada URL final.
        var target = embedUrl
        try {
            val html = app.get(embedUrl, headers = headers(pageUrl)).text
            val redir = Regex("""window\.location\.href\s*=\s*['"]([^'"]+)['"]""")
                .find(html)?.groupValues?.getOrNull(1)
            if (!redir.isNullOrBlank()) target = if (redir.startsWith("http")) redir else fixUrl(redir)
        } catch (_: Exception) { }

        var found = try { loadExtractor(target, pageUrl, subtitleCallback, callback) } catch (_: Exception) { false }
        if (!found && target != embedUrl) {
            found = try { loadExtractor(embedUrl, pageUrl, subtitleCallback, callback) } catch (_: Exception) { false }
        }
        // Fallback: cari media langsung dari halaman final.
        if (!found) {
            found = extractGeneric(target, pageUrl, subtitleCallback, callback)
        }
        return found
    }
    private suspend fun extractStreamAsia(
        embedUrl: String,
        pageUrl: String,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val html = try {
            app.get(embedUrl, headers = headers(pageUrl)).text
        } catch (_: Exception) {
            return false
        }
        val iframeSrc = Regex("""<iframe[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
            .find(html)?.groupValues?.getOrNull(1) ?: return false
        val full = if (iframeSrc.startsWith("http")) iframeSrc else "https://streamasia.live$iframeSrc"
        val uri = try { java.net.URI(full) } catch (_: Exception) { return false }
        val qs = uri.rawQuery.orEmpty()
        fun q(name: String): String? = Regex("""(?:^|&)${Regex.escape(name)}=([^&]*)""")
            .find(qs)?.groupValues?.getOrNull(1)?.let { java.net.URLDecoder.decode(it, "UTF-8") }
        val qvRaw = q("qv")
        var found = false
        val emitted = mutableSetOf<String>()
        suspend fun emit(label: String, path: String) {
            val url = when {
                path.startsWith("http") -> path
                path.startsWith("/") -> "https://streamasia.live$path"
                else -> return
            }
            if (!emitted.add(url)) return
            val quality = when {
                label.contains("1080") -> Qualities.P1080.value
                label.contains("720") -> Qualities.P720.value
                label.contains("480") -> Qualities.P480.value
                label.contains("360") -> Qualities.P360.value
                else -> Qualities.Unknown.value
            }
            callback(newExtractorLink(
                "StreamAsia",
                "StreamAsia $label",
                url,
                type = ExtractorLinkType.M3U8
            ) {
                this.referer = "https://streamasia.live/"
                this.quality = quality
                this.headers = mapOf("Referer" to "https://streamasia.live/")
            })
            found = true
        }
        if (!qvRaw.isNullOrBlank()) {
            try {
                val obj = JSONObject(qvRaw)
                val keys = obj.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    val v = obj.optString(k).orEmpty()
                    if (v.isNotBlank()) emit(k, v)
                }
            } catch (_: Exception) { }
        }
        if (!found) {
            val src = q("src")
            if (!src.isNullOrBlank()) emit(q("q").orEmpty().ifBlank { "Auto" }, src)
        }
        return found
    }
    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val firstDoc = app.get(data, headers = headers(data)).document
        val embeds = LinkedHashSet<String>()
        val host = "https://" + data.substringAfter("://").substringBefore("/")

        fun collect(page: Element) {
            page.select("iframe[src], iframe[data-src]").forEach { iframe ->
                val src = iframe.attr("src").ifBlank { iframe.attr("data-src") }.trim()
                val url = fixUrlNull(src.ifBlank { null }) ?: return@forEach
                if (!url.contains("googletagmanager") && !url.contains("facebook") &&
                    !url.contains("youtube.com/embed") && !url.contains("youtu.be")) {
                    embeds.add(url)
                }
            }
        }

        collect(firstDoc)

        // Sebagian halaman memuat player lewat AJAX per-tab (#p1..#pN).
        val postId = firstDoc.selectFirst(".muvipro_player_content[data-id]")
            ?.attr("data-id")?.ifBlank { null }
        if (postId != null) {
            val tabIds = firstDoc.select(".muvipro-player-tabs a[href^='#p'], .muvipro-player-tabs a[href*='#p']")
                .mapNotNull { a -> a.attr("href").substringAfter("#", "").ifBlank { null } }
                .distinct()
                .ifEmpty { listOf("p1") }
            for (tab in tabIds) {
                try {
                    val ajax = app.post(
                        "$host/wp-admin/admin-ajax.php",
                        headers = headers(data) + mapOf(
                            "Content-Type" to "application/x-www-form-urlencoded; charset=UTF-8",
                            "X-Requested-With" to "XMLHttpRequest",
                            "Origin" to host
                        ),
                        data = mapOf(
                            "action" to "muvipro_player_content",
                            "tab" to tab,
                            "post_id" to postId
                        )
                    ).text
                    Regex("""<iframe[^>]+src=["']([^"']+)["']""", RegexOption.IGNORE_CASE)
                        .findAll(ajax)
                        .forEach { match -> fixUrlNull(match.groupValues[1])?.let { embeds.add(it) } }
                } catch (_: Exception) {
                }
            }
        }

        // Sebagian lain memakai halaman server terpisah (?player=N).
        val serverPages = firstDoc.select(".muvipro-player-tabs a[href*='player=']")
            .mapNotNull { a -> fixUrlNull(a.attr("href").ifBlank { null }) }
            .distinct()
        for (pageUrl in serverPages) {
            try {
                collect(app.get(pageUrl, headers = headers(data)).document)
            } catch (_: Exception) {
            }
        }

        var found = false
        for (embed in embeds) {
            val ok = try {
                when {
                    embed.contains("streamasia") -> extractStreamAsia(embed, data, callback)
                    embed.contains("voe.sx") || embed.contains("voe.") -> extractVoe(embed, data, subtitleCallback, callback)
                    embed.contains("abyssplayer") || embed.contains("playhydrax") ||
                        embed.contains("abysscdn") -> extractAbyss(embed, data, callback)
                    embed.contains("hgcloud") || embed.contains("audinifer") ||
                        embed.contains("streamhg") -> extractStreamHg(embed, data, callback)
                    embed.contains("embedorigin") || embed.contains("streamorigin") ->
                        extractStreamOrigin(embed, data, subtitleCallback, callback)
                    else -> extractGeneric(embed, data, subtitleCallback, callback)
                }
            } catch (_: Exception) {
                false
            }
            if (ok) found = true
        }
        return found
    }
}

class WGFilm21 : MuviproBase()
