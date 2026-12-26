package dev.peabeeess.tv

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

private const val RELEASES = "https://api.github.com/repos/darvilp/PeaBeeEss-kids/releases"
private const val MAX_APK = 128 * 1024 * 1024L
private val assetHosts = setOf(
    "release-assets.githubusercontent.com", "objects.githubusercontent.com",
    "github-releases.githubusercontent.com",
)

internal class UpdateError(message: String) : IOException(message)

internal data class Release(val version: String, val assetId: Long, val bytes: Long, val digest: String?)

private fun versionParts(tag: String): List<Int> {
    val numbers = tag.removePrefix("v").split('.').map {
        if (it.matches(Regex("0|[1-9][0-9]*"))) it.toIntOrNull() else null
    }
    if (numbers.size !in 2..3 || null in numbers) {
        throw UpdateError("Unsupported release tag. Expected v1.2.3.")
    }
    return numbers.filterNotNull() + List(3 - numbers.size) { 0 }
}

internal fun sameVersion(a: String, b: String) = versionParts(a) == versionParts(b)

internal fun releaseFor(json: JSONObject, installed: String): Release? {
    if (json.getBoolean("draft") || json.getBoolean("prerelease")) {
        throw UpdateError("No stable release is available.")
    }
    val tag = json.getString("tag_name")
    val change = versionParts(tag).zip(versionParts(installed)).firstOrNull { (a, b) -> a != b }
    if (change == null || change.first < change.second) return null

    val assets = json.getJSONArray("assets")
    val apk = (0 until assets.length()).map { assets.getJSONObject(it) }.singleOrNull {
        it.optString("name").endsWith(".apk", ignoreCase = true) && it.optString("state") == "uploaded"
    } ?: throw UpdateError("$tag needs one universal APK on GitHub.")
    val size = apk.getLong("size")
    val id = apk.getLong("id")
    if (size !in 1..MAX_APK || id <= 0) throw UpdateError("Invalid or oversized APK.")
    val digest = if (apk.isNull("digest")) null else apk.getString("digest")
    if (digest != null && !digest.matches(Regex("sha256:[0-9a-f]{64}"))) {
        throw UpdateError("Unrecognized APK checksum.")
    }
    return Release(tag.removePrefix("v"), id, size, digest)
}

internal class GitHubReleases(
    private val legacyToken: () -> String? = { null },
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
) {
    var privateAccess = false
        private set

    fun check(installed: String): Release? {
        privateAccess = false
        val latest = URL("$RELEASES/latest")
        var body = request(latest, allowMissing = true) { it.jsonText() }
        if (body == null) {
            // An empty public repository also returns 404 for latest. Never send
            // a legacy token unless the repository's release list is private too.
            val releases = request(URL("$RELEASES?per_page=1"), allowMissing = true) { it.jsonText() }
            if (releases != null) {
                JSONArray(releases)
                throw UpdateError("No stable releases published on GitHub yet.")
            }
            if (legacyToken().isNullOrBlank()) {
                throw UpdateError("Releases aren’t public yet. Install the APK manually.")
            }
            privateAccess = true
            body = request(latest) { it.jsonText() }
        }
        return releaseFor(JSONObject(requireNotNull(body)), installed)
    }

    fun download(release: Release, file: File) {
        val digest = MessageDigest.getInstance("SHA-256")
        val size = request(URL("$RELEASES/assets/${release.assetId}"), binary = true) { input ->
            file.outputStream().use { input.copyLimited(it, release.bytes, digest) }
        }
        val actual = "sha256:" + digest.digest().joinToString("") { "%02x".format(it) }
        if (size != release.bytes || (release.digest != null && release.digest != actual)) {
            throw UpdateError("APK download is incomplete or damaged.")
        }
    }

    private fun <T> request(
        first: URL, binary: Boolean = false, allowMissing: Boolean = false,
        read: (InputStream) -> T,
    ): T? {
        var url = first
        repeat(4) { hop ->
            val connection = open(url)
            try {
                connection.instanceFollowRedirects = false
                connection.useCaches = false
                connection.connectTimeout = 10_000
                connection.readTimeout = 20_000
                connection.setRequestProperty("User-Agent", "PeaBeeEss-Kids-TV")
                connection.setRequestProperty("Accept", if (binary) "application/octet-stream" else "application/vnd.github+json")
                if (hop == 0 && privateAccess) {
                    val token = legacyToken().orEmpty()
                    if (!token.matches(Regex("[A-Za-z0-9_.-]+"))) throw UpdateError("Invalid GitHub token format.")
                    connection.setRequestProperty("Authorization", "Bearer $token")
                }
                when (val code = connection.responseCode) {
                    200 -> return connection.inputStream.use(read)
                    301, 302, 303, 307, 308 -> {
                        val location = connection.getHeaderField("Location")
                        if (!binary || location == null) throw UpdateError("Unexpected GitHub redirect.")
                        url = URL(location)
                        if (url.protocol != "https" || url.host !in assetHosts ||
                            url.userInfo != null || url.port !in setOf(-1, 443)
                        ) throw UpdateError("Untrusted download address.")
                    }
                    404 -> if (allowMissing) return null else throw UpdateError("GitHub resource unavailable. Check repository access.")
                    401 -> throw UpdateError("Private access expired. Install the APK manually.")
                    403, 429 -> throw UpdateError("GitHub denied access or reached its rate limit. Try later.")
                    else -> throw UpdateError("GitHub returned HTTP $code. Try later.")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw UpdateError("Too many download redirects.")
    }
}

private fun InputStream.jsonText(): String {
    val buffer = ByteArrayOutputStream()
    copyLimited(buffer, 2 * 1024 * 1024L)
    return buffer.toString("UTF-8")
}

private fun InputStream.copyLimited(output: OutputStream, limit: Long, digest: MessageDigest? = null): Long {
    val buffer = ByteArray(32768)
    var total = 0L
    while (true) {
        val count = read(buffer)
        if (count == -1) return total
        total += count
        if (total > limit) throw UpdateError("Download exceeded its expected size.")
        digest?.update(buffer, 0, count)
        output.write(buffer, 0, count)
    }
}
