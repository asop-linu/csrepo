package com.indo

import com.lagradost.cloudstream3.*
import com.lagradost.cloudstream3.utils.AppUtils.tryParseJson
import com.lagradost.cloudstream3.utils.ExtractorLink
import com.lagradost.cloudstream3.utils.Qualities
import com.lagradost.cloudstream3.utils.newExtractorLink
import com.lagradost.nicehttp.JsonAsString
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.spec.ECPoint
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPublicKeySpec
import java.security.interfaces.ECPublicKey
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import java.io.ByteArrayOutputStream
import java.math.BigInteger
import java.net.URLEncoder
import java.util.*

class MovieBox : MainAPI() {
    override var mainUrl = "https://officialmoviebox.com"
    private val apiBase = "https://h5-api.aoneroom.com"
    private val site = "officialmoviebox.com"
    private val ua = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36"
    // Ranking base aoneroom (digunakan sebagai base filter genre lokal, mis. Horor)
    private val HORROR_RANKING_ID = "872031290915189720"

    override var name = "MovieBox"
    override val hasMainPage = true
    override var lang = "id"
    override val hasDownloadSupport = true
    override val supportedTypes = setOf(TvType.Movie, TvType.TvSeries, TvType.Anime)

    private var bearerToken: String? = null

    // aoneroom play/v2 signing state (ECDH P-256 + HKDF sign key + per-request HMAC)
    private var playKid: String? = null
    private var playSignKey: ByteArray? = null
    private var playServerTime: Long = 0
    private var playExpiresAt: Long = 0

    override val mainPage = mainPageOf(
        "home:Trending Movies" to "Trending",
        "home:Trending Drama" to "Trending Drama",
        "home:Trending Indonesian Movies" to "Trending Indonesia",
        "home:K-Drama" to "K-Drama",
        "genre-horror" to "Horor"
    )

    private val baseHeaders = mapOf(
        "Accept" to "application/json",
        "User-Agent" to ua,
        "X-Client-Info" to "{\"timezone\":\"Asia/Jakarta\"}"
    )

    private fun clientTimeToken(): String {
        val ts = (System.currentTimeMillis() / 1000).toInt()
        val rev = ts.toString().reversed()
        val md5 = MessageDigest.getInstance("MD5").digest(rev.toByteArray())
            .joinToString("") { "%02x".format(it) }
        return "$ts,$md5"
    }

    private suspend fun apiGetWithToken(path: String): String {
        val headers = baseHeaders + mapOf(
            "Authorization" to "",
            "X-Request-Lang" to "en",
            "X-Client-Token" to clientTimeToken()
        )
        return app.get("$apiBase$path", headers = headers, referer = "$mainUrl/").text
    }

    private suspend fun getBearerToken(): String {
        bearerToken?.let { return it }
        val headers = baseHeaders + mapOf(
            "Authorization" to "",
            "X-Request-Lang" to "en",
            "X-Client-Token" to clientTimeToken()
        )
        val resp = app.get("$apiBase/wefeed-h5api-bff/home?host=$site", headers = headers, referer = "$mainUrl/")
        val xUser = resp.headers["x-user"] ?: ""
        val token = tryParseJson<Map<String, Any?>>(xUser)?.get("token")?.toString()
        if (!token.isNullOrBlank()) {
            bearerToken = token
        }
        return bearerToken ?: ""
    }

    private fun detailPathFromUrl(url: String): String {
        return url.substringBefore("?").substringAfterLast("/")
    }

    private fun toTvType(subjectType: Int?): TvType = when (subjectType) {
        2 -> TvType.Anime
        3 -> TvType.TvSeries
        else -> TvType.Movie
    }

    private fun toInt(v: Any?): Int? = when (v) {
        is Int -> v
        is Long -> v.toInt()
        is Double -> v.toInt()
        is Float -> v.toInt()
        is String -> v.toIntOrNull()
        else -> null
    }

    private val subjectCache = mutableMapOf<String, Map<String, Any?>>()

    private fun cacheSubjects(items: List<Map<String, Any?>>) {
        items.forEach { s ->
            val path = s["detailPath"]?.toString()?.takeIf { it.isNotBlank() } ?: return@forEach
            subjectCache[path] = s
        }
    }

    private fun toSubjectList(raw: String): List<Map<String, Any?>> {
        val root = tryParseJson<Map<String, Any?>>(raw) ?: return emptyList()
        val data = root["data"] as? Map<*, *> ?: return emptyList()
        val list = (data["subjectList"] as? List<*>)
            ?: (data["items"] as? List<*>)
            ?: (data["list"] as? List<*>)
            ?: return emptyList()
        val items = list.mapNotNull { it as? Map<String, Any?> }
        cacheSubjects(items)
        return items
    }

    private fun toSearchResponseFromSubject(s: Map<String, Any?>): SearchResponse? {
        val path = s["detailPath"]?.toString()?.ifBlank { null } ?: return null
        val title = s["title"]?.toString()?.ifBlank { null } ?: return null
        val subjectType = toInt(s["subjectType"])
        val tvType = toTvType(subjectType)
        val cover = (s["cover"] as? Map<*, *>)?.get("url")?.toString()
        val imdbRating = s["imdbRatingValue"]?.toString()?.toDoubleOrNull()

        return when (tvType) {
            TvType.TvSeries -> newTvSeriesSearchResponse(title, "$mainUrl/moviesDetail/$path", TvType.TvSeries) {
                this.posterUrl = cover
                this.score = Score.from10(imdbRating)
            }
            TvType.Anime -> newAnimeSearchResponse(title, "$mainUrl/moviesDetail/$path", TvType.Anime) {
                this.posterUrl = cover
                this.score = Score.from10(imdbRating)
            }
            else -> newMovieSearchResponse(title, "$mainUrl/moviesDetail/$path", TvType.Movie) {
                this.posterUrl = cover
                this.score = Score.from10(imdbRating)
            }
        }
    }

    private fun subjectsFromHome(titleHint: String): List<Map<String, Any?>> {
        return emptyList() // filled by caller via cache; kept for structure
    }

    override suspend fun getMainPage(page: Int, request: MainPageRequest): HomePageResponse {
        val key = request.data
        if (key.startsWith("genre-")) {
            val genre = key.removePrefix("genre-")
            // Ambil dari home operatingList lalu filter genre lokal.
            val raw = apiGetWithToken("/wefeed-h5api-bff/home?host=$site")
            val root = tryParseJson<Map<String, Any?>>(raw)
            val data = root?.get("data") as? Map<*, *> ?: return newHomePageResponse(request.name, emptyList())
            val ops = data["operatingList"] as? List<*> ?: emptyList<Any?>()
            val all = mutableListOf<Map<String, Any?>>()
            for (op in ops) {
                val m = op as? Map<*, *> ?: continue
                val subs = m["subjects"] as? List<*> ?: continue
                all.addAll(subs.mapNotNull { it as? Map<String, Any?> })
            }
            cacheSubjects(all)
            val items = all
                .filter { (it["genre"]?.toString() ?: "").contains(genre, ignoreCase = true) }
                .mapNotNull { toSearchResponseFromSubject(it) }
                .distinctBy { it.url }
            return newHomePageResponse(request.name, items)
        }

        if (key.startsWith("home:")) {
            val hint = key.removePrefix("home:").trim()
            val raw = apiGetWithToken("/wefeed-h5api-bff/home?host=$site")
            val root = tryParseJson<Map<String, Any?>>(raw)
            val data = root?.get("data") as? Map<*, *> ?: return newHomePageResponse(request.name, emptyList())
            val ops = data["operatingList"] as? List<*> ?: emptyList<Any?>()
            val matched = mutableListOf<Map<String, Any?>>()
            // Pass 1: title match
            for (op in ops) {
                val m = op as? Map<*, *> ?: continue
                val title = m["title"]?.toString().orEmpty()
                if (!title.contains(hint, ignoreCase = true)) continue
                val subs = m["subjects"] as? List<*> ?: continue
                matched.addAll(subs.mapNotNull { it as? Map<String, Any?> })
            }
            // Pass 2: kalau hint tidak ketemu, ambil block SUBJECTS_MOVIE pertama yang belum dipakai
            if (matched.isEmpty()) {
                for (op in ops) {
                    val m = op as? Map<*, *> ?: continue
                    val type = m["type"]?.toString().orEmpty()
                    if (!type.contains("SUBJECT", ignoreCase = true)) continue
                    val subs = m["subjects"] as? List<*> ?: continue
                    val list = subs.mapNotNull { it as? Map<String, Any?> }
                    if (list.isNotEmpty()) { matched.addAll(list); break }
                }
            }
            cacheSubjects(matched)
            val items = matched.mapNotNull { toSearchResponseFromSubject(it) }.distinctBy { it.url }
            return newHomePageResponse(request.name, items)
        }

        // fallback: ranking-list (param shape baru)
        val rankingId = key
        val raw = apiGetWithToken("/wefeed-h5api-bff/ranking-list/content?id=$rankingId&page=$page&perPage=12")
        val items = toSubjectList(raw)
            .mapNotNull { toSearchResponseFromSubject(it) }
            .distinctBy { it.url }

        return newHomePageResponse(request.name, items)
    }

    override suspend fun search(query: String): List<SearchResponse> {
        val token = getBearerToken()
        if (token.isNotBlank()) {
            val headers = baseHeaders + mapOf(
                "Content-Type" to "application/json",
                "Authorization" to "Bearer $token",
                "X-Request-Lang" to "en"
            )
            val allItems = mutableListOf<Map<String, Any?>>()
            var page = 1
            val maxPages = 10
            var hasMore = true

            while (page <= maxPages && hasMore) {
                val body = """{"keyword":"$query","page":$page,"perPage":28,"subjectType":0}"""
                val raw = app.post("$apiBase/wefeed-h5api-bff/subject/search", json = JsonAsString(body), headers = headers, referer = "$mainUrl/").text ?: ""
                val root = tryParseJson<Map<String, Any?>>(raw)
                val data = root?.get("data") as? Map<*, *> ?: break
                val pager = data["pager"] as? Map<*, *>
                hasMore = pager?.get("hasMore") as? Boolean ?: false
                val items = data["items"] as? List<*> ?: emptyList<Any>()
                if (items.isEmpty()) break
                allItems.addAll(items.mapNotNull { it as? Map<String, Any?> })
                page++
            }

            if (allItems.isNotEmpty()) {
                return allItems
                    .distinctBy { it["detailPath"]?.toString() }
                    .filter { it["detailPath"]?.toString()?.isNotBlank() == true }
                    .mapNotNull { toSearchResponseFromSubject(it) }
            }
        }

        // Fallback: ambil dari home feed lalu filter lokal.
        val raw = runCatching { apiGetWithToken("/wefeed-h5api-bff/home?host=$site") }.getOrNull().orEmpty()
        val root = tryParseJson<Map<String, Any?>>(raw)
        val data = root?.get("data") as? Map<*, *>
        val ops = data?.get("operatingList") as? List<*> ?: emptyList<Any?>()
        val pools = mutableListOf<Map<String, Any?>>()
        for (op in ops) {
            val m = op as? Map<*, *> ?: continue
            val subs = m["subjects"] as? List<*> ?: continue
            pools.addAll(subs.mapNotNull { it as? Map<String, Any?> })
        }
        cacheSubjects(pools)

        return pools
            .distinctBy { it["detailPath"]?.toString() }
            .filter { (it["title"]?.toString() ?: "").contains(query, ignoreCase = true) }
            .mapNotNull { toSearchResponseFromSubject(it) }
    }

    // /detail diblokir untuk non-browser (403); ambil metadata subject dari ranking-list
    // yang sudah mengandung detailPath + field lengkap.
    private suspend fun findSubjectByDetailPath(detailPath: String): Map<String, Any?>? {
        subjectCache[detailPath]?.let { return it }

        // Home feed (paling stabil) - isi cache dari semua blok.
        runCatching {
            val raw = apiGetWithToken("/wefeed-h5api-bff/home?host=$site")
            val root = tryParseJson<Map<String, Any?>>(raw)
            val data = root?.get("data") as? Map<*, *> ?: return@runCatching
            val ops = data["operatingList"] as? List<*> ?: return@runCatching
            val all = mutableListOf<Map<String, Any?>>()
            for (op in ops) {
                val m = op as? Map<*, *> ?: continue
                val subs = m["subjects"] as? List<*> ?: continue
                all.addAll(subs.mapNotNull { it as? Map<String, Any?> })
            }
            cacheSubjects(all)
        }
        subjectCache[detailPath]?.let { return it }

        // Fallback: ranking-list (param baru), skip key non-ranking.
        val rankingIds = mainPage.map { it.data }
            .filterNot { it.startsWith("genre-") || it.startsWith("home:") }
            .distinct()
        for (id in rankingIds) {
            for (page in 1..3) {
                val raw = runCatching {
                    apiGetWithToken("/wefeed-h5api-bff/ranking-list/content?id=$id&page=$page&perPage=20")
                }.getOrNull() ?: break
                val root = tryParseJson<Map<String, Any?>>(raw)
                val data = root?.get("data") as? Map<*, *> ?: break
                val items = (data["items"] as? List<*>)?.mapNotNull { it as? Map<String, Any?> }.orEmpty()
                cacheSubjects(items)
                val hit = items.firstOrNull { it["detailPath"]?.toString() == detailPath }
                if (hit != null) return hit
                val hasMore = (data["pager"] as? Map<*, *>)?.get("hasMore") as? Boolean ?: false
                if (!hasMore || items.isEmpty()) break
            }
        }

        // Fallback: cari via search (slug -> kata kunci), lalu cocokkan detailPath persis.
        val keyword = detailPath.substringBeforeLast("-").replace("-", " ").trim()
        if (keyword.isNotBlank()) {
            val token = getBearerToken()
            if (token.isNotBlank()) {
                val headers = baseHeaders + mapOf(
                    "Content-Type" to "application/json",
                    "Authorization" to "Bearer $token",
                    "X-Request-Lang" to "en"
                )
                for (page in 1..3) {
                    val body = """{"keyword":"$keyword","page":$page,"perPage":28,"subjectType":0}"""
                    val raw = runCatching {
                        app.post("$apiBase/wefeed-h5api-bff/subject/search", json = JsonAsString(body), headers = headers, referer = "$mainUrl/").text
                    }.getOrNull() ?: break
                    val root = tryParseJson<Map<String, Any?>>(raw)
                    val data = root?.get("data") as? Map<*, *> ?: break
                    val items = (data["items"] as? List<*>)?.mapNotNull { it as? Map<String, Any?> }.orEmpty()
                    cacheSubjects(items)
                    val hit = items.firstOrNull { it["detailPath"]?.toString() == detailPath }
                    if (hit != null) return hit
                    val hasMore = (data["pager"] as? Map<*, *>)?.get("hasMore") as? Boolean ?: false
                    if (!hasMore || items.isEmpty()) break
                }
            }
        }
        return subjectCache[detailPath]
    }

    override suspend fun load(url: String): LoadResponse {
        val detailPath = detailPathFromUrl(url)
        val subject = findSubjectByDetailPath(detailPath) ?: throw ErrorLoadingException("Subject not found")

        val title = subject["title"]?.toString() ?: throw ErrorLoadingException("Title not found")
        val subjectId = subject["subjectId"]?.toString().orEmpty()
        val tvType = toTvType(toInt(subject["subjectType"]))
        val imdbRating = subject["imdbRatingValue"]?.toString()?.toDoubleOrNull()
        val plot = subject["description"]?.toString()
        val poster = (subject["cover"] as? Map<*, *>)?.get("url")?.toString()
        val tags = subject["genre"]?.toString()?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() }.orEmpty()
        val year = subject["releaseDate"]?.toString()?.take(4)?.toIntOrNull()

        val seasonInfo = subject["season"] as? Map<*, *>
        val maxEp = toInt(seasonInfo?.get("maxEp")) ?: 0
        val se = toInt(seasonInfo?.get("se"))?.takeIf { it > 0 } ?: 1
        val isSeries = tvType == TvType.TvSeries || tvType == TvType.Anime

        if (isSeries && maxEp > 1) {
            val episodes = (1..maxEp).map { ep ->
                newEpisode("$mainUrl/movies/$detailPath?id=$subjectId&type=/movie/detail&detailSe=$se&detailEp=$ep&lang=en") {
                    this.season = se
                    this.episode = ep
                    this.name = "Episode $ep"
                }
            }
            return newTvSeriesLoadResponse(title, url, tvType, episodes) {
                this.posterUrl = poster
                this.plot = plot
                this.tags = tags
                this.year = year
                this.score = Score.from10(imdbRating)
            }
        }

        val playUrl = "$mainUrl/movies/$detailPath?id=$subjectId&type=/movie/detail&detailSe=$se&detailEp=1&lang=en"
        if (isSeries) {
            return newTvSeriesLoadResponse(title, url, tvType, listOf(newEpisode(playUrl) {
                this.season = se
                this.episode = 1
                this.name = "Episode 1"
            })) {
                this.posterUrl = poster
                this.plot = plot
                this.tags = tags
                this.year = year
                this.score = Score.from10(imdbRating)
            }
        }

        return newMovieLoadResponse(title, url, tvType, playUrl) {
            this.posterUrl = poster
            this.plot = plot
            this.tags = tags
            this.year = year
            this.score = Score.from10(imdbRating)
        }
    }

    // ---- aoneroom play/v2 signing (mirip SPA officialmoviebox.com) ----

    private suspend fun ensurePlaySession() {
        if (playSignKey != null && System.currentTimeMillis() / 1000 < playExpiresAt - 60) return

        val kpg = KeyPairGenerator.getInstance("EC")
        kpg.initialize(ECGenParameterSpec("secp256r1"))
        val kp = kpg.generateKeyPair()
        val pubB64 = base64UrlNoPad(kp.public.encoded)

        val resp = app.post(
            "$apiBase/wefeed-h5api-bff/play/crypto/session",
            json = JsonAsString("{\"v\":1,\"client_public_key\":\"$pubB64\"}"),
            headers = baseHeaders + mapOf("X-Client-Token" to clientTimeToken(), "Referer" to "$mainUrl/")
        ).text ?: ""
        val root = tryParseJson<Map<String, Any?>>(resp) ?: return
        val crypto = root["crypto"] as? Map<*, *> ?: return
        playKid = crypto["kid"]?.toString()
        val salt = base64UrlNoPadDecode(crypto["salt"]?.toString() ?: "")
        val serverPubRaw = base64UrlNoPadDecode(crypto["server_public_key"]?.toString() ?: "")
        playServerTime = (crypto["server_time"]?.toString() ?: "0").toLong()
        playExpiresAt = (crypto["expires_at"]?.toString() ?: "0").toLong()

        val x = BigInteger(1, serverPubRaw.copyOfRange(1, 33))
        val y = BigInteger(1, serverPubRaw.copyOfRange(33, 65))
        val ecParams = (kp.public as ECPublicKey).params
        val serverPub = KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(ECPoint(x, y), ecParams))
        val ka = KeyAgreement.getInstance("ECDH")
        ka.init(kp.private)
        ka.doPhase(serverPub, true)
        val shared = ka.generateSecret()

        val info = "[\"wefeed-play-sign\",1,\"${playKid}\",\"$site\"]".toByteArray(Charsets.UTF_8)
        playSignKey = hkdfSha256(shared, salt, info, 32)
    }

    private fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val prk = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(salt, "HmacSHA256")) }.doFinal(ikm)
        val out = ByteArray(length)
        var t = ByteArray(0)
        var i = 1
        var off = 0
        while (off < length) {
            val md = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(prk, "HmacSHA256")) }
            val input = t + info + byteArrayOf(i.toByte())
            t = md.doFinal(input)
            val n = minOf(length - off, t.size)
            t.copyInto(out, off, 0, n)
            off += n
            i++
        }
        return out
    }

    private fun signQuery(pairs: List<Pair<String, String>>, keyId: String, requestId: String, version: String, timestamp: String): String {
        val sorted = pairs.sortedBy { it.first }
        val ba = ByteArrayOutputStream()
        fun u32(n: Int) = byteArrayOf(
            (n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte()
        )
        ba.write("wefeed-play-sign-v1".toByteArray(Charsets.UTF_8))
        ba.write(u32(sorted.size))
        for ((k, v) in sorted) {
            val kb = k.toByteArray(Charsets.UTF_8)
            val vb = v.toByteArray(Charsets.UTF_8)
            ba.write(u32(kb.size)); ba.write(kb)
            ba.write(u32(vb.size)); ba.write(vb)
        }
        ba.write(u32(keyId.length)); ba.write(keyId.toByteArray(Charsets.UTF_8))
        ba.write(u32(requestId.length)); ba.write(requestId.toByteArray(Charsets.UTF_8))
        ba.write(u32(version.length)); ba.write(version.toByteArray(Charsets.UTF_8))
        ba.write(u32(timestamp.length)); ba.write(timestamp.toByteArray(Charsets.UTF_8))
        val sig = Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(playSignKey ?: ByteArray(0), "HmacSHA256")) }.doFinal(ba.toByteArray())
        return base64UrlNoPad(sig)
    }

    private fun base64UrlNoPad(bytes: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(bytes)

    private fun base64UrlNoPadDecode(s: String): ByteArray {
        var t = s
        while (t.length % 4 != 0) t += "="
        return Base64.getUrlDecoder().decode(t)
    }

    private fun fingerprint(detailPath: String): String {
        val d = "{\"g\":[\"Google Inc. (Google)\",\"ANGLE (Google, Vulkan 1.3.0 (SwiftShader Device (SwiftShader) (0x0000C0DE)), SwiftShader driver)\"],\"h\":4,\"m\":8,\"s\":[1920,1080],\"t\":\"Asia/Jakarta\",\"l\":[\"id\",\"en\"],\"p\":\"Linux x86_64\",\"w\":false,\"c\":[\"\",true],\"a\":{}}"
        return base64UrlNoPad(
            "{\"v\":1,\"d\":$d,\"e\":{},\"url\":\"https://$mainUrl/movies/$detailPath\",\"pId\":\"ssr-movieboxId\"}"
                .toByteArray(Charsets.UTF_8)
        )
    }

    private suspend fun playV2Links(
        subjectId: String,
        se: String,
        ep: String,
        detailPath: String,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        ensurePlaySession()
        val kid = playKid ?: return false

        val q = "subjectId=$subjectId&se=$se&ep=$ep&detailPath=${URLEncoder.encode(detailPath, "UTF-8")}&streamSignType=1"
        val ts = playServerTime.toString()
        val rid = base64UrlNoPad(SecureRandom().generateSeed(16))
        val pairs = listOf(
            "subjectId" to subjectId,
            "se" to se,
            "ep" to ep,
            "detailPath" to detailPath,
            "streamSignType" to "1"
        )
        val sig = signQuery(pairs, kid, rid, "1", ts)
        val headers = baseHeaders + mapOf(
            "X-Client-Token" to clientTimeToken(),
            "X-Play-Key-Id" to kid,
            "X-Play-Request-Id" to rid,
            "X-Play-Sign-Version" to "1",
            "X-Play-Timestamp" to ts,
            "X-Play-Signature" to sig,
            "X-Play-Fingerprint" to fingerprint(detailPath),
            "X-Source" to "",
            "X-Request-Lang" to "en",
            "Referer" to "$mainUrl/movies/$detailPath"
        )

        val raw = app.get("$apiBase/wefeed-h5api-bff/subject/play/v2?$q", headers = headers).text ?: ""
        val root = tryParseJson<Map<String, Any?>>(raw) ?: return false
        if (root["code"] != 0) return false
        val data = root["data"] as? Map<*, *> ?: return false
        val streams = mutableListOf<Map<String, *>>()
        for (key in listOf("streams", "hls", "dash")) {
            (data[key] as? List<*>)?.mapNotNull { it as? Map<String, *> }?.let { streams.addAll(it) }
        }
        val found = streams.isNotEmpty()
        streams.forEach { item ->
            val u = item["url"]?.toString() ?: return@forEach
            if (!u.startsWith("http")) return@forEach
            val res = item["resolutions"]?.toString()
            callback(newExtractorLink(name, res.orEmpty().ifBlank { "Auto" }, u) {
                this.quality = qualityFor(res ?: "", u)
                this.referer = "https://$site/"
                this.headers = mapOf("User-Agent" to ua, "Referer" to "https://$site/")
            })
        }
        return found
    }

    private fun qualityFor(res: String, url: String): Int {
        val s = "$res $url"
        return when {
            s.contains("1080", ignoreCase = true) -> Qualities.P1080.value
            s.contains("720", ignoreCase = true) -> Qualities.P720.value
            s.contains("480", ignoreCase = true) -> Qualities.P480.value
            s.contains("360", ignoreCase = true) -> Qualities.P360.value
            else -> Qualities.Unknown.value
        }
    }

    override suspend fun loadLinks(
        data: String,
        isCasting: Boolean,
        subtitleCallback: (SubtitleFile) -> Unit,
        callback: (ExtractorLink) -> Unit
    ): Boolean {
        val detailPath = detailPathFromUrl(data)
        val subjectId = Regex("[?&](?:sid|id)=([^&]+)").find(data)?.groupValues?.getOrNull(2) ?: ""
        if (subjectId.isBlank()) return false
        var se = Regex("[?&](?:se|detailSe)=(\\d+)").find(data)?.groupValues?.getOrNull(1) ?: "0"
        var ep = Regex("[?&](?:ep|detailEp)=(\\d+)").find(data)?.groupValues?.getOrNull(1) ?: "0"

        if (se == "0" && ep == "0") {
            se = "1"; ep = "1"
        }

        val configs = mutableListOf(Pair(se, ep))
        if (se == "1" && ep == "1") configs.add(Pair("0", "0"))
        else configs.add(Pair("1", "1"))

        var found = false
        for ((curSe, curEp) in configs) {
            if (playV2Links(subjectId, curSe, curEp, detailPath, callback)) {
                found = true
                break
            }
        }
        return found
    }
}
