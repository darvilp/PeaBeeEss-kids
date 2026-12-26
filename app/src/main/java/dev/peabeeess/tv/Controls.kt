package dev.peabeeess.tv

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private fun derive(pin: String, salt: ByteArray) =
    SecretKeyFactory.getInstance("PBKDF2WithHmacSHA1").generateSecret(
        PBEKeySpec(pin.toCharArray(), salt, 30000, 160)).encoded

private fun encode(bytes: ByteArray) = Base64.encodeToString(bytes, Base64.NO_WRAP)
private fun lock(pin: String): String {
    val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
    return encode(salt) + "." + encode(derive(pin, salt))
}

fun checkPin(pin: String, key: String) = MessageDigest.isEqual(
    derive(pin, Base64.decode(key.substringBefore('.'), Base64.NO_WRAP)),
    Base64.decode(key.substringAfter('.'), Base64.NO_WRAP))

internal fun settings(route: Route, model: Catalog, updates: Updates, hide: () -> Unit,
                      ask: (Prompt) -> Unit, notify: (String) -> Unit): List<Strip> = buildList {
    val prefs = model.prefs!!
    val rules = prefs.rules
    fun option(id: String, text: String, heading: String = "", action: () -> Unit) {
        add(Strip(id, listOf(Tile(text, id, action = action)), heading, setting = true))
    }
    fun on(value: Boolean) = if (value) "On" else "Off"
    if (route.hidden) {
        for (show in model.shows) {
            val hidden = show.id in rules.hidden
            option(show.id, (if (hidden) "Hidden     ·     " else "Visible     ·     ") + show.title) {
                model.change { it[Options.hidden] = if (hidden) rules.hidden - show.id else rules.hidden + show.id }
            }
        }
        return@buildList
    }
    val auto = prefs[Options.autoplay] != false
    val (loop, order, limit) = prefs.queueSettings
    option("autoplay", "Autoplay    ·    ${on(auto)}", "Playback") { model.change { it[Options.autoplay] = !auto } }
    option("loop", "Loop episodes    ·    ${on(loop)}") { model.change { it[Options.loop] = !loop } }
    option("order", "Episode order    ·    ${order.title}") {
        model.change { it[Options.pbsOrder] = order != EpisodeOrder.Pbs }
    }
    val limitLabel = when {
        limit > 0 -> "$limit"
        loop -> "Unlimited"
        else -> "All remaining"
    }
    option("limit", "Episodes per session    ·    $limitLabel") {
        model.change { it[Options.limit] = (limit + 1) % 4 }
    }
    val audio = prefs[Options.audio] ?: "English"
    val cc = prefs[Options.cc] ?: "English"
    option("asl", "ASL filter    ·    ${rules.edition.title}") { model.cycleEdition() }
    option("audio", "Audio    ·    $audio") { model.change { it[Options.audio] = nextChoice(audio, audioChoices) } }
    option("captions", "Captions    ·    $cc") { model.change { it[Options.cc] = nextChoice(cc, ccChoices) } }
    option("reset", "Reset playback preferences") {
        model.change {
            it.remove(Options.autoplay)
            it.remove(Options.loop)
            it.remove(Options.pbsOrder)
            it.remove(Options.limit)
            it.remove(Options.edition)
            it.remove(Options.audio)
            it.remove(Options.cc)
        }
        notify("Playback preferences reset")
    }
    option("full", "Full episodes only    ·    ${on(rules.full)}", "Household") { model.change { it[Options.full] = !rules.full } }
    option("hidden", "Hidden shows    ·    ${rules.hidden.size}", action = hide)
    option("pin", if (prefs[Options.pin] == null) "Set a parent PIN" else "Remove parent PIN") {
        if (prefs[Options.pin] != null) model.change { it.remove(Options.pin) }
        else ask(Prompt("Choose a four-digit PIN", pin = true) { pin ->
            if (pin.length == 4) ask(Prompt("Confirm PIN", pin = true) {
                if (pin == it) model.change { p -> p[Options.pin] = lock(pin) } else notify("PINs didn’t match")
            }) else notify("Enter four digits")
        })
    }
    option("history", if (route.filter == "clear") "Confirm clearing watch history and progress" else "Clear watch history and progress") {
        if (route.filter == "clear") { model.history(); route.filter = ""; notify("History cleared") }
        else { route.filter = "clear"; notify("Press again to clear watch history") }
    }
    option("refresh", "Refresh catalog", "Catalog and updates") { model.refresh(true); notify("Refreshing catalog…") }
    option("update", updates.label, updates.message) { updates.onSelect() }
    if (updates.hasLegacyAccess) option("forget", "Remove private GitHub access") { updates.forgetAccess() }
    option("about", "PeaBeeEss Kids  ·  v${BuildConfig.VERSION_NAME}  ·  Independent of PBS", "About") {
        notify("A personal player for Android TV")
    }
}

val audioChoices = listOf("English", "Spanish", "Audio description")
val ccChoices = listOf("English", "Spanish", "Off")
fun nextChoice(current: String, items: List<String>) = items[(items.indexOf(current) + 1) % items.size]
