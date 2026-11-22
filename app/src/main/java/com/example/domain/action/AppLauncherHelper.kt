package com.example.domain.action

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.MediaStore
import android.provider.Settings
import com.example.domain.wake.QuickActivationHelper

data class InstalledApp(
    val packageName: String,
    val displayName: String
)

sealed interface AppResolutionResult {
    data class SingleMatch(val app: InstalledApp) : AppResolutionResult
    data class Ambiguous(val query: String, val candidates: List<InstalledApp>) : AppResolutionResult
    data class NotFound(val query: String) : AppResolutionResult
}

/**
 * Intelligent, privacy-safe, BAL-compliant Android application launcher helper.
 *
 * - Resolves common app names and Hinglish/Hindi/English aliases reliably.
 * - Strictly refuses to launch a mismatched or ambiguous application when confidence is low.
 * - Uses standard launcher-intent `<queries>` resolution without needing `QUERY_ALL_PACKAGES`.
 * - Respects Android 10–15 Background Activity Launch (BAL) restrictions via notification handoff
 *   whenever direct activity launch is called from background or blocked by the OS.
 */
object AppLauncherHelper {

    internal val ALIAS_TO_CANONICAL = mapOf(
        "instagram" to "instagram",
        "insta" to "instagram",
        "ig" to "instagram",
        "इंस्टाग्राम" to "instagram",
        "इंस्टा" to "instagram",
        "whatsapp" to "whatsapp",
        "whats app" to "whatsapp",
        "wa" to "whatsapp",
        "whatapp" to "whatsapp",
        "watsapp" to "whatsapp",
        "व्हाट्सएप" to "whatsapp",
        "youtube" to "youtube",
        "you tube" to "youtube",
        "yt" to "youtube",
        "यूट्यूब" to "youtube",
        "chrome" to "chrome",
        "google chrome" to "chrome",
        "क्रोम" to "chrome",
        "maps" to "maps",
        "google maps" to "maps",
        "gmaps" to "maps",
        "map" to "maps",
        "मैप्स" to "maps",
        "camera" to "camera",
        "cam" to "camera",
        "कैमरा" to "camera",
        "settings" to "settings",
        "setting" to "settings",
        "device settings" to "settings",
        "phone settings" to "settings",
        "सेटिंग्स" to "settings",
        "सेटिंग" to "settings",
        "spotify" to "spotify",
        "स्पॉटिफ़ाई" to "spotify",
        "स्पॉटिफाई" to "spotify",
        "gmail" to "gmail",
        "mail" to "gmail",
        "जीमेल" to "gmail",
        "clock" to "clock",
        "alarm" to "clock",
        "अलार्म" to "clock",
        "calculator" to "calculator",
        "calc" to "calculator",
        "कैलकुलेटर" to "calculator",
        "telegram" to "telegram",
        "tg" to "telegram",
        "टेलीग्राम" to "telegram",
        "photos" to "photos",
        "google photos" to "photos",
        "gallery" to "photos",
        "गैलरी" to "photos",
        "फोटो" to "photos",
        "phone" to "phone",
        "dialer" to "phone",
        "फोन" to "phone",
        "messages" to "messages",
        "sms" to "messages",
        "मैसेज" to "messages",
        "twitter" to "x",
        "x" to "x",
        "linkedin" to "linkedin",
        "uber" to "uber",
        "zomato" to "zomato",
        "contacts" to "contacts",
        "calendar" to "calendar",
        "play store" to "play store",
        "playstore" to "play store"
    )

    internal val CANONICAL_PACKAGES = mapOf(
        "instagram" to listOf("com.instagram.android", "com.instagram.lite"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "youtube" to listOf("com.google.android.youtube", "com.google.android.apps.youtube.music"),
        "chrome" to listOf("com.android.chrome"),
        "maps" to listOf("com.google.android.apps.maps"),
        "spotify" to listOf("com.spotify.music"),
        "gmail" to listOf("com.google.android.gm"),
        "clock" to listOf("com.google.android.deskclock", "com.android.deskclock"),
        "calculator" to listOf("com.google.android.calculator", "com.android.calculator2"),
        "telegram" to listOf("org.telegram.messenger"),
        "photos" to listOf("com.google.android.apps.photos"),
        "phone" to listOf("com.google.android.dialer", "com.android.dialer"),
        "messages" to listOf("com.google.android.apps.messaging", "com.android.mms"),
        "x" to listOf("com.twitter.android"),
        "linkedin" to listOf("com.linkedin.android"),
        "uber" to listOf("com.ubercab"),
        "zomato" to listOf("com.application.zomato"),
        "contacts" to listOf("com.google.android.contacts", "com.android.contacts"),
        "calendar" to listOf("com.google.android.calendar", "com.android.calendar"),
        "play store" to listOf("com.android.vending")
    )

    internal val CANONICAL_DISPLAY_LABELS = mapOf(
        "instagram" to "Instagram",
        "whatsapp" to "WhatsApp",
        "youtube" to "YouTube",
        "chrome" to "Chrome",
        "maps" to "Maps",
        "camera" to "Camera",
        "settings" to "Settings",
        "spotify" to "Spotify",
        "gmail" to "Gmail",
        "clock" to "Clock",
        "calculator" to "Calculator",
        "telegram" to "Telegram",
        "photos" to "Photos",
        "phone" to "Phone",
        "messages" to "Messages",
        "x" to "X",
        "linkedin" to "LinkedIn",
        "uber" to "Uber",
        "zomato" to "Zomato",
        "contacts" to "Contacts",
        "calendar" to "Calendar",
        "play store" to "Play Store"
    )

    private fun normalizeQuery(raw: String): String {
        return raw.trim()
            .replace(Regex("""\s+"""), " ")
            .replace(Regex("""(?i)\s+(?:app|application)$"""), "")
            .trim()
            .lowercase()
    }

    private fun tokenize(text: String): List<String> {
        return text.lowercase()
            .replace(Regex("""[^\p{L}\p{N}\s]"""), " ")
            .split(Regex("""\s+"""))
            .filter { it.isNotBlank() }
    }

    /**
     * Resolves [query] against [installedApps] deterministically without ever guessing on uncertain
     * or ambiguous matches.
     */
    fun resolveInstalledApp(
        query: String,
        installedApps: List<InstalledApp>
    ): AppResolutionResult {
        val normQuery = normalizeQuery(query)
        val displayQuery = query.trim().ifBlank { normQuery }
        if (normQuery.isBlank()) return AppResolutionResult.NotFound(displayQuery)

        val uniqueApps = installedApps
            .filter { it.packageName.isNotBlank() }
            .distinctBy { it.packageName }

        // 1. Exact case-insensitive label match
        val exactLabelMatches = uniqueApps.filter { normalizeQuery(it.displayName) == normQuery }
        if (exactLabelMatches.size == 1) {
            return AppResolutionResult.SingleMatch(exactLabelMatches.first())
        }
        if (exactLabelMatches.size > 1) {
            return AppResolutionResult.Ambiguous(displayQuery, exactLabelMatches)
        }

        // 2. Known canonical alias / curated package resolution
        val canonical = ALIAS_TO_CANONICAL[normQuery]
        if (canonical != null) {
            val preferredPackages = CANONICAL_PACKAGES[canonical].orEmpty()
            if (preferredPackages.isNotEmpty()) {
                val pkgMatches = preferredPackages.mapNotNull { pkg ->
                    uniqueApps.firstOrNull { it.packageName == pkg }
                }
                if (pkgMatches.size == 1) {
                    return AppResolutionResult.SingleMatch(pkgMatches.first())
                }
                if (pkgMatches.size > 1) {
                    // Prefer the primary canonical package only if its label clearly matches canonical name
                    val exactCanonLabel = pkgMatches.filter {
                        normalizeQuery(it.displayName) == canonical
                    }
                    if (exactCanonLabel.size == 1) {
                        return AppResolutionResult.SingleMatch(exactCanonLabel.first())
                    }
                    // e.g. both WhatsApp and WhatsApp Business are installed, primary wins if index 0
                    val primary = pkgMatches.firstOrNull { it.packageName == preferredPackages.first() }
                    if (primary != null && normQuery == canonical) {
                        return AppResolutionResult.SingleMatch(primary)
                    }
                    return AppResolutionResult.Ambiguous(displayQuery, pkgMatches)
                }
            }

            // Label-based canonical check (e.g., OEM Clock / Calculator / Maps / Gallery apps)
            val canonicalTokens = tokenize(canonical)
            val labelMatches = uniqueApps.filter { app ->
                val appNorm = normalizeQuery(app.displayName)
                val appTokens = tokenize(app.displayName)
                appNorm == canonical ||
                    (canonicalTokens.isNotEmpty() && canonicalTokens.all { tok -> appTokens.contains(tok) })
            }
            if (labelMatches.size == 1) {
                return AppResolutionResult.SingleMatch(labelMatches.first())
            }
            if (labelMatches.size > 1) {
                return AppResolutionResult.Ambiguous(displayQuery, labelMatches)
            }

            // Known alias/canonical app was NOT found — never fall back to unrelated substring match
            // (e.g. "insta" must never launch "Instacart").
            return AppResolutionResult.NotFound(CANONICAL_DISPLAY_LABELS[canonical] ?: displayQuery)
        }

        // 3. Exact token-subset match for multi-word queries (e.g. "google keep" -> "Google Keep")
        val queryTokens = tokenize(normQuery)
        if (queryTokens.size > 1) {
            val multiWordMatches = uniqueApps.filter { app ->
                val appTokens = tokenize(app.displayName)
                queryTokens.all { tok -> appTokens.contains(tok) }
            }
            if (multiWordMatches.size == 1) {
                return AppResolutionResult.SingleMatch(multiWordMatches.first())
            }
            if (multiWordMatches.size > 1) {
                return AppResolutionResult.Ambiguous(displayQuery, multiWordMatches)
            }
        }

        // 4. Strong word-prefix match (requires query length >= 3; never matches arbitrary middle-of-word substrings)
        if (normQuery.length >= 3) {
            val prefixMatches = uniqueApps.filter { app ->
                val appTokens = tokenize(app.displayName)
                appTokens.any { word ->
                    word.equals(normQuery, ignoreCase = true) ||
                        (normQuery.length >= 4 && word.startsWith(normQuery))
                }
            }
            if (prefixMatches.size == 1) {
                return AppResolutionResult.SingleMatch(prefixMatches.first())
            }
            if (prefixMatches.size > 1) {
                return AppResolutionResult.Ambiguous(displayQuery, prefixMatches)
            }
        }

        return AppResolutionResult.NotFound(displayQuery)
    }

    fun queryInstalledLauncherApps(context: Context): List<InstalledApp> {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        return try {
            pm.queryIntentActivities(mainIntent, 0)
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName?.trim().orEmpty()
                    if (pkg.isBlank() || pkg == context.packageName) return@mapNotNull null
                    val label = info.loadLabel(pm)?.toString()?.trim().orEmpty().ifBlank { pkg }
                    InstalledApp(packageName = pkg, displayName = label)
                }
                .distinctBy { it.packageName }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun buildLaunchIntent(context: Context, packageName: String): Intent? {
        return try {
            context.packageManager.getLaunchIntentForPackage(packageName)
        } catch (_: Exception) {
            null
        }
    }

    fun executeAppLaunch(
        context: Context,
        rawAppName: String,
        isForeground: Boolean = QuickActivationHelper.isAppInForeground(),
        installedAppsOverride: List<InstalledApp>? = null
    ): ExecutionResult {
        val trimmedQuery = rawAppName.trim()
        if (trimmedQuery.isBlank()) {
            return ExecutionResult(isSuccess = false, message = "Which app would you like me to open?")
        }

        val normQuery = normalizeQuery(trimmedQuery)
        val canonical = ALIAS_TO_CANONICAL[normQuery]
        val pm = context.packageManager

        // Built-in Android system intents for Camera and Settings
        if (canonical == "camera") {
            val cameraIntent = Intent(MediaStore.ACTION_IMAGE_CAPTURE)
            if (cameraIntent.resolveActivity(pm) != null) {
                return performOrHandoffLaunch(
                    context = context,
                    displayName = "Camera",
                    launchIntent = cameraIntent,
                    isForeground = isForeground
                )
            }
        } else if (canonical == "settings") {
            val settingsIntent = Intent(Settings.ACTION_SETTINGS)
            return if (settingsIntent.resolveActivity(pm) != null) {
                performOrHandoffLaunch(
                    context = context,
                    displayName = "Settings",
                    launchIntent = settingsIntent,
                    isForeground = isForeground
                )
            } else {
                ExecutionResult(isSuccess = false, message = "Device Settings is unavailable on this device.")
            }
        }

        // Fast direct PackageManager check for known curated package names if no override supplied
        if (installedAppsOverride == null && canonical != null) {
            val knownPkgs = CANONICAL_PACKAGES[canonical].orEmpty()
            val resolvedDirect = knownPkgs.mapNotNull { pkg ->
                buildLaunchIntent(context, pkg)?.let { intent ->
                    val label = try {
                        val appInfo = pm.getApplicationInfo(pkg, 0)
                        pm.getApplicationLabel(appInfo).toString().ifBlank {
                            CANONICAL_DISPLAY_LABELS[canonical] ?: trimmedQuery
                        }
                    } catch (_: PackageManager.NameNotFoundException) {
                        CANONICAL_DISPLAY_LABELS[canonical] ?: trimmedQuery
                    } catch (_: Exception) {
                        CANONICAL_DISPLAY_LABELS[canonical] ?: trimmedQuery
                    }
                    InstalledApp(pkg, label) to intent
                }
            }
            if (resolvedDirect.size == 1) {
                val (app, intent) = resolvedDirect.first()
                return performOrHandoffLaunch(
                    context = context,
                    displayName = app.displayName,
                    launchIntent = intent,
                    isForeground = isForeground
                )
            }
        }

        val installedApps = installedAppsOverride ?: queryInstalledLauncherApps(context)
        return when (val resolution = resolveInstalledApp(trimmedQuery, installedApps)) {
            is AppResolutionResult.SingleMatch -> {
                val launchIntent = buildLaunchIntent(context, resolution.app.packageName)
                    ?: Intent(Intent.ACTION_MAIN).apply {
                        addCategory(Intent.CATEGORY_LAUNCHER)
                        setPackage(resolution.app.packageName)
                    }.takeIf { it.resolveActivity(pm) != null || installedAppsOverride != null }
                if (launchIntent == null) {
                    ExecutionResult(
                        isSuccess = false,
                        message = "${resolution.app.displayName} cannot be launched right now on this device."
                    )
                } else {
                    performOrHandoffLaunch(
                        context = context,
                        displayName = resolution.app.displayName,
                        launchIntent = launchIntent,
                        isForeground = isForeground
                    )
                }
            }
            is AppResolutionResult.Ambiguous -> {
                val names = resolution.candidates.take(4).joinToString(", ") { it.displayName }
                ExecutionResult(
                    isSuccess = false,
                    message = "Multiple apps match \"${resolution.query}\": $names. Please specify the exact app name so I don't open the wrong one."
                )
            }
            is AppResolutionResult.NotFound -> {
                ExecutionResult(
                    isSuccess = false,
                    message = "${resolution.query} is not installed on this device."
                )
            }
        }
    }

    private fun performOrHandoffLaunch(
        context: Context,
        displayName: String,
        launchIntent: Intent,
        isForeground: Boolean
    ): ExecutionResult {
        val preparedIntent = Intent(launchIntent).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (isForeground) {
            try {
                context.startActivity(preparedIntent)
                return ExecutionResult(isSuccess = true, message = "Opening $displayName.")
            } catch (_: Exception) {
                // Fall through cleanly to BAL-compliant notification handoff if OS denied direct launch
            }
        }

        val posted = QuickActivationHelper.postAppLaunchHandoffNotification(
            context = context,
            appName = displayName,
            launchIntent = preparedIntent
        )
        return if (posted) {
            ExecutionResult(
                isSuccess = true,
                message = "Ready to open $displayName — tap the Yuzin notification to launch it."
            )
        } else {
            ExecutionResult(
                isSuccess = false,
                message = "Background app launching is restricted by Android. Open Yuzin or grant notification permission to launch $displayName."
            )
        }
    }
}
