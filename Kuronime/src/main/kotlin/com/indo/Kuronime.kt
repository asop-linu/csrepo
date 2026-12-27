package com.indo

import com.fasterxml.jackson.annotation.JsonProperty
import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.LoadResponse.Companion.addAniListId
import com.lagradost.cloudstream3.LoadResponse.Companion.addMalId
import com.lagradost.cloudstream3.extractors.helper.AesHelper
import com.lagradost.cloudstream3.utils.AppUtils.tryParseJson
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.ExtractorLinkType
import com.lagradost.cloudstream3.utils.M3u8Helper
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.getQualityFromName
import com.lagradost.cloudstream3.utils.loadExtractor
import com.lagradost.cloudstream3.utils.newExtractorLink
import com.lagradost.nicehttp.RequestBodyTypes
import kotlinx.coroutines.runBlocking
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.RequestBody.Companion.toRequestBody
import java.net.URI
import java.util.regex.PatternSyntaxException

class Kuronime : MainAPI() {
    override var mainUrl = "https://kuronime.sbs"
    override var name = "Kuronime"
    override val hasMainPage = true
    override var lang = "id"
    override val hasDownloadSupport = true
    override val supportedTypes = setOf(TvType.Anime, TvType.AnimeMovie, TvType.OVA)

    private var animekuUrl = "https://animeku.org"

    companion object {
        const val KEY = "3&!Z0M,VIZ;dZW=="
    }

    // Homepage with paginated new episodes
    override val mainPage = mainPageOf(
        "$mainUrl/page/" to "Episode Terbaru",
        "$mainUrl/ongoing-anime/page/" to "Sedang Tayang (Ongoing)",
        "$mainUrl/anime/page/" to "Daftar Anime",
        "$mainUrl/genres/action/page/" to "Action",
        "$mainUrl/genres/horror/page/" to "Horor",
        "$mainUrl/genres/drama/page/" to "Drama",
        "$mainUrl/genres/fantasy/page/" to "Fantasy",
        "$mainUrl/genres/romance/page/" to "Romance",
        "$mainUrl/genres/comedy/page/" to "Komedi"
    )

    private fun episodeToAnimeUrl(url: String): String {
        val path = url.trimEnd('/').substringAfterLast("/")
        val withoutPrefix = if (path.startsWith("nonton-")) path.removePrefix("nonton-") else path
        val slug = try {
            Regex("-episode-\\d+.*$", RegexOption.IGNORE_CASE).replace(withoutPrefix, "")
        } catch (_: PatternSyntaxException) {
            val idx = withoutPrefix.indexOf("-episode-", ignoreCase = true)
            if (idx != -1) withoutPrefix.substring(0, idx) else withoutPrefix
        }
        return "$mainUrl/anime/$slug/"
    }

    private fun cleanPosterUrl(url: String?): String? {
        val raw = url?.trim()?.ifBlank { null } ?: return null
        return when {
            raw.startsWith("//") -> "https:$raw"
            raw.startsWith("http") -> raw
            else -> fixUrlNull(raw) ?: raw
        }
    }

    private fun parseCard(article: org.jsoup.nodes.Element): SearchResponse? {
        // New layout: article.group > a.block[href] + h3 title + img + EP badge
        val a = article.selectFirst("a.block[href]") ?: article.selectFirst("a[href]") ?: return null
        val href = a.attr("href").ifBlank { null } ?: return null
        if (href.contains("/genres/") || href.contains("/page/")) return null

        val title = article.selectFirst("h3 a")?.text()?.trim()?.ifBlank { null }
            ?: article.selectFirst("h3")?.text()?.trim()?.ifBlank { null }
            ?: a.attr("aria-label").trim().ifBlank { null }
            ?: article.selectFirst("img[alt]")?.attr("alt")?.trim()?.ifBlank { null }
            ?: return null

        val poster = cleanPosterUrl(
            article.selectFirst("img[src]")?.attr("src")?.ifBlank { null }
                ?: article.selectFirst("img[data-src]")?.attr("data-src")?.ifBlank { null }
        )

        val epText = article.selectFirst("span[title*='Episode']")?.text()?.trim()
            ?: article.select("span").firstOrNull { it.text().contains("EP", true) }?.text()?.trim()
            ?: ""
        val epNum = Regex("""(\d+)""").find(epText)?.groupValues?.getOrNull(1)?.toIntOrNull()

        val animeUrl = when {
            href.contains("/anime/") -> fixUrl(href)
            href.contains("episode-", true) || href.contains("nonton-", true) -> episodeToAnimeUrl(href)
            else -> fixUrl(href)
        }

        return newAnimeSearchResponse(title, animeUrl, TvType.Anime) {
            this.posterUrl = poster
            addSub(epNum)
        }
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val document = app.get(request.data + page).document

        // New layout uses article.group; keep legacy selectors as fallback.
        val items = document.select("article.group").mapNotNull { parseCard(it) }
            .ifEmpty {
                document.select("article.bsu").mapNotNull { article ->
                    val bsux = article.selectFirst("div.bsux") ?: return@mapNotNull null
                    val a = bsux.selectFirst("a[href]") ?: return@mapNotNull null
                    val href = a.attr("href").ifBlank { null } ?: return@mapNotNull null
                    val t = bsux.selectFirst("div.bsuxtt h2")?.text()?.trim() ?: return@mapNotNull null
                    val poster = cleanPosterUrl(
                        a.selectFirst("div.limit img[itemprop=image]")?.attr("src")?.ifBlank { null }
                            ?: a.selectFirst("div.limit img")?.attr("src")?.ifBlank { null }
                    )
                    val epText = a.selectFirst("div.bt div.ep")?.text()?.trim() ?: ""
                    val epNum = Regex("(\\d+)").find(epText)?.groupValues?.getOrNull(1)?.toIntOrNull()
                    newAnimeSearchResponse(t, episodeToAnimeUrl(href), TvType.Anime) {
                        this.posterUrl = poster
                        addSub(epNum)
                    }
                }
            }
            .distinctBy { it.url }

        return newHomePageResponse(request.name, items)
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val document = app.get("$mainUrl/?s=$query").document
        val newCards = document.select("article.group").mapNotNull { parseCard(it) }
        if (newCards.isNotEmpty()) return newCards.distinctBy { it.url }

        return document.select("article.bs, article.bsu").mapNotNull { article ->
            val bsux = article.selectFirst("div.bsx, div.bsux") ?: article
            val a = bsux.selectFirst("a[href]") ?: return@mapNotNull null
            val href = a.attr("href").ifBlank { null } ?: return@mapNotNull null

            val title = a.attr("title").trim().ifBlank { null }
                ?: bsux.selectFirst("div.bsuxtt h2, div.tt h2, h2")?.text()?.trim()?.ifBlank { null }
                ?: return@mapNotNull null

            val poster = cleanPosterUrl(
                a.selectFirst("img[itemprop=image]")?.let { it.attr("src").ifBlank { it.attr("data-src") } }
                    ?: a.selectFirst("img:not([src*=controls-play])")?.let { it.attr("src").ifBlank { it.attr("data-src") } }
                    ?: a.selectFirst("div.limit img")?.attr("src")?.ifBlank { null }
            )

            val epText = a.selectFirst("div.bt div.ep")?.text()?.trim() ?: ""
            val epNum = Regex("(\\d+)").find(epText)?.groupValues?.getOrNull(1)?.toIntOrNull()

            val animeUrl = if (href.contains("/anime/")) fixUrl(href) else episodeToAnimeUrl(href)

            newAnimeSearchResponse(title, animeUrl, TvType.Anime) {
                this.posterUrl = poster
                addSub(epNum)
            }
        }.distinctBy { it.url }
    }

    override suspend fun load(url: String): LoadResponse {
        val animeUrl = if (url.contains("/anime/")) url else episodeToAnimeUrl(url)
        val document = app.get(animeUrl).document

        val title = document.selectFirst("h1.entry-title")?.text()?.trim()
            ?: document.selectFirst("h1")?.text()?.trim()
            ?: throw ErrorLoadingException("Title not found")

        val cleanTitle = title
            .replace(Regex("\\s*Subtitle Indonesia.*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*Sub\\s*Indo.*", RegexOption.IGNORE_CASE), "")
            .trim()

        val poster = document.selectFirst("div.ime img, div.thumb img")?.let { img ->
            img.attr("data-src").ifBlank { null } ?: img.attr("src").ifBlank { null }
        } ?: document.selectFirst("meta[property=og:image]")?.attr("content")?.ifBlank { null }

        val description = document.selectFirst("div.synp p, div.entry-content p")?.text()?.trim()
            ?: document.selectFirst("meta[name=description]")?.attr("content")

        val genres = document.select("div.genxed a, a[href*=/genres/]")
            .map { it.text().trim() }
            .filter { it.isNotBlank() }

        // Episodes: current DOM uses <ol><li data-episode="N"><a href="/<slug>-episode-N-subtitle-indonesia">.
        // Accept both the structured list and the legacy/JSON-slug anchors.
        val episodes = document.select("li[data-episode] a[href], a[href*=-episode-]").mapNotNull { a ->
            val href = a.attr("href").ifBlank { null } ?: return@mapNotNull null
            val epText = a.text().trim()
            val epNum = a.closest("li[data-episode]")?.attr("data-episode")?.toIntOrNull()
                ?: Regex("episode-(\\d+)", RegexOption.IGNORE_CASE).find(href)
                    ?.groupValues?.getOrNull(1)?.toIntOrNull()
                ?: Regex("(\\d+)").find(epText)?.groupValues?.getOrNull(1)?.toIntOrNull()
            newEpisode(fixUrl(href)) {
                this.name = epNum?.let { "Episode $it" } ?: epText.ifBlank { "Episode" }
                this.episode = epNum
            }
        }.distinctBy { it.data }.sortedBy { it.episode }

        return newAnimeLoadResponse(cleanTitle, animeUrl, TvType.Anime) {
            engName = cleanTitle
            posterUrl = poster
            backgroundPosterUrl = poster
            plot = description
            this.tags = genres.distinct()
            addEpisodes(DubStatus.Subbed, episodes)
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val req = app.get(data)
        val realUrl = req.url
        val slug = realUrl.trimEnd('/').substringAfterLast("/").ifBlank {
            data.trimEnd('/').substringAfterLast("/")
        }
        if (slug.isBlank()) return false

        // Ambil CSRF token (set cookie XSRF-TOKEN) lalu POST stream API terenkripsi.
        val cookieHeader = req.cookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
        val csrfRes = runCatching {
            app.get(
                "$mainUrl/api/v1/csrf-token",
                headers = mapOf(
                    "Accept" to "application/json",
                    "X-Requested-With" to "XMLHttpRequest",
                    "Cookie" to cookieHeader,
                    "Referer" to realUrl,
                    "User-Agent" to "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
                ),
                referer = realUrl
            )
        }.getOrNull()
        val allCookies = (req.cookies + (csrfRes?.cookies ?: emptyMap()))
        val cookieStr = allCookies.entries.joinToString("; ") { "${it.key}=${it.value}" }
        val xsrf = allCookies.entries.firstOrNull { it.key.contains("xsrf", true) }?.value?.let { urlDecode(it) } ?: ""

        val enc = KuroCrypto()
        val body = """{"k":"${enc.publicKeyB64()}"}"""
        val streamRaw = runCatching {
            app.post(
                "$mainUrl/api/v1/episodes/$slug/stream",
                requestBody = body.toRequestBody(RequestBodyTypes.JSON.toMediaTypeOrNull()),
                headers = mapOf(
                    "Accept" to "application/json",
                    "Content-Type" to "application/json",
                    "Origin" to mainUrl,
                    "Referer" to realUrl,
                    "X-Requested-With" to "XMLHttpRequest",
                    "Cookie" to cookieStr,
                    "X-XSRF-TOKEN" to xsrf,
                    "User-Agent" to "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"
                ),
                referer = realUrl
            ).text
        }.getOrNull() ?: return false

        val streamJson = enc.decryptIfNeeded(streamRaw, "stream") ?: streamRaw
        val obj = runCatching { org.json.JSONObject(streamJson) }.getOrNull() ?: return false

        var found = false
        val m3u8 = obj.optString("url").takeIf { it.isNotBlank() && it.startsWith("http") }
        if (m3u8 != null) {
            val headers = mapOf("Referer" to "$mainUrl/", "Origin" to mainUrl, "User-Agent" to "Mozilla/5.0")
            runCatching {
                M3u8Helper.generateM3u8(this.name, m3u8, "$mainUrl/", headers = headers).forEach { callback(it); found = true }
            }.onFailure {
                callback(newExtractorLink(this.name, "${this.name} VIP", m3u8, ExtractorLinkType.M3U8) {
                    this.referer = "$mainUrl/"
                    this.quality = Qualities.Unknown.value
                })
                found = true
            }
        }

        // Mirrors (embed hosts)
        val mirrors = obj.optJSONArray("mirrors")
        if (mirrors != null) {
            for (i in 0 until mirrors.length()) {
                val m = mirrors.optJSONObject(i) ?: continue
                val host = m.optString("host").lowercase()
                val label = m.optString("name").ifBlank { host }
                val sources = m.optJSONArray("sources")
                val qualityName = sources?.optJSONObject(0)?.optString("label") ?: ""
                // resolve mirror URL via API
                if (sources != null) {
                    for (j in 0 until sources.length()) {
                        val sObj = sources.optJSONObject(j) ?: continue
                        val qLabel = sObj.optString("label").ifBlank { qualityName }
                        val mirrorUrl = resolveMirror(slug, host, qLabel, realUrl, cookieStr, xsrf)
                        if (!mirrorUrl.isNullOrBlank()) {
                            loadFixedExtractor(mirrorUrl, qLabel, "$mainUrl/", subtitleCallback, callback)
                            found = true
                        }
                    }
                }
            }
        }

        // Embeds langsung dari response
        val embeds = obj.optJSONArray("embeds")
        if (embeds != null) {
            for (i in 0 until embeds.length()) {
                val e = embeds.optJSONObject(i) ?: continue
                val url = e.optString("url").ifBlank { e.optString("src") }
                if (url.isNullOrBlank()) continue
                val q = e.optString("label").ifBlank { e.optString("quality") }
                loadFixedExtractor(url, q, "$mainUrl/", subtitleCallback, callback)
                found = true
            }
        }

        // Blogger endpoint
        val blogger = obj.optJSONObject("blogger")
        val bloggerEndpoint = blogger?.optString("endpoint")?.takeIf { it.isNotBlank() && it.startsWith("http") }
        if (bloggerEndpoint != null) {
            runCatching {
                val bRes = app.get(bloggerEndpoint, headers = mapOf("Accept" to "application/json", "Referer" to realUrl, "User-Agent" to "Mozilla/5.0")).text
                val bObj = runCatching { org.json.JSONObject(bRes) }.getOrNull()
                val srcs = bObj?.optJSONArray("sources")
                if (srcs != null) {
                    for (i in 0 until srcs.length()) {
                        val so = srcs.optJSONObject(i) ?: continue
                        val link = so.optString("link").ifBlank { so.optString("src") }
                        if (link.isNullOrBlank()) continue
                        val lab = so.optString("label").ifBlank { "Blogger" }
                        callback(newExtractorLink(this.name, "${this.name} $lab", link, if (link.contains(".m3u8")) ExtractorLinkType.M3U8 else ExtractorLinkType.VIDEO) {
                            this.referer = "$mainUrl/"
                            this.quality = getQualityFromName(lab)
                        })
                        found = true
                    }
                }
            }
        }

        return found
    }

    private fun urlDecode(s: String): String = try { java.net.URLDecoder.decode(s, "UTF-8") } catch (_: Exception) { s }

    private suspend fun resolveMirror(slug: String, host: String, label: String, referer: String, cookieStr: String, xsrf: String): String? {
        val enc = KuroCrypto()
        val body = """{"kind":"embed","host":"$host","label":"$label","k":"${enc.publicKeyB64()}"}"""
        val raw = runCatching {
            app.post(
                "$mainUrl/api/v1/episodes/$slug/mirror",
                requestBody = body.toRequestBody(RequestBodyTypes.JSON.toMediaTypeOrNull()),
                headers = mapOf(
                    "Accept" to "application/json",
                    "Content-Type" to "application/json",
                    "Origin" to mainUrl,
                    "Referer" to referer,
                    "X-Requested-With" to "XMLHttpRequest",
                    "Cookie" to cookieStr,
                    "X-XSRF-TOKEN" to xsrf,
                    "User-Agent" to "Mozilla/5.0"
                ),
                referer = referer
            ).text
        }.getOrNull() ?: return null
        val json = enc.decryptIfNeeded(raw, "mirror") ?: raw
        val obj = runCatching { org.json.JSONObject(json) }.getOrNull() ?: return null
        val url = obj.optString("url").takeIf { it.startsWith("https://") } ?: return null
        return url
    }

    private suspend fun loadFixedExtractor(
        url: String?,
        quality: String?,
        referer: String?,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ) {
        loadExtractor(url ?: return, referer, subtitleCallback) { link ->
            runBlocking {
                callback.invoke(
                    newExtractorLink(link.name, link.name, link.url, link.type) {
                        this.referer = link.referer
                        this.headers = link.headers
                        this.extractorData = link.extractorData
                        this.quality = getQualityFromName(quality)
                    }
                )
            }
        }
    }

    private fun String.toJsonFormat(): String {
        return if (this.startsWith("\"")) {
            this.substringAfter("\"").substringBeforeLast("\"").replace("\\\"", "\"")
        } else this
    }

    private fun getBaseUrl(url: String): String {
        return URI(url).let { "${it.scheme}://${it.host}" }
    }

    data class Servers(
        @JsonProperty("src") val src: String? = null,
        @JsonProperty("mirror") val mirror: String? = null,
    )

    data class Sources(
        @JsonProperty("src") var src: String? = null,
    )

    data class Mirrors(
        @JsonProperty("embed") val embed: Map<String, Map<String, String>> = emptyMap(),
    )
}

private class KuroCrypto {
    private val keyPair = java.security.KeyPairGenerator.getInstance("EC").apply {
        initialize(java.security.spec.ECGenParameterSpec("secp256r1"))
    }.generateKeyPair()
    private val pubRaw: ByteArray = (keyPair.public as java.security.interfaces.ECPublicKey).let { pk ->
        val p = pk.w
        val x = p.affineX.toByteArray().takeLast(32).toByteArray().pad32()
        val y = p.affineY.toByteArray().takeLast(32).toByteArray().pad32()
        byteArrayOf(0x04) + x + y
    }

    fun publicKeyB64(): String = b64u(pubRaw)

    fun decryptIfNeeded(raw: String, purpose: String): String? {
        val obj = runCatching { org.json.JSONObject(raw) }.getOrNull() ?: return null
        if (obj.optInt("v") != 1 || !obj.has("k") || !obj.has("n") || !obj.has("c")) return null
        return runCatching { decrypt(obj, purpose) }.getOrNull()
    }

    private fun decrypt(obj: org.json.JSONObject, purpose: String): String {
        val serverPub = b64uDec(obj.getString("k"))
        val iv = b64uDec(obj.getString("n"))
        val ct = b64uDec(obj.getString("c"))

        val ecSpec = java.security.spec.ECParameterSpec(
            java.security.spec.EllipticCurve(
                java.security.spec.ECFieldFp(java.math.BigInteger("FFFFFFFF00000001000000000000000000000000FFFFFFFFFFFFFFFFFFFFFFFF", 16)),
                java.math.BigInteger("FFFFFFFF00000001000000000000000000000000FFFFFFFFFFFFFFFFFFFFFFFC", 16),
                java.math.BigInteger("5AC635D8AA3A93E7B3EBBD55769886BC651D06B0CC53B0F63BCE3C3E27D2604B", 16)
            ),
            java.security.spec.ECPoint(
                java.math.BigInteger("6B17D1F2E12C4247F8BCE6E563A440F277037D812DEB33A0F4A13945D898C296", 16),
                java.math.BigInteger("4FE342E2FE1A7F9B8EE7EB4A7C0F9E162BCE33576B315ECECBB6406837BF51F5", 16)
            ),
            java.math.BigInteger("FFFFFFFF00000000FFFFFFFFFFFFFFFFBCE6FAADA7179E84F3B9CAC2FC632551", 16),
            1
        )
        val point = java.security.spec.ECPoint(
            java.math.BigInteger(1, serverPub.copyOfRange(1, 33)),
            java.math.BigInteger(1, serverPub.copyOfRange(33, 65))
        )
        val serverKey = java.security.KeyFactory.getInstance("EC")
            .generatePublic(java.security.spec.ECPublicKeySpec(point, ecSpec))

        val ka = javax.crypto.KeyAgreement.getInstance("ECDH")
        ka.init(keyPair.private)
        ka.doPhase(serverKey, true)
        val secret = ka.generateSecret()

        val info = "kuro-response-v1:$purpose".toByteArray(Charsets.UTF_8)
        val key = hkdfSha256(secret, pubRaw, info, 32)

        val cipher = javax.crypto.Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            javax.crypto.Cipher.DECRYPT_MODE,
            javax.crypto.spec.SecretKeySpec(key, "AES"),
            javax.crypto.spec.GCMParameterSpec(128, iv)
        )
        cipher.updateAAD("v1:$purpose".toByteArray(Charsets.UTF_8))
        return String(cipher.doFinal(ct), Charsets.UTF_8)
    }

    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, len: Int): ByteArray {
        val mac = javax.crypto.Mac.getInstance("HmacSHA256")
        mac.init(javax.crypto.spec.SecretKeySpec(salt, "HmacSHA256"))
        val prk = mac.doFinal(ikm)
        mac.init(javax.crypto.spec.SecretKeySpec(prk, "HmacSHA256"))
        mac.update(info)
        mac.update(0x01.toByte())
        val t1 = mac.doFinal()
        return t1.copyOf(len)
    }

    private fun b64u(bytes: ByteArray): String = android.util.Base64.encodeToString(bytes, android.util.Base64.URL_SAFE or android.util.Base64.NO_PADDING or android.util.Base64.NO_WRAP)
    private fun b64uDec(s: String): ByteArray {
        val fixed = s.replace('-', '+').replace('_', '/')
        val pad = when (fixed.length % 4) { 2 -> "=="; 3 -> "="; else -> "" }
        return android.util.Base64.decode(fixed + pad, android.util.Base64.DEFAULT)
    }
    private fun ByteArray.pad32(): ByteArray = if (size >= 32) copyOfRange(size - 32, size) else ByteArray(32 - size) + this
}
