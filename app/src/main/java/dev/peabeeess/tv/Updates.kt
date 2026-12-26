package dev.peabeeess.tv

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class UpdateFileProvider : FileProvider()

internal class Updates(private val activity: ComponentActivity) {
    private val tokenFile get() = activity.noBackupFilesDir.resolve("github-token")
    private val client = GitHubReleases(legacyToken = { tokenFile.takeIf { it.isFile }?.readText()?.trim() })
    var hasLegacyAccess by mutableStateOf(false)
        private set
    private val directory get() = activity.cacheDir.resolve("updates")
    private val prefs by lazy { activity.getSharedPreferences("updates", Context.MODE_PRIVATE) }

    private var busy by mutableStateOf(false)
    private var release by mutableStateOf<Release?>(null)
    private var ready by mutableStateOf<File?>(null)
    var message by mutableStateOf("")
        private set

    val label: String get() = when {
        busy -> "Please wait…"
        ready != null -> "Install v${release?.version}"
        release != null -> "Download v${release?.version}"
        else -> "Check for updates"
    }

    fun onSelect() {
        if (busy) return
        val file = ready
        val update = release
        when {
            file != null -> install(file)
            update != null -> download(update)
            else -> check(automatic = false)
        }
    }

    fun check(automatic: Boolean) {
        if (busy) return
        hasLegacyAccess = tokenFile.isFile
        val now = System.currentTimeMillis()
        if (automatic && now - prefs.getLong("checked", 0) in 0 until 86_400_000L) return
        prefs.edit().putLong("checked", now).apply()
        runTask("Checking GitHub…") {
            val result = withContext(Dispatchers.IO) { client.check(BuildConfig.VERSION_NAME) }
            if (!client.privateAccess && hasLegacyAccess) removeToken()
            release = result
            message = if (result == null) "You’re up to date." else "A newer version is available."
        }
    }

    fun forgetAccess() {
        if (busy) return
        release = null
        ready = null
        removeToken()
        message = if (hasLegacyAccess) "Couldn’t remove private access." else "GitHub access removed from this TV."
    }

    private fun removeToken() {
        tokenFile.delete()
        hasLegacyAccess = tokenFile.isFile
    }

    private fun download(update: Release) {
        runTask("Downloading and verifying v${update.version}…") {
            ready = withContext(Dispatchers.IO) {
                directory.mkdirs()
                directory.listFiles()?.forEach { it.delete() }
                val apk = File.createTempFile("release-", ".apk", directory)
                try {
                    client.download(update, apk)
                    activity.verifyUpdate(apk, update.version)
                    apk
                } catch (e: Exception) {
                    apk.delete()
                    throw e
                }
            }
            message = "Verified. Android will ask you to confirm installation."
        }
    }

    private fun runTask(status: String, block: suspend () -> Unit) {
        busy = true
        message = status
        activity.lifecycleScope.launch {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                release = null
                ready = null
                // Network exceptions can contain sensitive URLs. Never display or log them.
                message = if (e is UpdateError) e.message.orEmpty() else "Update failed. Check the connection and try again."
            } finally {
                busy = false
            }
        }
    }

    private fun install(apk: File) {
        if (!apk.isFile) {
            ready = null
            message = "Cached APK was removed. Download again."
            return
        }
        try {
            if (Build.VERSION.SDK_INT >= 26 && !activity.packageManager.canRequestPackageInstalls()) {
                message = "Allow installation for this app, then select Install again."
                activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}")))
                return
            }
            val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", apk)
            activity.startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (_: android.content.ActivityNotFoundException) {
            message = "No installer available. Install the APK using ADB."
        } catch (_: SecurityException) {
            message = "Installation blocked by this TV."
        }
    }
}

@Suppress("DEPRECATION")
private fun Activity.verifyUpdate(apk: File, version: String) {
    val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
    val installed = packageManager.getPackageInfo(packageName, flags)
    val candidate = packageManager.getPackageArchiveInfo(apk.path, flags)
        ?: throw UpdateError("Invalid Android package.")
    if (candidate.packageName != packageName ||
        PackageInfoCompat.getLongVersionCode(candidate) <= PackageInfoCompat.getLongVersionCode(installed) ||
        !sameVersion(candidate.versionName.orEmpty(), version)
    ) throw UpdateError("APK does not match the release or is not a newer build.")
    // Compare the current platform signer, not a historical certificate.
    fun signers(info: android.content.pm.PackageInfo) = if (Build.VERSION.SDK_INT >= 28)
        info.signingInfo?.apkContentsSigners.orEmpty().toSet() else info.signatures.orEmpty().toSet()
    val trusted = signers(installed)
    if (trusted.isEmpty() || signers(candidate) != trusted) {
        throw UpdateError("APK signing certificate does not match this app.")
    }
}
