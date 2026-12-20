package dev.peabeeess.tv

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.net.HttpURLConnection
import java.net.URL

class GitHubReleasesTest {
    @get:Rule val temp = TemporaryFolder()
    private val apk = """{"name":"tv.apk","state":"uploaded","id":42,"size":3}"""
    private val digest = "sha256:ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
    private val release = Release("0.10.0", 42, 3, digest)
    private fun metadata(tag: String, assets: String = apk) =
        JSONObject("""{"tag_name":"$tag","draft":false,"prerelease":false,"assets":[$assets]}""")

    @Test fun acceptsPersonalAndInstallationTokensButRejectsUnsafeHeaders() {
        for (token in listOf("github_pat_test_123", "ghs_123_head.payload-test.sig_123")) {
            val client = GitHubReleases(token) { url -> Reply(url, 200, metadata("v1.0.0").toString()) }
            assertNull(client.check("1.0.0"))
        }
        for (token in listOf("", "two words", "first\r\nsecond", "a\u0000b")) {
            assertThrows(UpdateError::class.java) { GitHubReleases(token) }
        }
    }

    @Test fun comparesNumericVersionsAndSkipsOldBuilds() {
        assertEquals("0.10.0", releaseFor(metadata("v0.10.0"), "0.9")!!.version)
        assertNull(releaseFor(metadata("v1.2"), "1.2.0"))
        assertNull(releaseFor(metadata("0.2.0"), "1.0"))
        assertTrue(sameVersion("v1.2.3", "1.2.3"))
    }

    @Test fun onlyAcceptsStableReleasesWithOneUploadedApk() {
        for (bad in listOf(
            metadata("v2.0").put("draft", true),
            metadata("v2.0").put("prerelease", true),
            metadata("v2.0.0-beta.1"), metadata("current"),
            metadata("2.0", ""), metadata("2.0", "$apk,$apk"),
            metadata("2.0", apk.replace("uploaded", "starter")),
            metadata("2.0", apk.replace("3}", "999999999}")),
        )) assertThrows(UpdateError::class.java) { releaseFor(bad, "1.0") }
    }

    @Test fun checksLatestOnFixedRepoAndIgnoresOtherAssets() {
        val body = metadata("v0.10.0", """{"name":"notes.txt"},$apk""")
        val client = GitHubReleases("fake") { url ->
            assertEquals("https://api.github.com/repos/darvilp/PeaBeeEss-kids/releases/latest", url.toString())
            Reply(url, 200, body.toString())
        }
        assertEquals(release.copy(digest = null), client.check("0.2.0"))
    }

    @Test fun distinguishesAnEmptyRepositoryFromMissingAccess() {
        fun check(code: Int) = assertThrows(UpdateError::class.java) {
            GitHubReleases("fake") { url ->
                Reply(url, if (url.path.endsWith("latest")) 404 else code, "[]")
            }.check("1.0")
        }
        assertTrue(check(200).message!!.contains("No stable"))
        assertTrue(check(404).message!!.contains("access"))
    }

    @Test fun followsGitHubAssetRedirectWithoutSendingCredentials() {
        val calls = mutableListOf<Reply>()
        val file = temp.newFile()
        GitHubReleases("fake") { url ->
            if (calls.isEmpty()) Reply(url, 302, redirect = "https://release-assets.githubusercontent.com/file").also(calls::add)
            else Reply(url, 200, "abc").also(calls::add)
        }.download(release, file)
        assertTrue(calls.first().url.path.endsWith("/releases/assets/42"))
        assertEquals("Bearer fake", calls.first().getRequestProperty("Authorization"))
        assertNull(calls.last().getRequestProperty("Authorization"))
        assertFalse(calls.first().instanceFollowRedirects)
        assertEquals("abc", file.readText())
    }

    @Test fun rejectsInsecureRedirectsBadDigestsAndPartialDownloads() {
        for (target in listOf("http://objects.githubusercontent.com/a", "https://example.com/a")) {
            assertThrows(UpdateError::class.java) {
                GitHubReleases("fake") { Reply(it, 302, redirect = target) }.download(release, temp.newFile())
            }
        }
        for (body in listOf("ab", "xyz", "abcd")) {
            assertThrows(UpdateError::class.java) {
                GitHubReleases("fake") { Reply(it, 200, body) }.download(release, temp.newFile())
            }
        }
    }

    private class Reply(url: URL, val status: Int, val body: String = "", val redirect: String? = null) :
        HttpURLConnection(url) {
        override fun getResponseCode() = status
        override fun getInputStream() = body.byteInputStream()
        override fun getHeaderField(name: String) = if (name == "Location") redirect else null
        override fun connect() {}
        override fun disconnect() {}
        override fun usingProxy() = false
    }
}
