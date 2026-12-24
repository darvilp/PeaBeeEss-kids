package dev.peabeeess.tv

import org.junit.Assert.*
import org.junit.Test

class CatalogTest {
    private fun item(id: String, n: Int, rank: Int = n) = Video(id, "Title $n", "/virtual/$id", "series",
        "Series", "fullEpisode", "", "", 70, 0, rank = rank, season = 1, number = n)
    private val one = item("11", 1)
    private val two = item("12", 2)
    private val three = item("13", 3)
    private val stream = "https://urs.pbs.org/redirect/example/p/pbs-kids/"
    private fun html(data: String) = """<script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{$data}}}</script>"""
    private val entry = """"__typename":"PbsKidsVideo","title":"An original story","slug":"original","id":"11",
        "videoType":"fullEpisode","properties":[{"slug":"series","title":"Series"}]"""
    private fun watch(drm: String, uri: String = stream) = html(
        """"videoData":{$entry,"expiryDate":10,"mediaManagerAsset":{"season_number":2,"episode_number":10,$drm
            "videos":[{"profile":"hls-16x9-1080p","url":"$uri"}]}}""")

    @Test fun separateShowSlugAndPagePathAndDeduplicateEntries() {
        val video = """{$entry,"mediaManagerAsset":{"duration":120}}"""
        val listing = PbsCatalogSource.listing(html(""""pageData":{"bodyContentModules":[
            {"__typename":"PropertiesNavBannerCard","property":[{"slug":"series","title":"Series"}],
            "target":[{"uri":"series-page"}]},{"entries":[$video,$video]}]}"""))
        assertEquals("series", listing.shows.single().id)
        assertEquals("/videos/series-page", listing.shows.single().path)
        assertEquals(120, listing.videos.single().duration)
        assertEquals("/videos/watch/original/11", listing.videos.single().path)
    }

    @Test fun requireClearUnexpiredHlsAndCorrectIdentity() {
        val clear = """"drm_enabled":false,"""
        val resolved = PlaybackResolver.parse(watch(clear), one, 2)
        assertEquals(10, resolved.video.number)
        assertEquals(10000L, resolved.video.expires)
        assertEquals(stream, resolved.stream)
        assertNull(PlaybackResolver.parse(watch(clear), one, 10000).stream)
        assertNull(PlaybackResolver.parse(watch(""), one, 1).stream)
        assertNull(PlaybackResolver.parse(watch(""""drm_enabled":true,"""), one, 1).stream)
        assertNull(PlaybackResolver.parse(watch(clear, stream.replace("pbs.org", "pbs.org.invalid")), one, 1).stream)
        assertThrows(IllegalArgumentException::class.java) { PlaybackResolver.parse(watch(clear), two, 1) }
    }

    @Test fun acceptsOnlyPbsHlsRedirectsIncludingTheShortForm() {
        val clear = """"drm_enabled":false,"""
        val short = "https://urs.pbs.org/redirect/a_b-1/"
        assertEquals(short, PlaybackResolver.parse(watch(clear, short), one, 1).stream)
        assertNull(PlaybackResolver.parse(watch(clear, short), one, 10000).stream)
        assertNull(PlaybackResolver.parse(watch(""""drm_enabled":true,""", short), one, 1).stream)
        for (url in listOf(short.replace("https:", "http:"), short + "p/other/",
            short.replace("a_b-1", ".."), short.replace("a_b-1", "x%2Fy"),
            short.replace("org/", "org@other.example/"), short + "?url=other")) {
            assertNull(PlaybackResolver.parse(watch(clear, url), one, 1).stream)
        }
        for (key in listOf("fairplay_license", "widevine_license")) {
            val protected = watch(clear, short).replace("\"profile\"", "\"$key\":\"restricted\",\"profile\"")
            assertNull(PlaybackResolver.parse(protected, one, 1).stream)
        }
    }

    @Test fun sitemapAddsUnclassifiedTitlesWithoutStreams() {
        val xml = """<urlset xmlns:video="urn:test"><url><video:video>
            <video:title><![CDATA[Day & Night]]></video:title><video:live>no</video:live>
            <video:requires_subscription>no</video:requires_subscription>
            <video:player_loc>https://pbskids.org/videos/watch/virtual/42</video:player_loc>
            <video:expiration_date>1970-01-01T00:00:08.000Z</video:expiration_date>
            </video:video></url></urlset>"""
        val video = PbsCatalogSource.sitemap(xml).single()
        assertEquals("Day & Night", video.title)
        assertEquals(8000L, video.expires)
        assertTrue(video.allowed(Rules(), 1))
        assertFalse(video.allowed(Rules(hidden = setOf("x")), 1))
        assertFalse(video.allowed(Rules(full = true), 1))
        assertFalse(video.allowed(Rules(), 8000))
        assertTrue(PbsCatalogSource.sitemap(xml.replace(">no<", ">yes<")).isEmpty())
        assertThrows(IllegalArgumentException::class.java) { PbsCatalogSource.sitemap("<!DOCTYPE test>$xml") }
    }

    @Test fun searchStripsPunctuationAccentsAndSqlSyntax() {
        assertEquals("cats* cafe* night*", searchQuery("Cat’s Café + Night!?"))
        assertEquals("", searchQuery("'* --"))
    }

    @Test fun finiteAutoplayHonorsOrderScopeLimitsAndExpiry() {
        val list = listOf(three, one, two, one, one.copy(id = "clip", kind = "clip"),
            two.copy(id = "other", series = "other"), three.copy(id = "gone", expires = 1))
        assertEquals(listOf(one,two,three), playlist(list, one, Rules(), 2, 0))
        assertEquals(listOf(two,three), playlist(list, two, Rules(), 2, 0))
        assertEquals(listOf(two), playlist(list, two, Rules(), 2, 1))
        assertEquals(listOf(three), playlist(list, three, Rules(), 2, 0))
        assertTrue(playlist(list, two, Rules(hidden = setOf("series")), 2, 0).isEmpty())
        val clip = one.copy(kind = "clip")
        assertEquals(listOf(clip), playlist(list, clip, Rules(), 2, 0))
        assertTrue(playlist(list, clip, Rules(true), 2, 0).isEmpty())
    }

    @Test fun signedFilterAndPlaybackDoNotMixVersions() {
        val signed = one.copy(id = "asl", title = "Title 1 (ASL)", words = "title 1 asl")
        val other = two.copy(id = "asl-next", title = "Title 2 (ASL)", words = "title 2 asl")
        val all = listOf(one, signed, two, other)
        val policy = Rules(edition = Edition.Signed)
        assertEquals(listOf(signed, other), all.filter { it.allowed(policy, 1) })
        assertEquals(listOf(one, two), all.filter { it.allowed(Rules(edition = Edition.Standard), 1) })
        assertEquals(listOf(signed, other), playlist(all, signed, Rules(), 1, 0))
        assertEquals(listOf(one,two), playlist(all, one, Rules(), 1, 0))
        assertTrue(playlist(all, one, policy, 1, 0).isEmpty())
        assertEquals(signed, alternate(one, all, Rules(), 1))
        assertEquals(one, alternate(signed, all, Rules(), 1))
        assertNull(alternate(one, all + signed.copy(id = "ambiguous"), Rules(), 1))
        assertNull(alternate(one, listOf(signed.copy(number = 4)), Rules(), 1))
        assertNull(alternate(one, listOf(signed.copy(series = "other")), Rules(), 1))
        assertNull(alternate(signed, all, policy, 1))
        assertFalse(signed.allowed(policy.copy(hidden = setOf("series")), 1))
    }

    @Test fun programsRespectPbsIdentityAndKeepWebOnlyShows() {
        val web = Show("a", "An Original Show", "/videos/our-show", "", "", "")
        val json = """{"collections":{
            "kids-show-spotlight":{"content":[{"content_type":"program","title":"An Original Show","slug":"original"}]},
            "kids-programs-tier-1":{"content":[{"content_type":"program","title":"Second","slug":"second"}]},
            "kids-livestream":{"content":[{"content_type":"livestream","slug":"live","title":"Live"}]}
        }}"""
        val shows = KidsApi.shows(json, listOf(web, web.copy(id = "b", title = "Other")))
        assertEquals(listOf("a", "second", "b"), shows.map { it.id })
        val path = shows.first().api
        assertEquals("/v2/kidspbsorg/programs/original/", path)
        val episode = """{"content_type":"video","video_type":"Episode","id":"509","title":"Adventure",
            "program":{"slug":"original"},"duration":23,"expire_date":"2026-01-01T00:00:00-05:00",
            "URI":"$stream","drm":{"widevine_license":null}}"""
        val data = """{"collections":{"episodes":{"content":[$episode]},"promoted_content":{"content":[$episode]}}}"""
        val result = KidsApi.parse(data, path, shows, 0).videos.single()
        assertEquals(1767243600000L, result.video.expires)
        assertEquals(stream, result.stream)
        val short = stream.removeSuffix("p/pbs-kids/")
        val shortListing = data.replace(stream, short)
        assertEquals(short, KidsApi.parse(shortListing, path, shows, 0).videos.single().stream)
        assertNull(KidsApi.parse(shortListing.replace("null","true"), path, shows, 0).videos.single().stream)
        assertEquals("a", result.video.series)
        assertNull(KidsApi.parse(data.replace("null","true"), path, shows, 0).videos.single().stream)
        assertNull(KidsApi.parse(data, path, shows, Long.MAX_VALUE).videos.single().stream)
        val combined = KidsApi.combine(listOf(result.video), listOf(two, one.copy(mediaId = "509")))
        assertEquals(listOf("11", "12"), combined.map { it.id })
        assertEquals(1767243600000L, combined.first().expires)
    }

    @Test fun filterCyclesBetweenThreeModes() {
        assertEquals(Edition.Signed, Edition.All.next())
        assertEquals(Edition.Standard, Edition.Signed.next())
        assertEquals(Edition.All, Edition.Standard.next())
    }

    @Test fun repeatedCatalogSourcesDoNotReplayOrHideDifferentEditions() {
        val web = one.copy(art = "image1")
        val api = web.copy(id = "pbs-123", mediaId = "123")
        val sitemap = web.copy(id = "44", series = "", kind = "video")
        val signed = api.copy(id = "pbs-124", mediaId = "124", words = "title 1 asl")
        val list = listOf(api, web, sitemap, signed, two)
        assertEquals(listOf(web, signed, two), list.distinctListings())
        assertEquals(listOf(api, two), playlist(list, api, Rules(), 1, 0))
        assertEquals(listOf(web, two), playlist(list, web, Rules(), 1, 0))
        assertEquals(2, listOf(api, web.copy(mediaId = "567")).distinctListings().size)
        assertEquals(1, listOf(api, web.copy(mediaId = "123", art = "other")).distinctListings().size)
        assertEquals(2, listOf(api, sitemap.copy(duration = 8)).distinctListings().size)
    }

    @Test fun missingNumbersUseNativeOrder() {
        val extra = item("extra", 0, 2)
        val first = three.copy(rank = 0)
        assertEquals(listOf(first, one, extra), ordered(listOf(one, first, extra)))
        assertEquals(listOf(one, extra), playlist(listOf(extra, first, one), one, Rules(), 0, 0))
    }
}
