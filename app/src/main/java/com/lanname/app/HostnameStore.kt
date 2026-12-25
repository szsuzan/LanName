package com.lanname.app

import android.content.Context
import android.content.SharedPreferences
import android.os.Build
import android.provider.Settings

data class AdvertiseConfig(
    val hostname: String,
    val httpEnabled: Boolean,
    val httpPort: Int,
    val sshEnabled: Boolean,
    val sftpEnabled: Boolean,
    val sshPort: Int,
    val txt: Map<String, String>,
    val lanOnly: Boolean,
    val ipv6Enabled: Boolean,
    val keepAwake: Boolean,
)

/** Reads, normalizes and stores the mDNS label and advertising options. */
object HostnameStore {
    private const val PREFS = "settings"
    private const val KEY_HOSTNAME = "hostname"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_BOOT_ENABLED = "boot_enabled"
    private const val KEY_HTTP_ENABLED = "http_enabled"
    private const val KEY_HTTP_PORT = "http_port"
    private const val KEY_SSH_ENABLED = "ssh_enabled"
    private const val KEY_SFTP_ENABLED = "sftp_enabled"
    private const val KEY_SSH_PORT = "ssh_port"
    private const val KEY_TXT = "http_txt"
    private const val KEY_HISTORY = "hostname_history"
    private const val KEY_ASKED_NOTIFICATIONS = "asked_notifications"
    private const val KEY_LAN_ONLY = "lan_only"
    private const val KEY_IPV6_ENABLED = "ipv6_enabled"
    private const val KEY_KEEP_AWAKE = "keep_awake"
    private const val MAX_HISTORY = 5
    private const val DEFAULT_TXT = "path=/"
    private val invalid = Regex("[^a-z0-9-]+")
    private val txtKeyChars = Regex("[^A-Za-z0-9_-]")

    fun default(context: Context): String = generateDefault(
        model = Build.MODEL,
        seed = Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID).orEmpty()
    )

    /** Stable, device-specific name such as `tecno-kg7n-5f2a`, editable from Settings. */
    fun generateDefault(model: String, seed: String): String {
        val base = normalize(model)
        val rawSeed = seed.ifBlank { model.ifBlank { "android" } }
        val suffix = Regex("[a-fA-F0-9]{4,}").find(rawSeed)?.value?.takeLast(4)?.lowercase()
            ?: ((rawSeed.hashCode() and 0xFFFF).toString(16).padStart(4, '0'))
        val trimmedBase = base.take(63 - suffix.length - 1).trimEnd('-').ifEmpty { "android" }
        return normalize("$trimmedBase-$suffix")
    }

    /** Persists the generated name on first launch so all components see the same value. */
    fun ensureInitialized(context: Context) {
        val prefs = prefs(context)
        if (!prefs.contains(KEY_HOSTNAME)) {
            prefs.edit().putString(KEY_HOSTNAME, default(context)).apply()
        }
    }

    fun get(context: Context): String =
        normalize(prefs(context).getString(KEY_HOSTNAME, null) ?: default(context))

    fun set(context: Context, value: String): String {
        val name = normalize(value)
        val previous = get(context)
        val edit = prefs(context).edit().putString(KEY_HOSTNAME, name)
        if (name != previous) edit.putString(KEY_HISTORY, updatedHistory(context, previous))
        edit.apply()
        return name
    }

    fun history(context: Context): List<String> {
        val current = get(context)
        return prefs(context).getString(KEY_HISTORY, null)
            ?.lineSequence()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() && it != current && it.matches(validLabel) }
            ?.distinct()
            ?.take(MAX_HISTORY)
            ?.toList()
            .orEmpty()
    }

    fun isEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, enabled).apply()
    }

    fun isBootEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_BOOT_ENABLED, true)

    fun setBootEnabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_BOOT_ENABLED, enabled).apply()
    }

    fun notificationsAsked(context: Context): Boolean =
        prefs(context).getBoolean(KEY_ASKED_NOTIFICATIONS, false)

    fun setNotificationsAsked(context: Context, asked: Boolean) {
        prefs(context).edit().putBoolean(KEY_ASKED_NOTIFICATIONS, asked).apply()
    }

    fun isHttpEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_HTTP_ENABLED, true)

    fun httpPort(context: Context): Int = prefs(context).getInt(KEY_HTTP_PORT, 80).coerceIn(1, 65535)

    fun isSshEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_SSH_ENABLED, false)

    fun isSftpEnabled(context: Context): Boolean = prefs(context).getBoolean(KEY_SFTP_ENABLED, false)

    fun sshPort(context: Context): Int = prefs(context).getInt(KEY_SSH_PORT, 22).coerceIn(1, 65535)

    fun txt(context: Context): String =
        prefs(context).getString(KEY_TXT, null)?.let(::sanitizeTxt) ?: DEFAULT_TXT

    fun setServices(
        context: Context,
        httpEnabled: Boolean,
        httpPort: Int,
        sshEnabled: Boolean,
        sftpEnabled: Boolean,
        sshPort: Int,
        txt: String,
    ) {
        prefs(context).edit()
            .putBoolean(KEY_HTTP_ENABLED, httpEnabled)
            .putInt(KEY_HTTP_PORT, httpPort.coerceIn(1, 65535))
            .putBoolean(KEY_SSH_ENABLED, sshEnabled)
            .putBoolean(KEY_SFTP_ENABLED, sftpEnabled)
            .putInt(KEY_SSH_PORT, sshPort.coerceIn(1, 65535))
            .putString(KEY_TXT, sanitizeTxt(txt))
            .apply()
    }

    fun isLanOnly(context: Context): Boolean = prefs(context).getBoolean(KEY_LAN_ONLY, true)

    fun setLanOnly(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_LAN_ONLY, enabled).apply()
    }

    fun isIpv6Enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_IPV6_ENABLED, false)

    fun setIpv6Enabled(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_IPV6_ENABLED, enabled).apply()
    }

    fun isKeepAwake(context: Context): Boolean = prefs(context).getBoolean(KEY_KEEP_AWAKE, true)

    fun setKeepAwake(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_KEEP_AWAKE, enabled).apply()
    }

    fun config(context: Context): AdvertiseConfig = AdvertiseConfig(
        hostname = get(context),
        httpEnabled = isHttpEnabled(context),
        httpPort = httpPort(context),
        sshEnabled = isSshEnabled(context),
        sftpEnabled = isSftpEnabled(context),
        sshPort = sshPort(context),
        txt = parseTxt(txt(context)),
        lanOnly = isLanOnly(context),
        ipv6Enabled = isIpv6Enabled(context),
        keepAwake = isKeepAwake(context),
    )

    fun normalize(raw: String): String {
        val name = raw.trim().lowercase()
            .removeSuffix(".local")
            .replace(invalid, "-")
            .trim('-')
            .take(63)
            .trimEnd('-')
        return name.ifEmpty { "android" }
    }

    fun sanitizeTxt(raw: String): String {
        val entries = raw.split(',', '\n')
            .mapNotNull { part ->
                val entry = part.trim()
                val eq = entry.indexOf('=')
                if (eq <= 0) return@mapNotNull null
                val key = entry.substring(0, eq).trim()
                    .replace(txtKeyChars, "")
                    .take(32)
                val value = entry.substring(eq + 1).trim()
                    .filter { it.code in 32..126 && it != ',' }
                    .take(128)
                if (key.isEmpty()) null else "$key=$value"
            }
            .distinctBy { it.substringBefore('=').lowercase() }
            .take(16)
        return entries.joinToString(", ")
    }

    fun parseTxt(txt: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        sanitizeTxt(txt).split(Regex(",\\s*")).forEach { entry ->
            val eq = entry.indexOf('=')
            if (eq > 0) map[entry.substring(0, eq)] = entry.substring(eq + 1)
        }
        return map
    }

    private val validLabel = Regex("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?")

    private fun updatedHistory(context: Context, previous: String): String {
        val existing = prefs(context).getString(KEY_HISTORY, null)
            ?.lineSequence()
            ?.map { it.trim() }
            ?.filter { it.isNotEmpty() && it.matches(validLabel) }
            ?.toList()
            .orEmpty()
        return (listOf(previous) + existing)
            .distinct()
            .take(MAX_HISTORY)
            .joinToString("\n")
    }

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
