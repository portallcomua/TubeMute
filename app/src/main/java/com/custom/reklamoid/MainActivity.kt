package com.custom.reklamoid

import android.accounts.AccountManager
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlertDialog
import android.app.UiModeManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.text.InputType
import android.text.TextUtils
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.MediaController
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import android.widget.VideoView
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlin.concurrent.thread

class MainActivity : Activity() {
    companion object {
        private const val API_BASE = "https://uaserver.pp.ua/wp-json/tubemute/v1"
        private const val UAPM_AD_FALLBACK_URL =
            "https://uaserver.pp.ua/wp-json/uapm/v1/ad/tubemute-access-api"
        private const val SHORT_DOWNLOAD_PAGE_URL = "https://uaserver.pp.ua/tm"
        private const val GITHUB_LATEST_RELEASE_API =
            "https://api.github.com/repos/portallcomua/TubeMute/releases/latest"
        private const val DEFAULT_PAYMENT_URL = ""
        private const val PREFS = "TubeMutePrefs"
        private const val APP_LANG_KEY = "app_lang"
        private const val EMAIL_KEY = "user_email"
        private const val DEVICE_UUID_KEY = "device_uuid"
        private const val CACHE_EMAIL_KEY = "cache_email"
        private const val CACHE_STATUS_KEY = "cache_status"
        private const val CACHE_UNTIL_KEY = "cache_until"
        private const val CACHE_TRIAL_UNTIL_KEY = "cache_trial_until"
        private const val CACHE_PAYMENT_URL_KEY = "cache_payment_url"
        private const val CACHE_PRICE_TEXT_KEY = "cache_price_text"
        private const val CACHE_PLUGIN_VER_KEY = "cache_plugin_ver"
        private const val CACHE_PROMO_ACTIVE_KEY = "cache_promo_active"
        private const val CACHE_PROMO_TEXT_KEY = "cache_promo_text"
        private const val CACHE_PROMO_URL_KEY = "cache_promo_url"
        private const val CACHE_PROMO_CTA_KEY = "cache_promo_cta"
        private const val CACHE_CHECKED_AT_KEY = "cache_checked_at"
        private const val CACHE_GRACE_MS = 7L * 24L * 60L * 60L * 1000L
        private const val REQ_CHOOSE_ACCOUNT = 1001
        private const val GUEST_DOMAIN = "@device.tubemute.app"

        private val BLOCKED_AD_DOMAINS = setOf(
            "doubleclick.net",
            "googlesyndication.com",
            "googleadservices.com",
            "google-analytics.com",
            "googletagmanager.com",
            "adservice.google.com",
            "an.yandex.ru",
            "adfox.ru",
            "adriver.ru",
            "mgid.com",
            "marketgid.com",
            "adskeeper.co.uk",
            "lentainform.com",
            "recreativ.ru",
            "trafmag.com",
            "teads.tv",
            "taboola.com",
            "outbrain.com",
            "criteo.com",
            "pubmatic.com",
            "rubiconproject.com",
            "openx.net",
            "adnxs.com",
            "smartadserver.com",
            "popads.net",
            "popcash.net",
            "propellerads.com",
            "exoclick.com",
            "juicyads.com",
            "trafficjunky.com",
            "clickadu.com",
            "hilltopads.net",
            "adsterra.com",
            "monetag.com",
            "profitablegatecpm.com",
            "highperformanceformat.com",
            "directadvert.ru",
            "traforet.com",
            "kadam.net",
            "bodyclick.net",
            "adsrvr.org",
            "bidswitch.net",
            "casalemedia.com",
            "exponential.com",
            "revcontent.com",
            "sharethrough.com",
            "spotxchange.com",
            "tribalfusion.com",
            "yieldmo.com",
            "zemanta.com",
            "pushwoosh.com",
            "onesignal.com",
            "moatads.com",
            "scorecardresearch.com",
            "quantserve.com",
            "hotjar.com"
        )

        private val BLOCKED_HOST_REGEX = Regex(
            "(^|[.-])(777|casino|vulkan|vulcan|1xbet|1win|pinup|pin-up|azino|joycasino|cosmolot|favbet|parimatch|melbet|mostbet|betwinner|slotscity|vbet|ggbet|roobet|bcgame|adserver|adsystem|popunder|clickunder|teaser|tizer)([.-]|$)"
        )
    }

    private var webView: WebView? = null
    private var rootContainer: FrameLayout? = null
    private var currentEmail = ""
    private var currentPaymentUrl = DEFAULT_PAYMENT_URL
    private var currentAccessSummary = ""
    private var currentProPriceText = ""
    private var serverPluginVersion = ""
    private var currentPromoActive = false
    private var currentPromoText = ""
    private var currentPromoUrl = ""
    private var currentPromoCta = ""
    private var promoBannerView: LinearLayout? = null
    private var promoDismissedThisSession = false
    private var tvStartScreen: FrameLayout? = null
    private var tvStartSubtitleView: TextView? = null
    private var tvStartUpdateBtn: TextView? = null
    private var tvStartWatchBtn: TextView? = null
    private var tvStartPromoContainer: FrameLayout? = null
    private var tvPlayerLoaded = false
    private var smartphoneControlsBar: LinearLayout? = null
    private var availableUpdateVersion = ""
    private var availableUpdateApkUrl = ""
    private var availableUpdateReleaseUrl = ""
    private var pendingUpdateApkFile: File? = null
    private var awaitingInstallPermission = false
    private var updateDownloadCancelFlag: AtomicBoolean? = null
    private var updateProgressDialog: AlertDialog? = null
    private var tvAuthHelperBar: LinearLayout? = null
    private var tvAuthInputBtn: TextView? = null
    private var tvAuthNextBtn: TextView? = null
    private var tvAuthQrBtn: TextView? = null
    private var tvAuthDetectedStep = "email"
    private var tvAuthScanRunnable: Runnable? = null
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var previousSystemUiVisibility = 0
    private var updateCheckedThisSession = false
    private val mainHandler = Handler(Looper.getMainLooper())
    private var videoPromptRunnable: Runnable? = null
    private var currentPromptedVideoId = ""
    private val promptedVideoIds = mutableSetOf<String>()
    private val downloadingVideoIds = mutableSetOf<String>()
    private var customBrowsingActive = false
    @Volatile private var currentWebUrl = ""
    private var currentWebUserAgent = ""
    private val promptedExternalMediaUrls = mutableSetOf<String>()
    private val downloadingExternalMediaUrls = mutableSetOf<String>()
    private class FetchTransfer(
        val out: FileOutputStream,
        val latch: CountDownLatch,
        @Volatile var ok: Boolean = false,
        @Volatile var error: String = "",
        var closed: Boolean = false
    )

    private val activeFetchTransfers = ConcurrentHashMap<String, FetchTransfer>()
    private val activeHiddenViews = ConcurrentHashMap<String, WebView>()
    private val activeHiddenLatches = ConcurrentHashMap<String, CountDownLatch>()

    @Volatile private var lastSniffedMp4Url = ""
    @Volatile private var lastSniffedPageUrl = ""
    @Volatile private var lastSniffedYtVideoId = ""
    @Volatile private var lastSniffedYtVideoItag = 0
    @Volatile private var lastSniffedYtVideoUrl = ""
    @Volatile private var lastSniffedYtAudioUrl = ""
    private var offlineOverlay: FrameLayout? = null
    private var offlineVideoView: VideoView? = null
    private var transparentVideoPoster: Bitmap? = null
    private var tvBackLongPressRunnable: Runnable? = null
    private var tvBackLongPressTriggered = false

    @Volatile private var requestInProgress = false
    @Volatile private var pendingManualFeedback = false
    @Volatile private var updateCheckInProgress = false
    @Volatile private var uapmFallbackChecked = false

    private val deviceId: String
        get() {
            val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val existing = prefs.getString(DEVICE_UUID_KEY, null)
            if (!existing.isNullOrBlank() && existing.length >= 8) {
                return existing
            }
            val generated = "tm-${UUID.randomUUID()}"
            prefs.edit().putString(DEVICE_UUID_KEY, generated).apply()
            return generated
        }

    private val appVersionName: String
        get() = try {
            @Suppress("DEPRECATION")
            packageManager.getPackageInfo(packageName, 0).versionName ?: "2.4.11"
        } catch (_: Exception) {
            "2.4.11"
        }

    override fun attachBaseContext(newBase: Context) {
        val lang = try {
            newBase.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(APP_LANG_KEY, "uk")
                ?.takeIf { it == "uk" || it == "ru" || it == "en" }
                ?: "uk"
        } catch (_: Exception) {
            "uk"
        }
        val locale = Locale(lang)
        Locale.setDefault(locale)
        val config = Configuration(newBase.resources.configuration)
        config.setLocale(locale)
        super.attachBaseContext(newBase.createConfigurationContext(config))
    }

    private fun currentAppLanguage(): String {
        return getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(APP_LANG_KEY, "uk")
            ?.takeIf { it == "uk" || it == "ru" || it == "en" }
            ?: "uk"
    }

    private fun currentLanguageLabel(): String {
        return when (currentAppLanguage()) {
            "ru" -> getString(R.string.lang_ru)
            "en" -> getString(R.string.lang_en)
            else -> getString(R.string.lang_uk)
        }
    }

    private fun showLanguagePickerDialog() {
        val codes = arrayOf("uk", "en", "ru")
        val labels = arrayOf(
            getString(R.string.lang_uk),
            getString(R.string.lang_en),
            getString(R.string.lang_ru)
        )
        val curIdx = codes.indexOf(currentAppLanguage()).coerceAtLeast(0)
        AlertDialog.Builder(this)
            .setTitle(R.string.lang_title)
            .setSingleChoiceItems(labels, curIdx) { dialog, which ->
                val chosen = codes[which]
                getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                    .putString(APP_LANG_KEY, chosen)
                    .apply()
                dialog.dismiss()
                recreate()
            }
            .setNegativeButton(R.string.btn_close, null)
            .show()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        currentEmail = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(EMAIL_KEY, "") ?: ""
        if (currentEmail.isNotBlank()) {
            checkAccess(manual = false)
            return
        }
        val detected = findVisibleGoogleEmail()
        if (detected.isNotBlank()) {
            saveEmailAndCheck(detected)
        } else {
            showWelcomeAccountChoice()
        }
    }

    private fun findVisibleGoogleEmail(): String {
        return try {
            AccountManager.get(this).getAccountsByType("com.google")
                .firstOrNull { isValidEmail(it.name.trim()) }
                ?.name?.trim()?.lowercase(Locale.ROOT).orEmpty()
        } catch (_: Exception) {
            ""
        }
    }

    private fun activateGuestDeviceAccount() {
        val raw = deviceId.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]"), "")
        val suffix = raw.take(12).ifBlank { "device" }
        saveEmailAndCheck("tv-$suffix$GUEST_DOMAIN")
    }

    private fun displayEmail(): String {
        return if (currentEmail.endsWith(GUEST_DOMAIN)) {
            getString(R.string.guest_account_label)
        } else {
            currentEmail.ifBlank { "-" }
        }
    }

    private fun showWelcomeAccountChoice() {
        AlertDialog.Builder(this)
            .setTitle(R.string.app_name)
            .setMessage(R.string.welcome_message)
            .setCancelable(false)
            .setPositiveButton(R.string.btn_device_account) { _, _ ->
                launchAccountPicker()
            }
            .setNeutralButton(R.string.btn_continue_without_account) { _, _ ->
                activateGuestDeviceAccount()
            }
            .setNegativeButton(R.string.settings_enter_email) { _, _ ->
                showRegistrationDialog()
            }
            .show()
    }

    private fun launchAccountPicker() {
        val visible = findVisibleGoogleEmail()
        if (visible.isNotBlank() && currentEmail.isBlank()) {
            saveEmailAndCheck(visible)
            return
        }
        try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                AccountManager.newChooseAccountIntent(
                    null,
                    null,
                    arrayOf("com.google"),
                    null,
                    null,
                    null,
                    null
                )
            } else {
                @Suppress("DEPRECATION")
                AccountManager.newChooseAccountIntent(
                    null,
                    null,
                    arrayOf("com.google"),
                    false,
                    null,
                    null,
                    null,
                    null
                )
            }
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQ_CHOOSE_ACCOUNT)
        } catch (_: Exception) {
            if (currentEmail.isBlank()) {
                activateGuestDeviceAccount()
            } else {
                showRegistrationDialog()
            }
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_CHOOSE_ACCOUNT) {
            val pickedEmail = if (resultCode == RESULT_OK) {
                data?.getStringExtra(AccountManager.KEY_ACCOUNT_NAME)
                    ?.trim()
                    ?.lowercase(Locale.ROOT)
                    .orEmpty()
            } else {
                ""
            }
            if (isValidEmail(pickedEmail)) {
                saveEmailAndCheck(pickedEmail)
            } else if (currentEmail.isBlank()) {
                showWelcomeAccountChoice()
            }
        }
    }

    private fun isValidEmail(email: String): Boolean {
        return email.matches(Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}$"))
    }

    private fun saveEmailAndCheck(email: String) {
        if (!currentEmail.equals(email, ignoreCase = true)) {
            clearAccessCache()
        }
        currentEmail = email
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(EMAIL_KEY, email)
            .apply()
        checkAccess(manual = true)
    }

    private fun showRegistrationDialog() {
        val input = EditText(this).apply {
            hint = getString(R.string.reg_hint)
            if (currentEmail.isNotBlank() && !currentEmail.endsWith(GUEST_DOMAIN)) {
                setText(currentEmail)
            }
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
            setSingleLine(true)
            isFocusable = true
            isFocusableInTouchMode = true
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.reg_title)
            .setMessage(R.string.reg_message)
            .setView(input)
            .setCancelable(false)
            .setPositiveButton(R.string.btn_continue) { _, _ ->
                val email = input.text.toString().trim().lowercase(Locale.ROOT)
                if (!isValidEmail(email)) {
                    Toast.makeText(this, R.string.err_invalid_email, Toast.LENGTH_LONG).show()
                    showRegistrationDialog()
                } else {
                    saveEmailAndCheck(email)
                }
            }
            .setNeutralButton(R.string.btn_device_account) { _, _ -> launchAccountPicker() }
            .setNegativeButton(R.string.btn_continue_without_account) { _, _ ->
                if (currentEmail.isBlank()) {
                    activateGuestDeviceAccount()
                }
            }
            .show()
    }

    private fun parseUtcDateEndMillis(ymd: String): Long {
        if (ymd.isBlank()) return 0L
        return try {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
                isLenient = false
            }
            val parsed = sdf.parse(ymd.trim()) ?: return 0L
            parsed.time + 24L * 60L * 60L * 1000L
        } catch (_: Exception) {
            0L
        }
    }

    private fun clearAccessCache() {
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(CACHE_EMAIL_KEY)
            .remove(CACHE_STATUS_KEY)
            .remove(CACHE_UNTIL_KEY)
            .remove(CACHE_TRIAL_UNTIL_KEY)
            .remove(CACHE_PROMO_ACTIVE_KEY)
            .remove(CACHE_PROMO_TEXT_KEY)
            .remove(CACHE_PROMO_URL_KEY)
            .remove(CACHE_PROMO_CTA_KEY)
            .remove(CACHE_CHECKED_AT_KEY)
            .apply()
    }

    private fun applyPromoData(active: Boolean, text: String, url: String, cta: String) {
        val cleanText = text.trim()
        val safeUrl = url.trim().let { raw ->
            if (raw.isNotBlank() && OfflineVideoDownloader.isSafeHttpsSyntaxAndLiteral(raw)) raw else ""
        }
        val cleanCta = cta.trim().ifBlank { getString(R.string.promo_default_cta) }
        val changed = cleanText != currentPromoText || safeUrl != currentPromoUrl || active != currentPromoActive
        currentPromoActive = active && cleanText.isNotBlank()
        currentPromoText = cleanText
        currentPromoUrl = safeUrl
        currentPromoCta = cleanCta
        if (changed) {
            promoDismissedThisSession = false
        }
        updatePromoBannerUi()
    }

    private fun parsePromoFromCheckJson(result: JSONObject): Boolean {
        if (!result.has("promo")) return false
        val promo = result.optJSONObject("promo") ?: run {
            applyPromoData(false, "", "", "")
            return true
        }
        val active = promo.optBoolean("active", false)
        val text = promo.optString("text", promo.optString("title", ""))
        val url = promo.optString("url", "")
        val cta = promo.optString("cta", "")
        applyPromoData(active, text, url, cta)
        return true
    }

    private fun fetchUapmPromoFallbackOnce() {
        if (uapmFallbackChecked) return
        uapmFallbackChecked = true
        thread {
            try {
                val connection = URL(UAPM_AD_FALLBACK_URL).openConnection() as HttpURLConnection
                try {
                    connection.requestMethod = "GET"
                    connection.connectTimeout = 10000
                    connection.readTimeout = 15000
                    connection.setRequestProperty("Accept", "application/json")
                    connection.setRequestProperty("User-Agent", "TubeMute-Android/$appVersionName")
                    connection.setRequestProperty("Connection", "close")
                    if (connection.responseCode !in 200..299) return@thread
                    val body = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val json = JSONObject(body)
                    val explicitInactive = json.has("active") && !json.optBoolean("active", true)
                    if (explicitInactive) {
                        runOnUiThread {
                            if (!isFinishing) applyPromoData(false, "", "", "")
                        }
                        return@thread
                    }
                    var title = json.optString("title", json.optString("text", "")).trim()
                    var url = json.optString("url", json.optString("link", "")).trim()
                    var cta = json.optString("cta", json.optString("button_text", "")).trim()
                    val html = json.optString("html", "").trim()
                    if (html.isNotBlank()) {
                        if (url.isBlank()) {
                            val mUrl = Regex("<a\\b[^>]*href\\s*=\\s*[\"']([^\"']+)[\"']", RegexOption.IGNORE_CASE).find(html)
                            if (mUrl != null) url = mUrl.groupValues[1].trim()
                        }
                        if (cta.isBlank()) {
                            val mCta = Regex("<a\\b[^>]*>(.*?)</a>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)).find(html)
                            if (mCta != null) cta = mCta.groupValues[1].replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim()
                        }
                        if (title.isBlank()) {
                            val stripped = html
                                .replace(Regex("<(style|script)\\b[^>]*>.*?</\\1>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), " ")
                                .replace(Regex("<[^>]+>"), " ")
                                .replace("&amp;", "&")
                                .replace("&quot;", "\"")
                                .replace("&#039;", "'")
                                .replace("&nbsp;", " ")
                                .replace(Regex("\\s+"), " ")
                                .trim()
                            title = if (cta.isNotBlank() && stripped.endsWith(cta) && stripped.length > cta.length) {
                                stripped.removeSuffix(cta).trim()
                            } else {
                                stripped
                            }
                            if (title.length > 140) title = title.take(137).trimEnd() + "..."
                        }
                    }
                    runOnUiThread {
                        if (!isFinishing && title.isNotBlank()) {
                            applyPromoData(true, title, url, cta)
                            getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                                .putBoolean(CACHE_PROMO_ACTIVE_KEY, currentPromoActive)
                                .putString(CACHE_PROMO_TEXT_KEY, currentPromoText)
                                .putString(CACHE_PROMO_URL_KEY, currentPromoUrl)
                                .putString(CACHE_PROMO_CTA_KEY, currentPromoCta)
                                .apply()
                        }
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun saveAccessCache(status: String, result: JSONObject) {
        val hasPromo = result.has("promo")
        val promo = if (hasPromo) result.optJSONObject("promo") else null
        val editor = getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(CACHE_EMAIL_KEY, currentEmail)
            .putString(CACHE_STATUS_KEY, status)
            .putString(CACHE_UNTIL_KEY, result.optString("until", ""))
            .putString(CACHE_TRIAL_UNTIL_KEY, result.optString("trial_until", ""))
            .putString(CACHE_PAYMENT_URL_KEY, result.optString("payment_url", ""))
            .putString(CACHE_PRICE_TEXT_KEY, result.optString("price_text", ""))
            .putString(CACHE_PLUGIN_VER_KEY, result.optString("plugin_version", ""))
            .putLong(CACHE_CHECKED_AT_KEY, System.currentTimeMillis())
        if (hasPromo) {
            val active = promo?.optBoolean("active", false) == true
            val text = promo?.optString("text", promo.optString("title", "")).orEmpty().trim()
            val url = promo?.optString("url", "").orEmpty().trim()
            val cta = promo?.optString("cta", "").orEmpty().trim()
            editor.putBoolean(CACHE_PROMO_ACTIVE_KEY, active && text.isNotBlank())
                .putString(CACHE_PROMO_TEXT_KEY, text)
                .putString(CACHE_PROMO_URL_KEY, url)
                .putString(CACHE_PROMO_CTA_KEY, cta)
        }
        editor.apply()
    }

    private fun tryApplyCachedAccess(): Boolean {
        if (currentEmail.isBlank()) return false
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val cachedEmail = prefs.getString(CACHE_EMAIL_KEY, "").orEmpty()
        if (!cachedEmail.equals(currentEmail, ignoreCase = true)) return false
        val checkedAt = prefs.getLong(CACHE_CHECKED_AT_KEY, 0L)
        val now = System.currentTimeMillis()
        if (checkedAt <= 0L || now - checkedAt > CACHE_GRACE_MS) return false

        val status = prefs.getString(CACHE_STATUS_KEY, "").orEmpty()
        val payment = prefs.getString(CACHE_PAYMENT_URL_KEY, "").orEmpty()
        val priceText = prefs.getString(CACHE_PRICE_TEXT_KEY, "").orEmpty()
        val srvVer = prefs.getString(CACHE_PLUGIN_VER_KEY, "").orEmpty()
        val cachedPromoActive = prefs.getBoolean(CACHE_PROMO_ACTIVE_KEY, false)
        val cachedPromoText = prefs.getString(CACHE_PROMO_TEXT_KEY, "").orEmpty()
        val cachedPromoUrl = prefs.getString(CACHE_PROMO_URL_KEY, "").orEmpty()
        val cachedPromoCta = prefs.getString(CACHE_PROMO_CTA_KEY, "").orEmpty()

        when (status) {
            "licensed" -> {
                val until = prefs.getString(CACHE_UNTIL_KEY, "").orEmpty()
                val valid = until.equals("LIFETIME", ignoreCase = true) ||
                    parseUtcDateEndMillis(until) > now
                if (!valid) return false
                if (payment.isNotBlank()) currentPaymentUrl = payment
                if (priceText.isNotBlank()) currentProPriceText = priceText
                if (srvVer.isNotBlank()) serverPluginVersion = srvVer
                applyPromoData(cachedPromoActive, cachedPromoText, cachedPromoUrl, cachedPromoCta)
                currentAccessSummary = "PRO ($until)"
                return true
            }
            "trial" -> {
                val trialUntil = prefs.getString(CACHE_TRIAL_UNTIL_KEY, "").orEmpty()
                val endMs = parseUtcDateEndMillis(trialUntil)
                if (endMs <= now) return false
                val daysLeft = ((endMs - now + 86_399_999L) / 86_400_000L).toInt().coerceAtLeast(1)
                if (payment.isNotBlank()) currentPaymentUrl = payment
                if (priceText.isNotBlank()) currentProPriceText = priceText
                if (srvVer.isNotBlank()) serverPluginVersion = srvVer
                applyPromoData(cachedPromoActive, cachedPromoText, cachedPromoUrl, cachedPromoCta)
                currentAccessSummary = getString(R.string.trial_days_left, daysLeft)
                return true
            }
            else -> return false
        }
    }

    private fun postCheck(): JSONObject {
        val connection = URL("$API_BASE/check").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 15000
            connection.readTimeout = 45000
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("User-Agent", "TubeMute-Android/$appVersionName")
            connection.setRequestProperty("Connection", "close")
            val payload = JSONObject().apply {
                put("email", currentEmail)
                put("device_id", deviceId)
            }
            connection.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val response = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val message = try {
                    JSONObject(response).optString("message", "HTTP $code")
                } catch (_: Exception) {
                    "HTTP $code"
                }
                throw Exception(message)
            }
            return JSONObject(response)
        } finally {
            connection.disconnect()
        }
    }

    private fun postCheckWithRetry(): JSONObject {
        return try {
            postCheck()
        } catch (firstError: Exception) {
            try {
                Thread.sleep(800L)
            } catch (_: InterruptedException) {
            }
            try {
                postCheck()
            } catch (_: Exception) {
                throw firstError
            }
        }
    }

    private fun checkAccess(manual: Boolean = true) {
        if (requestInProgress) {
            if (manual) {
                pendingManualFeedback = true
                Toast.makeText(this, R.string.checking_access, Toast.LENGTH_SHORT).show()
            }
            return
        }
        requestInProgress = true
        pendingManualFeedback = manual
        val startedFromCache = !manual && webView == null && tryApplyCachedAccess()
        if (startedFromCache) {
            initYouTubePlayer()
            triggerAutoUpdateCheckOnce()
        } else {
            Toast.makeText(this, R.string.checking_access, Toast.LENGTH_SHORT).show()
        }
        thread {
            try {
                val result = postCheckWithRetry()
                val status = result.optString("status", "unknown")
                val payment = result.optString("payment_url", "")
                val priceText = result.optString("price_text", "")
                val srvVer = result.optString("plugin_version", "")
                runOnUiThread {
                    val showFeedback = pendingManualFeedback
                    requestInProgress = false
                    pendingManualFeedback = false
                    if (isFinishing) return@runOnUiThread
                    if (payment.isNotBlank()) currentPaymentUrl = payment
                    if (priceText.isNotBlank()) currentProPriceText = priceText
                    if (srvVer.isNotBlank()) serverPluginVersion = srvVer
                    val promoHandled = parsePromoFromCheckJson(result)
                    when (status) {
                        "licensed" -> {
                            saveAccessCache(status, result)
                            val until = result.optString("until", "PRO")
                            currentAccessSummary = "PRO ($until)"
                            if (!startedFromCache || showFeedback) {
                                Toast.makeText(this, R.string.access_activated, Toast.LENGTH_SHORT).show()
                            }
                            if (webView == null) initYouTubePlayer()
                            if (!promoHandled) fetchUapmPromoFallbackOnce()
                            triggerAutoUpdateCheckOnce()
                        }
                        "trial" -> {
                            saveAccessCache(status, result)
                            val days = result.optInt("days_left", 0)
                            currentAccessSummary = getString(R.string.trial_days_left, days)
                            if (result.optBoolean("show_reminder", false)) {
                                showTrialReminder(days)
                            } else {
                                if (!startedFromCache || showFeedback) {
                                    Toast.makeText(this, "${displayEmail()}: $currentAccessSummary", Toast.LENGTH_LONG).show()
                                }
                                if (webView == null) initYouTubePlayer()
                                if (!promoHandled) fetchUapmPromoFallbackOnce()
                                triggerAutoUpdateCheckOnce()
                            }
                        }
                        "expired" -> {
                            clearAccessCache()
                            currentAccessSummary = getString(R.string.paywall_title)
                            pauseWebVideoPlayback()
                            showPaywallDialog()
                        }
                        "blocked" -> {
                            clearAccessCache()
                            currentAccessSummary = getString(R.string.blocked_title)
                            pauseWebVideoPlayback()
                            showBlockedDialog()
                        }
                        else -> {
                            if (!startedFromCache || showFeedback) {
                                showConnectionError(getString(R.string.unknown_server_response))
                            }
                        }
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    val showFeedback = pendingManualFeedback
                    requestInProgress = false
                    pendingManualFeedback = false
                    if (isFinishing) return@runOnUiThread
                    if (!startedFromCache || showFeedback) {
                        showConnectionError(e.message ?: getString(R.string.unknown_error))
                    }
                }
            }
        }
    }

    private fun triggerAutoUpdateCheckOnce() {
        if (updateCheckedThisSession) return
        updateCheckedThisSession = true
        checkForUpdates(manual = false)
    }

    private fun checkForUpdates(manual: Boolean) {
        if (updateCheckInProgress) return
        updateCheckInProgress = true
        if (manual) {
            Toast.makeText(this, R.string.checking_updates, Toast.LENGTH_SHORT).show()
        }
        thread {
            try {
                val connection = URL(GITHUB_LATEST_RELEASE_API).openConnection() as HttpURLConnection
                try {
                    connection.requestMethod = "GET"
                    connection.connectTimeout = 10000
                    connection.readTimeout = 10000
                    connection.setRequestProperty("Accept", "application/vnd.github+json")
                    connection.setRequestProperty("User-Agent", "TubeMute-Android/$appVersionName")
                    val code = connection.responseCode
                    if (code !in 200..299) {
                        throw Exception("HTTP $code")
                    }
                    val bodyText = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
                    val json = JSONObject(bodyText)
                    val tag = json.optString("tag_name", "").trim()
                    val remoteVersion = tag.removePrefix("v").removePrefix("V")
                    val releaseUrl = json.optString("html_url", "")
                    var apkUrl = ""
                    var fallbackApkUrl = ""
                    val assets = json.optJSONArray("assets")
                    if (assets != null) {
                        for (i in 0 until assets.length()) {
                            val asset = assets.optJSONObject(i) ?: continue
                            val name = asset.optString("name", "").lowercase(Locale.ROOT)
                            val downloadUrl = asset.optString("browser_download_url", "")
                            if (name.endsWith(".apk") && downloadUrl.isNotBlank()) {
                                if (name != "tubemute-latest.apk" && apkUrl.isBlank()) {
                                    apkUrl = downloadUrl
                                } else if (fallbackApkUrl.isBlank()) {
                                    fallbackApkUrl = downloadUrl
                                }
                            }
                        }
                    }
                    if (apkUrl.isBlank()) apkUrl = fallbackApkUrl
                    val targetUrl = if (apkUrl.isNotBlank()) apkUrl else releaseUrl
                    val hasUpdate = remoteVersion.isNotBlank() &&
                        compareVersions(remoteVersion, appVersionName) > 0 &&
                        targetUrl.isNotBlank()
                    runOnUiThread {
                        updateCheckInProgress = false
                        if (hasUpdate) {
                            showUpdateAvailableDialog(remoteVersion, apkUrl, releaseUrl)
                        } else if (manual) {
                            Toast.makeText(
                                this,
                                getString(R.string.up_to_date, appVersionName),
                                Toast.LENGTH_LONG
                            ).show()
                        }
                    }
                } finally {
                    connection.disconnect()
                }
            } catch (_: Exception) {
                runOnUiThread {
                    updateCheckInProgress = false
                    if (manual) {
                        Toast.makeText(this, R.string.update_check_failed, Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
    }

    private fun compareVersions(a: String, b: String): Int {
        val partsA = a.split(Regex("[^0-9]+")).filter { it.isNotBlank() }.map { it.toIntOrNull() ?: 0 }
        val partsB = b.split(Regex("[^0-9]+")).filter { it.isNotBlank() }.map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(partsA.size, partsB.size)
        for (i in 0 until maxLen) {
            val va = partsA.getOrElse(i) { 0 }
            val vb = partsB.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }

    private fun isDebugBuild(): Boolean {
        return (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    }

    private fun findRealBrowserPackage(uri: Uri): String? {
        val probes = listOf(
            Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE),
            Intent(Intent.ACTION_VIEW, uri)
        )
        for (probe in probes) {
            val list = try {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(probe, PackageManager.MATCH_DEFAULT_ONLY)
            } catch (_: Exception) {
                emptyList()
            }
            for (info in list) {
                val pkg = info.activityInfo?.packageName?.lowercase(Locale.ROOT).orEmpty()
                val cls = info.activityInfo?.name?.lowercase(Locale.ROOT).orEmpty()
                if (pkg.isBlank() || pkg == packageName.lowercase(Locale.ROOT)) continue
                if (pkg.contains("stub") || pkg == "android" || cls.contains("resolver")) continue
                return info.activityInfo.packageName
            }
        }
        return null
    }

    private fun showUpdateAvailableDialog(
        remoteVersion: String,
        apkUrl: String,
        releaseUrl: String
    ) {
        val directUrl = apkUrl.ifBlank {
            "https://github.com/portallcomua/TubeMute/releases/latest/download/TubeMute-latest.apk"
        }
        val pageUrl = SHORT_DOWNLOAD_PAGE_URL
        availableUpdateVersion = remoteVersion
        availableUpdateApkUrl = directUrl
        availableUpdateReleaseUrl = releaseUrl.ifBlank { pageUrl }
        refreshTvStartScreenInfo()

        var message = getString(R.string.update_available_message, remoteVersion, appVersionName)
        if (isDebugBuild()) {
            message += getString(R.string.update_debug_signature_warning)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.update_available_title)
            .setMessage(message)
            .setPositiveButton(R.string.btn_download_update) { _, _ ->
                startInAppUpdateDownload(remoteVersion, directUrl, availableUpdateReleaseUrl)
            }
            .setNeutralButton(R.string.btn_download_page) { _, _ ->
                showNoBrowserUpdateDialog(pageUrl)
            }
            .setNegativeButton(R.string.btn_later, null)
            .show()
    }

    private fun resolveUpdateApkStorageFile(): File {
        val baseDir = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            cacheDir
        } else {
            externalCacheDir ?: cacheDir
        }
        val updatesDir = File(baseDir, ApkFileProvider.UPDATE_DIR_NAME)
        if (!updatesDir.exists()) {
            updatesDir.mkdirs()
        }
        return File(updatesDir, ApkFileProvider.UPDATE_FILE_NAME)
    }

    private fun startInAppUpdateDownload(
        remoteVersion: String,
        downloadUrl: String,
        releaseUrl: String
    ) {
        val cancelFlag = AtomicBoolean(false)
        updateDownloadCancelFlag?.set(true)
        updateDownloadCancelFlag = cancelFlag
        updateProgressDialog?.dismiss()

        val density = resources.displayMetrics.density
        val pad = (20 * density).toInt()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (12 * density).toInt(), pad, (8 * density).toInt())
        }
        val statusText = TextView(this).apply {
            text = getString(R.string.downloading_update)
            textSize = 14f
            setTextColor(Color.WHITE)
        }
        val progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
            isIndeterminate = true
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (12 * density).toInt()
            }
        }
        container.addView(statusText)
        container.addView(progressBar)

        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.update_available_title)
            .setView(container)
            .setCancelable(false)
            .setNegativeButton(R.string.update_cancel) { d, _ ->
                cancelFlag.set(true)
                d.dismiss()
            }
            .create()
        updateProgressDialog = dialog
        dialog.show()

        thread {
            val finalFile = resolveUpdateApkStorageFile()
            val partFile = File(finalFile.parentFile, "${finalFile.name}.part")
            try {
                if (partFile.exists()) partFile.delete()
                var currentUrl = downloadUrl
                var redirects = 0
                var conn: HttpURLConnection? = null
                try {
                    while (true) {
                        if (cancelFlag.get()) throw InterruptedException("Cancelled")
                        if (!OfflineVideoDownloader.isSafeExternalHttpsUrl(currentUrl)) {
                            throw Exception("Invalid HTTPS URL")
                        }
                        val nextConn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                            instanceFollowRedirects = false
                            connectTimeout = 15000
                            readTimeout = 30000
                            setRequestProperty("User-Agent", "TubeMute-Android/$appVersionName")
                            setRequestProperty("Accept", "application/vnd.android.package-archive,application/octet-stream,*/*")
                        }
                        val code = nextConn.responseCode
                        if (code in listOf(301, 302, 303, 307, 308)) {
                            val loc = nextConn.getHeaderField("Location")?.trim().orEmpty()
                            nextConn.disconnect()
                            if (loc.isBlank() || redirects >= 6) {
                                throw Exception("Too many redirects")
                            }
                            currentUrl = URL(URL(currentUrl), loc).toString()
                            redirects++
                            continue
                        }
                        if (code !in 200..299) {
                            nextConn.disconnect()
                            throw Exception("HTTP $code")
                        }
                        conn = nextConn
                        break
                    }

                    val activeConn = conn ?: throw Exception("No connection")
                    val totalBytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        activeConn.contentLengthLong
                    } else {
                        activeConn.contentLength.toLong()
                    }
                    var downloaded = 0L
                    var lastUiUpdateMs = 0L

                    activeConn.inputStream.use { inp ->
                        FileOutputStream(partFile).use { out ->
                            val buf = ByteArray(16384)
                            while (true) {
                                if (cancelFlag.get()) throw InterruptedException("Cancelled")
                                val read = inp.read(buf)
                                if (read <= 0) break
                                out.write(buf, 0, read)
                                downloaded += read
                                val nowMs = System.currentTimeMillis()
                                if (nowMs - lastUiUpdateMs >= 150L || (totalBytes > 0 && downloaded >= totalBytes)) {
                                    lastUiUpdateMs = nowMs
                                    val doneMb = downloaded / (1024.0 * 1024.0)
                                    runOnUiThread {
                                        if (cancelFlag.get() || isFinishing) return@runOnUiThread
                                        if (totalBytes > 0) {
                                            val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                            val totalMb = totalBytes / (1024.0 * 1024.0)
                                            progressBar.isIndeterminate = false
                                            progressBar.progress = pct
                                            statusText.text = getString(
                                                R.string.downloading_update_mb,
                                                remoteVersion,
                                                pct,
                                                doneMb,
                                                totalMb
                                            )
                                        } else {
                                            progressBar.isIndeterminate = true
                                            statusText.text = getString(
                                                R.string.downloading_update_only_mb,
                                                remoteVersion,
                                                doneMb
                                            )
                                        }
                                    }
                                }
                            }
                            out.flush()
                        }
                    }
                } finally {
                    conn?.disconnect()
                }

                if (cancelFlag.get()) {
                    partFile.delete()
                    return@thread
                }
                if (!partFile.exists() || partFile.length() < 100_000L) {
                    throw Exception("APK file incomplete")
                }
                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
                    try {
                        finalFile.setReadable(true, false)
                    } catch (_: Exception) {
                    }
                }

                runOnUiThread {
                    if (updateProgressDialog === dialog) {
                        try { dialog.dismiss() } catch (_: Exception) {}
                        updateProgressDialog = null
                    }
                    if (!isFinishing && !cancelFlag.get()) {
                        Toast.makeText(this, R.string.update_ready_install, Toast.LENGTH_SHORT).show()
                        launchApkInstaller(finalFile)
                    }
                }
            } catch (_: InterruptedException) {
                partFile.delete()
            } catch (e: Exception) {
                partFile.delete()
                runOnUiThread {
                    if (updateProgressDialog === dialog) {
                        try { dialog.dismiss() } catch (_: Exception) {}
                        updateProgressDialog = null
                    }
                    if (!isFinishing && !cancelFlag.get()) {
                        val errMsg = e.message ?: getString(R.string.unknown_error)
                        AlertDialog.Builder(this)
                            .setTitle(R.string.update_available_title)
                            .setMessage(getString(R.string.update_download_failed, errMsg))
                            .setPositiveButton(R.string.btn_retry) { _, _ ->
                                startInAppUpdateDownload(remoteVersion, downloadUrl, releaseUrl)
                            }
                            .setNeutralButton(R.string.btn_download_page) { _, _ ->
                                showNoBrowserUpdateDialog(SHORT_DOWNLOAD_PAGE_URL)
                            }
                            .setNegativeButton(R.string.btn_close, null)
                            .show()
                    }
                }
            }
        }
    }

    private fun launchApkInstaller(apkFile: File) {
        if (!apkFile.exists() || apkFile.length() < 100_000L) {
            Toast.makeText(this, R.string.update_installer_error, Toast.LENGTH_LONG).show()
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val canInstall = try {
                packageManager.canRequestPackageInstalls()
            } catch (_: Exception) {
                false
            }
            if (!canInstall) {
                pendingUpdateApkFile = apkFile
                awaitingInstallPermission = true
                showInstallPermissionDialog()
                return
            }
        }
        pendingUpdateApkFile = null
        awaitingInstallPermission = false
        val apkUri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            ApkFileProvider.buildApkUri(packageName)
        } else {
            Uri.fromFile(apkFile)
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(apkUri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                try {
                    @Suppress("DEPRECATION")
                    val legacyIntent = Intent(Intent.ACTION_INSTALL_PACKAGE).apply {
                        data = apkUri
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(legacyIntent)
                    return
                } catch (_: Exception) {
                }
            }
            Toast.makeText(this, R.string.update_installer_error, Toast.LENGTH_LONG).show()
            showNoBrowserUpdateDialog(SHORT_DOWNLOAD_PAGE_URL)
        }
    }

    private fun showInstallPermissionDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.install_permission_title)
            .setMessage(R.string.install_permission_message)
            .setPositiveButton(R.string.btn_open_settings) { _, _ ->
                val intents = mutableListOf<Intent>()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    intents.add(
                        Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:$packageName")
                        )
                    )
                }
                intents.add(Intent(Settings.ACTION_SECURITY_SETTINGS))
                intents.add(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.parse("package:$packageName")
                    )
                )
                var opened = false
                for (i in intents) {
                    try {
                        startActivity(i)
                        opened = true
                        break
                    } catch (_: Exception) {
                    }
                }
                if (!opened) {
                    awaitingInstallPermission = false
                    showNoBrowserUpdateDialog(SHORT_DOWNLOAD_PAGE_URL)
                }
            }
            .setNegativeButton(R.string.btn_later) { _, _ ->
                awaitingInstallPermission = false
                pendingUpdateApkFile = null
            }
            .show()
    }

    private fun openUrlInBrowser(url: String, fallbackPageUrl: String = SHORT_DOWNLOAD_PAGE_URL) {
        val uri = Uri.parse(url)
        val browserPkg = findRealBrowserPackage(uri)
        if (browserPkg == null) {
            showNoBrowserUpdateDialog(fallbackPageUrl.ifBlank { url })
            return
        }
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            setPackage(browserPkg)
        }
        try {
            startActivity(intent)
        } catch (_: Exception) {
            if (fallbackPageUrl.isNotBlank() && fallbackPageUrl != url) {
                openUrlInBrowser(fallbackPageUrl, fallbackPageUrl = "")
            } else {
                showNoBrowserUpdateDialog(fallbackPageUrl.ifBlank { url })
            }
        }
    }

    private fun copyUrlToClipboard(url: String, showToast: Boolean = true) {
        try {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("TubeMute URL", url))
            if (showToast) {
                Toast.makeText(this, getString(R.string.link_copied_toast, url.removePrefix("https://")), Toast.LENGTH_LONG).show()
            }
        } catch (_: Exception) {
        }
    }

    private fun showNoBrowserUpdateDialog(url: String) {
        val fullUrl = if (url.startsWith("https://", ignoreCase = true)) url else SHORT_DOWNLOAD_PAGE_URL
        val shortUrl = SHORT_DOWNLOAD_PAGE_URL.removePrefix("https://")
        val displayUrl = if (fullUrl.contains("uaserver.pp.ua/tm") || fullUrl.length > 48) {
            shortUrl
        } else {
            fullUrl.removePrefix("https://")
        }
        val effectiveFullUrl = if (displayUrl == shortUrl) SHORT_DOWNLOAD_PAGE_URL else fullUrl
        copyUrlToClipboard(effectiveFullUrl, showToast = false)

        val density = resources.displayMetrics.density
        val pad = (18 * density).toInt()
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (10 * density).toInt(), pad, (6 * density).toInt())
        }
        val msgView = TextView(this).apply {
            text = getString(R.string.no_browser_update_message, displayUrl)
            textSize = 15f
            setTextColor(Color.WHITE)
        }
        val linkView = TextView(this).apply {
            text = "🔗 $effectiveFullUrl"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setTextColor(Color.rgb(96, 165, 250))
            paintFlags = paintFlags or Paint.UNDERLINE_TEXT_FLAG
            isFocusable = true
            isFocusableInTouchMode = false
            isClickable = true
            setPadding((12 * density).toInt(), (10 * density).toInt(), (12 * density).toInt(), (10 * density).toInt())
            background = createTvAuthButtonBg(Color.rgb(30, 41, 59), Color.rgb(37, 99, 235))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (10 * density).toInt()
            }
            setOnClickListener {
                copyUrlToClipboard(effectiveFullUrl, showToast = true)
                val browserPkg = findRealBrowserPackage(Uri.parse(effectiveFullUrl))
                if (browserPkg != null) {
                    openUrlInBrowser(effectiveFullUrl, fallbackPageUrl = "")
                }
            }
        }
        wrapper.addView(msgView)
        wrapper.addView(linkView)

        AlertDialog.Builder(this)
            .setTitle(R.string.no_browser_update_title)
            .setView(wrapper)
            .setPositiveButton(R.string.btn_install_browser_tv) { _, _ ->
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=com.esaba.downloader")))
                } catch (_: Exception) {
                    try {
                        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("market://search?q=Downloader%20AFTVnews")))
                    } catch (_: Exception) {
                        Toast.makeText(this, R.string.update_open_error, Toast.LENGTH_LONG).show()
                    }
                }
            }
            .setNeutralButton(R.string.btn_copy_link) { _, _ ->
                copyUrlToClipboard(effectiveFullUrl, showToast = true)
            }
            .setNegativeButton(R.string.btn_close, null)
            .show()
    }

    private fun showSettingsDialog() {
        val entries = mutableListOf<Pair<String, () -> Unit>>()
        if (!isSmartphoneDevice()) {
            entries.add(getString(R.string.tv_home_menu) to { showTvStartScreen() })
        }
        if (availableUpdateVersion.isNotBlank() && compareVersions(availableUpdateVersion, appVersionName) > 0) {
            entries.add(
                getString(R.string.tv_start_update, availableUpdateVersion) to {
                    showUpdateAvailableDialog(
                        availableUpdateVersion,
                        availableUpdateApkUrl,
                        availableUpdateReleaseUrl
                    )
                }
            )
        }
        if (isSmartphoneDevice()) {
            entries.add(getString(R.string.settings_open_link) to { showOpenLinkDialog() })
            if (customBrowsingActive || (currentWebUrl.isNotBlank() && !isYouTubeHost(currentWebUrl))) {
                entries.add(
                    getString(R.string.settings_back_to_youtube) to {
                        openUrlInWebView(youtubeStartUrl(), customBrowsing = false)
                    }
                )
            }
        } else {
            entries.add(getString(R.string.settings_youtube_signin) to {
                hideTvStartScreen(loadIfNeeded = false)
                showTvYouTubeSignInChooserDialog()
            })
        }
        entries.add(getString(R.string.settings_language, currentLanguageLabel()) to { showLanguagePickerDialog() })
        entries.add(getString(R.string.settings_test_access) to { checkAccess() })
        entries.add(getString(R.string.settings_check_updates) to { checkForUpdates(manual = true) })
        entries.add(getString(R.string.settings_choose_device_account) to { launchAccountPicker() })
        entries.add(getString(R.string.settings_enter_email) to { showRegistrationDialog() })
        entries.add(getString(R.string.settings_reset_youtube_session) to { resetYouTubeSession() })
        entries.add(getString(R.string.settings_pro_info) to { showProInfoDialog() })
        if (currentPromoActive && currentPromoText.isNotBlank() && currentPromoUrl.isNotBlank()) {
            entries.add("\uD83D\uDCE2 $currentPromoText" to { openUrlInBrowser(currentPromoUrl) })
        }

        val labels = entries.map { it.first }.toTypedArray()
        val srvPart = if (serverPluginVersion.isNotBlank()) " · srv $serverPluginVersion" else ""
        val info = getString(
            R.string.settings_summary,
            appVersionName,
            displayEmail(),
            currentAccessSummary.ifBlank { "-" } + srvPart
        )
        AlertDialog.Builder(this)
            .setTitle("${getString(R.string.settings_title)} ($info)")
            .setItems(labels) { _, which ->
                entries.getOrNull(which)?.second?.invoke()
            }
            .setNegativeButton(R.string.btn_close, null)
            .show()
    }

    private fun showProInfoDialog() {
        val statusText = currentAccessSummary.ifBlank { "-" }
        val priceText = currentProPriceText.ifBlank { getString(R.string.pro_price_fallback) }
        if (!isSmartphoneDevice()) {
            val tmUrl = SHORT_DOWNLOAD_PAGE_URL
            copyUrlToClipboard(tmUrl, showToast = false)
            val message = getString(
                R.string.pro_info_message_tv,
                displayEmail(),
                statusText,
                priceText,
                tmUrl
            )
            AlertDialog.Builder(this)
                .setTitle(R.string.pro_info_title)
                .setMessage(message)
                .setPositiveButton(R.string.btn_refresh) { _, _ -> checkAccess(manual = true) }
                .setNeutralButton(R.string.btn_copy_link) { _, _ ->
                    copyUrlToClipboard(tmUrl, showToast = true)
                }
                .setNegativeButton(R.string.btn_close, null)
                .show()
            return
        }
        val message = getString(R.string.pro_info_message, displayEmail(), statusText, priceText)
        AlertDialog.Builder(this)
            .setTitle(R.string.pro_info_title)
            .setMessage(message)
            .setPositiveButton(R.string.btn_go_to_payment) { _, _ -> openPayment() }
            .setNegativeButton(R.string.btn_close, null)
            .show()
    }

    private fun showOpenLinkDialog(initialText: String = "") {
        val input = EditText(this).apply {
            hint = getString(R.string.open_link_hint)
            if (initialText.isNotBlank()) {
                setText(initialText)
            } else if (customBrowsingActive && currentWebUrl.isNotBlank()) {
                setText(currentWebUrl)
            }
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine(true)
            isFocusable = true
            isFocusableInTouchMode = true
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.open_link_title)
            .setMessage(R.string.open_link_message)
            .setView(input)
            .setPositiveButton(R.string.btn_open) { _, _ ->
                val raw = input.text.toString().trim()
                val validUrl = normalizeAndValidateUserUrl(raw)
                if (validUrl == null) {
                    Toast.makeText(this, R.string.err_invalid_url, Toast.LENGTH_LONG).show()
                    showOpenLinkDialog(raw)
                } else {
                    openUrlInWebView(validUrl, customBrowsing = !isYouTubeHost(validUrl))
                }
            }
            .setNeutralButton(R.string.btn_open_youtube) { _, _ ->
                openUrlInWebView(youtubeStartUrl(), customBrowsing = false)
            }
            .setNegativeButton(R.string.btn_close, null)
            .show()
    }

    private fun normalizeAndValidateUserUrl(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isBlank()) return null
        val withScheme = when {
            trimmed.startsWith("https://", ignoreCase = true) -> "https://" + trimmed.substring(8)
            trimmed.startsWith("http://", ignoreCase = true) -> "https://" + trimmed.substring(7)
            trimmed.contains("://") -> return null
            else -> "https://$trimmed"
        }
        return if (OfflineVideoDownloader.isSafeHttpsSyntaxAndLiteral(withScheme)) withScheme else null
    }

    private fun openUrlInWebView(targetUrl: String, customBrowsing: Boolean) {
        currentPromptedVideoId = ""
        videoPromptRunnable?.let { mainHandler.removeCallbacks(it) }
        videoPromptRunnable = null
        lastSniffedMp4Url = ""
        lastSniffedPageUrl = ""
        customBrowsingActive = customBrowsing
        currentWebUrl = targetUrl
        val player = webView
        if (player == null) {
            initYouTubePlayer(targetUrl)
        } else {
            player.loadUrl(targetUrl)
        }
    }

    private fun showTrialReminder(days: Int) {
        val isTv = !isSmartphoneDevice()
        val msg = if (isTv) {
            getString(R.string.trial_reminder_message_tv, days, SHORT_DOWNLOAD_PAGE_URL, displayEmail())
        } else {
            getString(R.string.trial_reminder_message, days)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.trial_reminder_title)
            .setMessage(msg)
            .setCancelable(false)
            .setPositiveButton(if (isTv) R.string.settings_pro_info else R.string.btn_pay) { _, _ -> showProInfoDialog() }
            .setNeutralButton(R.string.btn_continue_watching) { _, _ ->
                if (webView == null) initYouTubePlayer()
                triggerAutoUpdateCheckOnce()
            }
            .setNegativeButton(R.string.btn_exit) { _, _ -> finish() }
            .show()
    }

    private fun showConnectionError(details: String) {
        AlertDialog.Builder(this)
            .setTitle(R.string.connection_error_title)
            .setMessage(getString(R.string.connection_error_message, details))
            .setCancelable(false)
            .setPositiveButton(R.string.btn_retry) { _, _ -> checkAccess() }
            .setNeutralButton(R.string.settings_title) { _, _ -> showSettingsDialog() }
            .setNegativeButton(R.string.btn_exit) { _, _ -> finish() }
            .show()
    }

    private fun showPaywallDialog() {
        val isTv = !isSmartphoneDevice()
        if (isTv) {
            copyUrlToClipboard(SHORT_DOWNLOAD_PAGE_URL, showToast = false)
            AlertDialog.Builder(this)
                .setTitle(R.string.paywall_title)
                .setMessage(getString(R.string.paywall_message_tv, displayEmail(), SHORT_DOWNLOAD_PAGE_URL))
                .setCancelable(false)
                .setPositiveButton(R.string.btn_refresh) { _, _ -> checkAccess(manual = true) }
                .setNeutralButton(R.string.settings_title) { _, _ -> showSettingsDialog() }
                .setNegativeButton(R.string.btn_exit) { _, _ -> finish() }
                .show()
            return
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.paywall_title)
            .setMessage(getString(R.string.paywall_message, displayEmail()))
            .setCancelable(false)
            .setPositiveButton(R.string.btn_pay) { _, _ -> openPayment() }
            .setNeutralButton(R.string.settings_title) { _, _ -> showSettingsDialog() }
            .setNegativeButton(R.string.btn_exit) { _, _ -> finish() }
            .show()
    }

    private fun showBlockedDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.blocked_title)
            .setMessage(R.string.blocked_message)
            .setCancelable(false)
            .setPositiveButton(R.string.btn_exit) { _, _ -> finish() }
            .setNeutralButton(R.string.settings_title) { _, _ -> showSettingsDialog() }
            .show()
    }

    private fun openPayment() {
        val target = currentPaymentUrl.ifBlank { SHORT_DOWNLOAD_PAGE_URL }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(target)))
        } catch (_: Exception) {
            Toast.makeText(this, R.string.payment_link_error, Toast.LENGTH_LONG).show()
        }
    }

    private fun youtubeStartUrl(): String {
        val isAndroidTv = packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
        return if (isAndroidTv) "https://www.youtube.com/tv" else "https://m.youtube.com"
    }

    private fun isYouTubeHost(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val host = try {
            Uri.parse(rawUrl).host?.lowercase(Locale.ROOT).orEmpty()
        } catch (_: Exception) {
            ""
        }
        return host == "youtube.com" || host.endsWith(".youtube.com") || host == "youtu.be"
    }

    private fun isInternalAuthOrYouTubeHost(rawHost: String?): Boolean {
        val h = rawHost?.lowercase(Locale.ROOT)?.trim().orEmpty()
        if (h.isBlank()) return false
        if (h == "youtube.com" || h.endsWith(".youtube.com") || h == "youtu.be" ||
            h == "youtube-nocookie.com" || h.endsWith(".youtube-nocookie.com") ||
            h == "gstatic.com" || h.endsWith(".gstatic.com") ||
            h == "googleapis.com" || h.endsWith(".googleapis.com") ||
            h == "googleusercontent.com" || h.endsWith(".googleusercontent.com") ||
            h == "ggpht.com" || h.endsWith(".ggpht.com") ||
            h == "ytimg.com" || h.endsWith(".ytimg.com")
        ) {
            return true
        }
        return h.matches(Regex("^([a-z0-9-]+\\.)*google\\.[a-z]{2,3}(\\.[a-z]{2})?$"))
    }

    private fun isGoogleAuthUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val host = try {
            Uri.parse(rawUrl).host?.lowercase(Locale.ROOT).orEmpty()
        } catch (_: Exception) {
            ""
        }
        return host.startsWith("accounts.") ||
            host.startsWith("myaccount.") ||
            host.startsWith("consent.") ||
            host.startsWith("gds.")
    }

    private fun isBlockedAdOrCasinoHost(rawHost: String?): Boolean {
        val h = rawHost?.lowercase(Locale.ROOT)?.trim().orEmpty()
        if (h.isBlank()) return false
        if (h.startsWith("adservice.google.")) return true
        if (BLOCKED_AD_DOMAINS.any { h == it || h.endsWith(".$it") }) return true
        return BLOCKED_HOST_REGEX.containsMatchIn(h)
    }

    private fun isBlockedAdUrl(rawUrl: String?): Boolean {
        if (rawUrl.isNullOrBlank()) return false
        val uri = try { Uri.parse(rawUrl) } catch (_: Exception) { return false }
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (isBlockedAdOrCasinoHost(host)) return true
        val lower = rawUrl.lowercase(Locale.ROOT)
        if (host == "youtube.com" || host.endsWith(".youtube.com")) {
            return lower.contains("/pagead/") ||
                lower.contains("/api/stats/ads") ||
                lower.contains("/ptracking") ||
                lower.contains("/get_midroll_info") ||
                lower.contains("/youtubei/v1/player/ad_break") ||
                lower.contains("adformat=") ||
                lower.contains("ad_type=")
        }
        return lower.contains("/vast") ||
            lower.contains("preroll") ||
            lower.contains("popunder") ||
            lower.contains("clickunder") ||
            lower.contains("/adfox/") ||
            lower.contains("/adserver/")
    }

    private fun registrableDomain(rawHost: String?): String {
        val parts = rawHost?.lowercase(Locale.ROOT)?.trim()?.split('.')?.filter { it.isNotBlank() }.orEmpty()
        return if (parts.size >= 2) "${parts[parts.size - 2]}.${parts[parts.size - 1]}" else parts.joinToString(".")
    }

    private fun isSameSiteHost(host: String, referenceUrl: String): Boolean {
        val refHost = try {
            Uri.parse(referenceUrl).host?.lowercase(Locale.ROOT).orEmpty()
        } catch (_: Exception) {
            ""
        }
        if (refHost.isBlank()) return false
        return registrableDomain(host) == registrableDomain(refHost)
    }

    private fun handleNavigationUrl(uri: Uri?, hasGesture: Boolean, isMainFrame: Boolean): Boolean {
        val scheme = uri?.scheme?.lowercase(Locale.ROOT) ?: return true
        val host = uri.host?.lowercase(Locale.ROOT) ?: return true
        if (isBlockedAdOrCasinoHost(host)) {
            return true
        }
        if (scheme == "https" && isInternalAuthOrYouTubeHost(host)) {
            if (isSmartphoneDevice() && customBrowsingActive && isMainFrame && !hasGesture) {
                return true
            }
            return false
        }
        if (isSmartphoneDevice() && customBrowsingActive) {
            if (scheme != "https" || !OfflineVideoDownloader.isSafeHttpsSyntaxAndLiteral(uri.toString())) {
                return true
            }
            val sameSite = isSameSiteHost(host, currentWebUrl)
            if (isMainFrame && !sameSite) {
                if (!hasGesture) return true
                val lower = uri.toString().lowercase(Locale.ROOT)
                if (lower.contains("/click") || lower.contains("/go/") || lower.contains("/out/") ||
                    lower.contains("/away") || lower.contains("subid=") || lower.contains("click_id=") ||
                    lower.contains("aff_id=") || lower.contains("777")
                ) {
                    return true
                }
            }
            return false
        }
        return true
    }

    private fun createTvStartScreen(): FrameLayout {
        val density = resources.displayMetrics.density
        val root = FrameLayout(this).apply {
            setBackgroundColor(Color.rgb(11, 18, 32))
            isClickable = true
            isFocusable = false
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        }

        val card = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding((32 * density).toInt(), (28 * density).toInt(), (32 * density).toInt(), (24 * density).toInt())
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 20f * density
                setColor(Color.rgb(17, 28, 51))
                setStroke((1 * density).toInt(), Color.rgb(36, 53, 84))
            }
            layoutParams = FrameLayout.LayoutParams(
                (680 * density).toInt(),
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.CENTER
            )
        }

        val brandView = TextView(this).apply {
            text = "TubeMute"
            setTextColor(Color.WHITE)
            textSize = 36f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            isFocusable = false
        }
        val subtitleView = TextView(this).apply {
            setTextColor(Color.rgb(148, 163, 184))
            textSize = 14f
            gravity = Gravity.CENTER
            isFocusable = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (6 * density).toInt()
                bottomMargin = (24 * density).toInt()
            }
        }
        tvStartSubtitleView = subtitleView

        fun makeActionBtn(label: String, baseColor: Int, focusedColor: Int): TextView {
            return TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 17f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                isFocusable = true
                isFocusableInTouchMode = false
                isClickable = true
                background = createTvAuthButtonBg(baseColor, focusedColor)
                setPadding((22 * density).toInt(), (14 * density).toInt(), (22 * density).toInt(), (14 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = (8 * density).toInt()
                    marginEnd = (8 * density).toInt()
                }
            }
        }

        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }
        val watchBtn = makeActionBtn(
            getString(R.string.tv_start_watch),
            Color.rgb(225, 29, 72),
            Color.rgb(244, 63, 94)
        ).apply {
            setOnClickListener { hideTvStartScreen(loadIfNeeded = true) }
        }
        val settingsBtn = makeActionBtn(
            getString(R.string.tv_start_settings),
            Color.rgb(30, 41, 59),
            Color.rgb(51, 65, 85)
        ).apply {
            setOnClickListener { showSettingsDialog() }
        }
        val proBtn = makeActionBtn(
            getString(R.string.tv_start_pro),
            Color.rgb(30, 58, 138),
            Color.rgb(37, 99, 235)
        ).apply {
            setOnClickListener { showProInfoDialog() }
        }
        tvStartWatchBtn = watchBtn
        row.addView(watchBtn)
        row.addView(settingsBtn)
        row.addView(proBtn)

        val updateBtn = makeActionBtn(
            "",
            Color.rgb(21, 128, 61),
            Color.rgb(22, 163, 74)
        ).apply {
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (14 * density).toInt()
            }
            setOnClickListener {
                if (availableUpdateVersion.isNotBlank()) {
                    showUpdateAvailableDialog(
                        availableUpdateVersion,
                        availableUpdateApkUrl,
                        availableUpdateReleaseUrl
                    )
                }
            }
        }
        tvStartUpdateBtn = updateBtn

        val promoHolder = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (16 * density).toInt()
            }
        }
        tvStartPromoContainer = promoHolder

        val hintView = TextView(this).apply {
            text = getString(R.string.tv_start_hint)
            setTextColor(Color.rgb(148, 163, 184))
            textSize = 13f
            gravity = Gravity.CENTER
            isFocusable = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (20 * density).toInt()
            }
        }

        card.addView(brandView)
        card.addView(subtitleView)
        card.addView(row)
        card.addView(updateBtn)
        card.addView(promoHolder)
        card.addView(hintView)
        root.addView(card)
        tvStartScreen = root
        refreshTvStartScreenInfo()
        return root
    }

    private fun refreshTvStartScreenInfo() {
        val srvPart = if (serverPluginVersion.isNotBlank()) " · srv $serverPluginVersion" else ""
        tvStartSubtitleView?.text = getString(
            R.string.tv_start_subtitle,
            appVersionName,
            displayEmail(),
            currentAccessSummary.ifBlank { "-" } + srvPart
        )
        val hasUpd = availableUpdateVersion.isNotBlank() &&
            compareVersions(availableUpdateVersion, appVersionName) > 0
        tvStartUpdateBtn?.apply {
            if (hasUpd) {
                text = getString(R.string.tv_start_update, availableUpdateVersion)
                visibility = View.VISIBLE
            } else {
                visibility = View.GONE
            }
        }
    }

    private fun showTvStartScreen() {
        if (isSmartphoneDevice()) return
        val start = tvStartScreen ?: return
        pauseWebVideoPlayback()
        refreshTvStartScreenInfo()
        start.visibility = View.VISIBLE
        tvAuthHelperBar?.visibility = View.GONE
        updatePromoBannerUi()
        tvStartWatchBtn?.requestFocus()
    }

    private fun hideTvStartScreen(loadIfNeeded: Boolean) {
        if (isSmartphoneDevice()) return
        tvStartScreen?.visibility = View.GONE
        updatePromoBannerUi()
        val player = webView ?: return
        if (loadIfNeeded && !tvPlayerLoaded) {
            tvPlayerLoaded = true
            val startUrl = currentWebUrl.ifBlank { youtubeStartUrl() }
            currentWebUrl = startUrl
            player.loadUrl(startUrl)
        }
        player.requestFocus()
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun attachDragOrClick(target: View, bar: View, parent: FrameLayout, onClick: () -> Unit) {
        val slop = 8f * resources.displayMetrics.density
        var downRawX = 0f
        var downRawY = 0f
        var startX = 0f
        var startY = 0f
        var dragging = false
        target.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startX = bar.x
                    startY = bar.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downRawX
                    val dy = event.rawY - downRawY
                    if (!dragging && kotlin.math.hypot(dx.toDouble(), dy.toDouble()) > slop) {
                        dragging = true
                    }
                    if (dragging) {
                        val maxX = (parent.width - bar.width).coerceAtLeast(0).toFloat()
                        val maxY = (parent.height - bar.height).coerceAtLeast(0).toFloat()
                        bar.x = (startX + dx).coerceIn(0f, maxX)
                        bar.y = (startY + dy).coerceIn(0f, maxY)
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    if (!dragging) {
                        v.performClick()
                        onClick()
                    }
                    true
                }
                else -> false
            }
        }
    }

    private fun createSmartphoneControlsBar(parent: FrameLayout): LinearLayout {
        val density = resources.displayMetrics.density
        val btnSizePx = (34 * density).toInt()
        val padPx = (4 * density).toInt()
        val leftMarginPx = (10 * density).toInt()
        val bottomMarginPx = (72 * density).toInt()

        val barBg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = (20 * density)
            setColor(Color.argb(175, 15, 23, 42))
            setStroke((1 * density).toInt(), Color.argb(95, 255, 255, 255))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = barBg
            alpha = 0.85f
            setPadding(padPx, padPx, padPx, padPx)
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.START
            ).apply {
                leftMargin = leftMarginPx
                bottomMargin = bottomMarginPx
            }
        }

        val urlBtn = TextView(this).apply {
            text = getString(R.string.btn_url_short)
            setTextColor(Color.WHITE)
            textSize = 11f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            contentDescription = getString(R.string.open_link_title)
            layoutParams = LinearLayout.LayoutParams(btnSizePx, btnSizePx)
        }
        val divider = View(this).apply {
            setBackgroundColor(Color.argb(70, 255, 255, 255))
            layoutParams = LinearLayout.LayoutParams((1 * density).toInt(), (18 * density).toInt()).apply {
                leftMargin = (2 * density).toInt()
                rightMargin = (2 * density).toInt()
            }
        }
        val settingsBtn = TextView(this).apply {
            text = "\u2699"
            setTextColor(Color.WHITE)
            textSize = 16f
            gravity = Gravity.CENTER
            contentDescription = getString(R.string.settings_title)
            layoutParams = LinearLayout.LayoutParams(btnSizePx, btnSizePx)
        }

        attachDragOrClick(urlBtn, bar, parent) { showOpenLinkDialog() }
        attachDragOrClick(settingsBtn, bar, parent) { showSettingsDialog() }

        bar.addView(urlBtn)
        bar.addView(divider)
        bar.addView(settingsBtn)
        return bar
    }

    private fun createTvAuthButtonBg(baseColor: Int, focusedColor: Int): StateListDrawable {
        val density = resources.displayMetrics.density
        val radius = 10f * density
        val focusedDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(focusedColor)
            setStroke((3 * density).toInt(), Color.rgb(250, 204, 21))
        }
        val normalDrawable = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(baseColor)
            setStroke((1 * density).toInt(), Color.argb(110, 255, 255, 255))
        }
        return StateListDrawable().apply {
            addState(intArrayOf(android.R.attr.state_focused), focusedDrawable)
            addState(intArrayOf(android.R.attr.state_pressed), focusedDrawable)
            addState(intArrayOf(), normalDrawable)
        }
    }

    private fun hideSoftKeyboard() {
        try {
            val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as? InputMethodManager
            val token = currentFocus?.windowToken ?: webView?.windowToken ?: rootContainer?.windowToken
            if (token != null) {
                imm?.hideSoftInputFromWindow(token, 0)
            }
        } catch (_: Exception) {
        }
    }

    private fun createTvAuthHelperBar(): LinearLayout {
        val density = resources.displayMetrics.density
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setBackgroundColor(Color.rgb(15, 23, 42))
            setPadding((14 * density).toInt(), (7 * density).toInt(), (14 * density).toInt(), (8 * density).toInt())
            visibility = View.GONE
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val hintView = TextView(this).apply {
            text = getString(R.string.tv_auth_helper_hint)
            setTextColor(Color.rgb(191, 219, 254))
            textSize = 12f
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            isFocusable = false
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                bottomMargin = (5 * density).toInt()
            }
        }
        bar.addView(hintView)

        val btnRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        fun makeBtn(label: String, baseColor: Int, focusedColor: Int): TextView {
            return TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 14f
                setTypeface(null, Typeface.BOLD)
                gravity = Gravity.CENTER
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                isFocusable = true
                isFocusableInTouchMode = false
                isClickable = true
                background = createTvAuthButtonBg(baseColor, focusedColor)
                setPadding((16 * density).toInt(), (8 * density).toInt(), (16 * density).toInt(), (8 * density).toInt())
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    marginStart = (6 * density).toInt()
                    marginEnd = (6 * density).toInt()
                }
            }
        }

        val inputBtn = makeBtn(
            getString(R.string.tv_auth_btn_input_email),
            Color.rgb(30, 64, 175),
            Color.rgb(37, 99, 235)
        ).apply {
            setOnClickListener { showTvAuthInputDialog() }
        }
        val nextBtn = makeBtn(
            getString(R.string.tv_auth_btn_next),
            Color.rgb(21, 128, 61),
            Color.rgb(22, 163, 74)
        ).apply {
            setOnClickListener { clickGoogleAuthNextButton() }
        }
        val qrBtn = makeBtn(
            getString(R.string.tv_auth_btn_qr),
            Color.rgb(51, 65, 85),
            Color.rgb(225, 29, 72)
        ).apply {
            setOnClickListener { openTvQrSignInScreen() }
        }

        tvAuthInputBtn = inputBtn
        tvAuthNextBtn = nextBtn
        tvAuthQrBtn = qrBtn
        btnRow.addView(inputBtn)
        btnRow.addView(nextBtn)
        btnRow.addView(qrBtn)
        bar.addView(btnRow)
        return bar
    }

    private fun openTvQrSignInScreen() {
        val player = webView
        var wentBackToYouTube = false
        if (player != null) {
            val list = player.copyBackForwardList()
            val idx = list.currentIndex
            for (i in idx - 1 downTo 0) {
                val u = list.getItemAtIndex(i)?.url.orEmpty()
                if (isYouTubeHost(u)) {
                    player.goBackOrForward(i - idx)
                    wentBackToYouTube = true
                    break
                }
            }
        }
        if (!wentBackToYouTube) {
            openUrlInWebView("https://www.youtube.com/tv#/z/signin", customBrowsing = false)
        }
        mainHandler.postDelayed({
            if (!isFinishing) showTvQrSignInGuideDialog()
        }, 450L)
    }

    private fun updateTvAuthHelperVisibility(url: String?) {
        val bar = tvAuthHelperBar ?: return
        if (isSmartphoneDevice()) {
            bar.visibility = View.GONE
            return
        }
        val show = isGoogleAuthUrl(url) && tvStartScreen?.visibility != View.VISIBLE
        val wasVisible = bar.visibility == View.VISIBLE
        bar.visibility = if (show) View.VISIBLE else View.GONE
        if (show) {
            promoBannerView?.visibility = View.GONE
            if (!wasVisible) {
                scheduleTvAuthStepRefresh(autoFocus = true)
            }
        } else {
            tvAuthScanRunnable?.let { mainHandler.removeCallbacks(it) }
            tvAuthScanRunnable = null
            updatePromoBannerUi()
            if (wasVisible && tvStartScreen?.visibility != View.VISIBLE) {
                webView?.requestFocus()
            }
        }
    }

    private fun scheduleTvAuthStepRefresh(autoFocus: Boolean) {
        if (isSmartphoneDevice()) return
        tvAuthScanRunnable?.let { mainHandler.removeCallbacks(it) }
        val r = Runnable {
            if (!isFinishing && isGoogleAuthUrl(currentWebUrl)) {
                refreshTvAuthStepFromDom(autoFocus)
            }
        }
        tvAuthScanRunnable = r
        mainHandler.postDelayed(r, 350L)
        mainHandler.postDelayed({
            if (!isFinishing && isGoogleAuthUrl(currentWebUrl)) {
                refreshTvAuthStepFromDom(false)
            }
        }, 1150L)
    }

    private fun refreshTvAuthStepFromDom(autoFocus: Boolean) {
        val player = webView ?: return
        if (isSmartphoneDevice() || !isGoogleAuthUrl(currentWebUrl)) return
        val js = """
            (function() {
              if (!window.__tmTvAuthKeyBound) {
                window.__tmTvAuthKeyBound = true;
                document.addEventListener('keydown', function(e) {
                  if (e && (e.key === 'Enter' || e.keyCode === 13) && e.target && e.target.tagName === 'INPUT') {
                    setTimeout(function() {
                      var b = document.querySelector('#identifierNext button, #identifierNext [role="button"], #passwordNext button, #passwordNext [role="button"], #submit_approve_access button, button[type="submit"], input[type="submit"]');
                      if (b) { try { b.click(); } catch (err) {} }
                    }, 120);
                  }
                }, true);
              }
              var inputs = document.querySelectorAll('input:not([type="hidden"]):not([disabled])');
              for (var i = 0; i < inputs.length; i++) {
                var el = inputs[i];
                var r = el.getBoundingClientRect();
                var cs = window.getComputedStyle(el);
                if (r.width > 10 && r.height > 10 && cs.display !== 'none' && cs.visibility !== 'hidden') {
                  var t = (el.type || '').toLowerCase();
                  var n = (el.name || '').toLowerCase();
                  var id = (el.id || '').toLowerCase();
                  var ac = (el.getAttribute('autocomplete') || '').toLowerCase();
                  if (t === 'password' || n === 'password' || n === 'passwd' || ac.indexOf('password') !== -1) return 'password';
                  if (t === 'email' || id === 'identifierid' || n === 'identifier' || n === 'email' || ac === 'username') return 'email';
                  return 'text';
                }
              }
              return 'none';
            })();
        """.trimIndent()
        player.evaluateJavascript(js) { raw ->
            if (isFinishing || !isGoogleAuthUrl(currentWebUrl)) return@evaluateJavascript
            val step = raw?.trim()?.trim('"').orEmpty().ifBlank { "none" }
            tvAuthDetectedStep = step
            tvAuthInputBtn?.apply {
                text = when (step) {
                    "password" -> getString(R.string.tv_auth_btn_input_password)
                    "text" -> getString(R.string.tv_auth_btn_input_text)
                    else -> getString(R.string.tv_auth_btn_input_email)
                }
                alpha = if (step == "none") 0.65f else 1f
            }
            if (autoFocus && tvAuthHelperBar?.visibility == View.VISIBLE) {
                player.evaluateJavascript(
                    "(function(){if(document.activeElement&&document.activeElement.tagName==='INPUT'&&document.activeElement.blur){document.activeElement.blur();}})();",
                    null
                )
                if (step == "none") {
                    tvAuthNextBtn?.requestFocus()
                } else {
                    tvAuthInputBtn?.requestFocus()
                }
                hideSoftKeyboard()
            }
        }
    }

    private fun showTvAuthInputDialog() {
        val step = tvAuthDetectedStep
        val isPassword = step == "password"
        val isEmail = step == "email" || step == "none"

        val titleRes = when (step) {
            "password" -> R.string.tv_auth_input_title_password
            "text" -> R.string.tv_auth_input_title_text
            else -> R.string.tv_auth_input_title_email
        }

        val input = EditText(this).apply {
            setSingleLine(true)
            imeOptions = EditorInfo.IME_ACTION_DONE
            isFocusable = true
            isFocusableInTouchMode = true
            inputType = when {
                isPassword -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                isEmail -> InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS
                else -> InputType.TYPE_CLASS_TEXT
            }
            if (isEmail && currentEmail.isNotBlank() && !currentEmail.endsWith(GUEST_DOMAIN)) {
                setText(currentEmail)
                setSelection(currentEmail.length)
            } else {
                hint = if (isEmail) getString(R.string.reg_hint) else ""
            }
        }

        val density = resources.displayMetrics.density
        val pad = (18 * density).toInt()
        val wrapper = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, (8 * density).toInt(), pad, 0)
            addView(input)
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle(titleRes)
            .setView(wrapper)
            .setPositiveButton(R.string.tv_auth_btn_fill_next) { _, _ ->
                fillGoogleAuthInput(input.text.toString(), submitNext = true)
            }
            .setNeutralButton(R.string.tv_auth_btn_fill_only) { _, _ ->
                fillGoogleAuthInput(input.text.toString(), submitNext = false)
            }
            .setNegativeButton(R.string.btn_close, null)
            .create()

        input.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) {
                val value = input.text.toString()
                dialog.dismiss()
                fillGoogleAuthInput(value, submitNext = true)
                true
            } else {
                false
            }
        }

        dialog.show()
        input.requestFocus()
    }

    private fun fillGoogleAuthInput(rawValue: String, submitNext: Boolean) {
        val player = webView ?: return
        val quoted = JSONObject.quote(rawValue)
        val submitFlag = if (submitNext) "true" else "false"
        val js = """
            (function() {
              var val = $quoted;
              var submitAfter = $submitFlag;
              var inputs = document.querySelectorAll('input:not([type="hidden"]):not([disabled])');
              var target = null;
              for (var i = 0; i < inputs.length; i++) {
                var el = inputs[i];
                var r = el.getBoundingClientRect();
                var cs = window.getComputedStyle(el);
                if (r.width > 10 && r.height > 10 && cs.display !== 'none' && cs.visibility !== 'hidden') {
                  target = el;
                  break;
                }
              }
              if (!target) return 'NO_INPUT';
              try { target.focus(); } catch (e) {}
              try {
                var desc = Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype, 'value');
                if (desc && desc.set) {
                  desc.set.call(target, val);
                } else {
                  target.value = val;
                }
              } catch (e) {
                target.value = val;
              }
              try { target.dispatchEvent(new Event('input', { bubbles: true })); } catch (e) {}
              try { target.dispatchEvent(new Event('change', { bubbles: true })); } catch (e) {}
              try { target.dispatchEvent(new KeyboardEvent('keyup', { bubbles: true, key: 'Enter' })); } catch (e) {}
              if (submitAfter) {
                setTimeout(function() {
                  var nextBtn = document.querySelector('#identifierNext button, #identifierNext [role="button"], #passwordNext button, #passwordNext [role="button"], #submit_approve_access button, button[type="submit"], input[type="submit"]');
                  if (nextBtn) {
                    try { nextBtn.click(); } catch (e) {}
                  }
                }, 180);
              }
              return 'OK';
            })();
        """.trimIndent()
        player.evaluateJavascript(js) { raw ->
            val res = raw?.trim()?.trim('"').orEmpty()
            if (res == "NO_INPUT") {
                Toast.makeText(this, R.string.tv_auth_no_input_found, Toast.LENGTH_LONG).show()
                tvAuthNextBtn?.requestFocus()
            } else if (submitNext) {
                scheduleTvAuthStepRefresh(autoFocus = true)
            }
        }
    }

    private fun clickGoogleAuthNextButton() {
        val player = webView ?: return
        val js = """
            (function() {
              var direct = document.querySelector('#identifierNext button, #identifierNext [role="button"], #passwordNext button, #passwordNext [role="button"], #submit_approve_access button, #submit_approve_access, button[name="confirm"], button[type="submit"], input[type="submit"]');
              if (direct) {
                try { direct.click(); return 'OK'; } catch (e) {}
              }
              var btns = document.querySelectorAll('button, [role="button"]');
              var goodWords = ['next','continue','allow','agree','confirm','yes','далі','продовжити','дозволити','прийняти','підтвердити','далее','продолжить','разрешить','подтвердить'];
              var badWords = ['forgot','create','cancel','back','skip','learn','забули','створити','скасувати','назад','забыли','создать','отмена'];
              for (var i = 0; i < btns.length; i++) {
                var b = btns[i];
                var r = b.getBoundingClientRect();
                if (r.width <= 10 || r.height <= 10) continue;
                var txt = (b.innerText || b.textContent || '').toLowerCase().trim();
                var isBad = badWords.some(function(w) { return txt.indexOf(w) !== -1; });
                if (isBad) continue;
                var isGood = goodWords.some(function(w) { return txt.indexOf(w) !== -1; });
                if (isGood) {
                  try { b.click(); return 'OK'; } catch (e) {}
                }
              }
              return 'NOT_FOUND';
            })();
        """.trimIndent()
        player.evaluateJavascript(js) {
            scheduleTvAuthStepRefresh(autoFocus = true)
        }
    }

    private fun showTvQrSignInGuideDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.tv_auth_qr_guide_title)
            .setMessage(R.string.tv_auth_qr_guide_message)
            .setPositiveButton(R.string.btn_continue_watching, null)
            .show()
    }

    private fun showTvYouTubeSignInChooserDialog() {
        val items = arrayOf(
            getString(R.string.tv_signin_method_qr),
            getString(R.string.tv_signin_method_remote)
        )
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_youtube_signin)
            .setItems(items) { _, which ->
                if (which == 0) {
                    openUrlInWebView("https://www.youtube.com/tv#/z/signin", customBrowsing = false)
                    mainHandler.postDelayed({
                        if (!isFinishing) showTvQrSignInGuideDialog()
                    }, 450L)
                } else {
                    openUrlInWebView(
                        "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fwww.youtube.com%2Ftv",
                        customBrowsing = false
                    )
                }
            }
            .setNegativeButton(R.string.btn_close, null)
            .show()
    }

    @SuppressLint("SetJavaScriptEnabled", "JavascriptInterface")
    private fun initYouTubePlayer(initialUrl: String = youtubeStartUrl()) {
        customView = null
        customViewCallback = null
        val player = WebView(this)
        webView = player

        val container = FrameLayout(this)
        rootContainer = container
        if (isSmartphoneDevice()) {
            tvAuthHelperBar = null
            tvAuthInputBtn = null
            tvAuthNextBtn = null
            tvAuthQrBtn = null
            tvStartScreen = null
            tvStartSubtitleView = null
            tvStartUpdateBtn = null
            tvStartWatchBtn = null
            tvStartPromoContainer = null
            container.addView(
                player,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
            val controls = createSmartphoneControlsBar(container)
            smartphoneControlsBar = controls
            container.addView(controls)
        } else {
            smartphoneControlsBar = null
            val column = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }
            val helperBar = createTvAuthHelperBar()
            tvAuthHelperBar = helperBar
            column.addView(helperBar)
            column.addView(
                player,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    0,
                    1f
                )
            )
            container.addView(column)
            val startOverlay = createTvStartScreen()
            container.addView(startOverlay)
        }
        setContentView(container)
        updatePromoBannerUi()

        player.isFocusable = true
        player.isFocusableInTouchMode = true
        if (isSmartphoneDevice()) {
            player.requestFocus()
        } else {
            tvStartWatchBtn?.requestFocus()
        }

        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            cookieManager.setAcceptThirdPartyCookies(player, true)
        }

        val settings: WebSettings = player.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.loadsImagesAutomatically = true
        settings.mediaPlaybackRequiresUserGesture = false
        settings.javaScriptCanOpenWindowsAutomatically = true
        settings.setSupportMultipleWindows(false)
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        val defaultUa = settings.userAgentString.orEmpty()
        if (defaultUa.isNotBlank()) {
            settings.userAgentString = defaultUa
                .replace(Regex(";\\s*wv(?=\\s*[;)])"), "")
                .replace("Version/4.0 ", "")
        }
        currentWebUserAgent = settings.userAgentString.orEmpty()

        if (isSmartphoneDevice()) {
            player.addJavascriptInterface(ExternalVideoBridge(), "TubeMuteBridge")
        }

        player.webChromeClient = object : WebChromeClient() {
            override fun getDefaultVideoPoster(): Bitmap {
                return transparentVideoPoster ?: Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888).also {
                    it.eraseColor(Color.TRANSPARENT)
                    transparentVideoPoster = it
                }
            }
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null) return
                if (customView != null) { callback?.onCustomViewHidden(); return }
                previousSystemUiVisibility = window.decorView.systemUiVisibility
                customView = view
                customViewCallback = callback
                smartphoneControlsBar?.visibility = View.GONE
                rootContainer?.visibility = View.GONE
                setContentView(view)
                window.decorView.systemUiVisibility = immersiveSystemUiFlags()
                view.requestFocus()
            }
            override fun onHideCustomView() { hideCustomView() }
        }
        if (isSmartphoneDevice()) {
            player.setDownloadListener { url, _, contentDisposition, mimetype, _ ->
                val raw = url?.trim().orEmpty()
                if (raw.isBlank()) return@setDownloadListener
                val safeUrl = when {
                    raw.startsWith("https://", ignoreCase = true) -> raw
                    raw.startsWith("http://", ignoreCase = true) -> "https://" + raw.substring(7)
                    else -> ""
                }
                if (safeUrl.isBlank() || !OfflineVideoDownloader.isSafeHttpsSyntaxAndLiteral(safeUrl)) {
                    return@setDownloadListener
                }
                val host = try { Uri.parse(safeUrl).host.orEmpty() } catch (_: Exception) { "" }
                if (isBlockedAdOrCasinoHost(host) || isBlockedAdUrl(safeUrl)) {
                    return@setDownloadListener
                }
                val mimeLower = mimetype?.lowercase(Locale.ROOT).orEmpty()
                val dispLower = contentDisposition?.lowercase(Locale.ROOT).orEmpty()
                val looksLikeVideo = mimeLower.startsWith("video/") ||
                    isLikelyProgressiveMp4Url(safeUrl) ||
                    dispLower.contains(".mp4") ||
                    dispLower.contains(".m4v")
                if (looksLikeVideo) {
                    startExternalVideoDownload(safeUrl, player.title.orEmpty(), currentWebUrl)
                }
            }
        }
        player.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) request?.url else null
                val hasGesture = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) request?.hasGesture() ?: true else true
                val isMainFrame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) request?.isForMainFrame ?: true else true
                return handleNavigationUrl(uri, hasGesture, isMainFrame)
            }

            @Deprecated("Deprecated in Java")
            override fun shouldOverrideUrlLoading(view: WebView?, url: String?): Boolean {
                return handleNavigationUrl(url?.let { Uri.parse(it) }, hasGesture = true, isMainFrame = true)
            }

            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    val reqUrl = request?.url?.toString().orEmpty()
                    val reqHost = request?.url?.host?.lowercase(Locale.ROOT).orEmpty()
                    if (isBlockedAdOrCasinoHost(reqHost) || isBlockedAdUrl(reqUrl)) {
                        val lower = reqUrl.lowercase(Locale.ROOT)
                        val isJson = lower.contains("/youtubei/") ||
                            lower.contains("/get_midroll_info") ||
                            lower.contains("alt=json")
                        val mime = if (isJson) "application/json" else "text/plain"
                        val payload = if (isJson) "{}" else ""
                        val headers = mapOf("Access-Control-Allow-Origin" to "*")
                        return WebResourceResponse(
                            mime,
                            "utf-8",
                            200,
                            "OK",
                            headers,
                            ByteArrayInputStream(payload.toByteArray(Charsets.UTF_8))
                        )
                    }
                    if (isSmartphoneDevice() && !customBrowsingActive &&
                        reqHost.endsWith("googlevideo.com") && reqUrl.contains("/videoplayback") &&
                        !reqUrl.contains("source=yt_live_broadcast") && !reqUrl.contains("&live=1")
                    ) {
                        val method = request?.method ?: "GET"
                        val lowerReq = reqUrl.lowercase(Locale.ROOT)
                        val isDirectGet = method.equals("GET", ignoreCase = true) &&
                            !lowerReq.contains("sabr=1") &&
                            !lowerReq.contains("ump=1")
                        val activeVid = extractYouTubeVideoId(currentWebUrl)
                        if (isDirectGet && activeVid.isNotBlank()) {
                            val itag = request?.url?.getQueryParameter("itag")?.toIntOrNull() ?: 0
                            val isAv1 = itag in 394..402 || itag == 571 || itag in 694..702
                            val isMp4Video = !isAv1 &&
                                (lowerReq.contains("mime=video/mp4") || lowerReq.contains("mime=video%2fmp4"))
                            val isMp4Audio = lowerReq.contains("mime=audio/mp4") || lowerReq.contains("mime=audio%2fmp4")
                            if (isMp4Video || isMp4Audio) {
                                val cleaned = cleanYouTubePlaybackUrl(reqUrl)
                                if (lastSniffedYtVideoId != activeVid) {
                                    lastSniffedYtVideoId = activeVid
                                    lastSniffedYtVideoItag = 0
                                    lastSniffedYtVideoUrl = ""
                                    lastSniffedYtAudioUrl = ""
                                }
                                if (isMp4Video) {
                                    val isPreferredAvc = itag in listOf(18, 134, 133, 135, 136, 137)
                                    val curPreferred = lastSniffedYtVideoItag in listOf(18, 134, 133, 135, 136, 137)
                                    if (lastSniffedYtVideoUrl.isBlank() ||
                                        (itag == 18 && lastSniffedYtVideoItag != 18) ||
                                        (isPreferredAvc && !curPreferred)
                                    ) {
                                        lastSniffedYtVideoUrl = cleaned
                                        lastSniffedYtVideoItag = itag
                                    }
                                } else if (isMp4Audio && lastSniffedYtAudioUrl.isBlank()) {
                                    lastSniffedYtAudioUrl = cleaned
                                }
                            }
                        }
                    }
                    if (isSmartphoneDevice() && customBrowsingActive && isLikelyProgressiveMp4Url(reqUrl)) {
                        lastSniffedMp4Url = reqUrl
                        lastSniffedPageUrl = currentWebUrl
                        mainHandler.post {
                            if (!isFinishing && webView != null) {
                                handleExternalVideoCandidate(reqUrl, webView?.title.orEmpty(), currentWebUrl)
                            }
                        }
                    }
                }
                return null
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                currentWebUrl = url.orEmpty()
                updateTvAuthHelperVisibility(url)
                if (isYouTubeHost(url)) {
                    customBrowsingActive = false
                    injectYouTubeAdGuard()
                }
            }

            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                currentWebUrl = url.orEmpty()
                updateTvAuthHelperVisibility(url)
                if (isYouTubeHost(url)) {
                    customBrowsingActive = false
                    injectYouTubeAdGuard()
                    onYouTubeUrlVisited(url)
                } else if (isGoogleAuthUrl(url)) {
                    scheduleTvAuthStepRefresh(autoFocus = false)
                } else if (isSmartphoneDevice()) {
                    videoPromptRunnable?.let { mainHandler.removeCallbacks(it) }
                    videoPromptRunnable = null
                    mainHandler.postDelayed({ injectExternalVideoWatcher() }, 450L)
                }
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                currentWebUrl = url.orEmpty()
                flushWebCookies()
                updateTvAuthHelperVisibility(url)
                if (isYouTubeHost(url)) {
                    customBrowsingActive = false
                    injectYouTubeAdGuard()
                    onYouTubeUrlVisited(url)
                } else if (isGoogleAuthUrl(url)) {
                    scheduleTvAuthStepRefresh(autoFocus = true)
                } else if (isSmartphoneDevice()) {
                    injectExternalVideoWatcher()
                }
            }
        }
        currentWebUrl = initialUrl
        updateTvAuthHelperVisibility(initialUrl)
        if (isSmartphoneDevice()) {
            tvPlayerLoaded = true
            player.loadUrl(initialUrl)
        } else {
            tvPlayerLoaded = false
            tvStartWatchBtn?.requestFocus()
        }
    }

    private fun isSmartphoneDevice(): Boolean {
        if (packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)) return false
        val uiModeManager = getSystemService(Context.UI_MODE_SERVICE) as? UiModeManager
        if (uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION) return false
        return true
    }

    private fun extractYouTubeVideoId(rawUrl: String?): String {
        if (rawUrl.isNullOrBlank()) return ""
        val uri = try { Uri.parse(rawUrl) } catch (_: Exception) { return "" }
        val host = uri.host?.lowercase(Locale.ROOT).orEmpty()
        if (!host.contains("youtube.com") && host != "youtu.be") return ""
        val path = uri.path.orEmpty()
        if (path.startsWith("/watch")) {
            return uri.getQueryParameter("v")?.trim().orEmpty()
        }
        if (path.startsWith("/shorts/")) {
            return path.removePrefix("/shorts/").substringBefore('/').trim()
        }
        if (host == "youtu.be") {
            return path.trimStart('/').substringBefore('/').trim()
        }
        return ""
    }

    private fun onYouTubeUrlVisited(url: String?) {
        if (!isSmartphoneDevice()) return
        val videoId = extractYouTubeVideoId(url)
        if (videoId.isBlank()) {
            currentPromptedVideoId = ""
            videoPromptRunnable?.let { mainHandler.removeCallbacks(it) }
            videoPromptRunnable = null
            return
        }
        if (videoId == currentPromptedVideoId || promptedVideoIds.contains(videoId)) return
        currentPromptedVideoId = videoId
        videoPromptRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            if (isFinishing || offlineOverlay != null || currentPromptedVideoId != videoId) return@Runnable
            if (promptedVideoIds.contains(videoId)) return@Runnable
            promptedVideoIds.add(videoId)
            showSaveVideoPrompt(videoId)
        }
        videoPromptRunnable = runnable
        mainHandler.postDelayed(runnable, 1800L)
    }

    private fun pauseWebVideoPlayback() {
        webView?.evaluateJavascript(
            "(function(){document.querySelectorAll('video').forEach(function(v){if(!v.paused){v.dataset.tmWasPlaying='1';v.pause();}});})();",
            null
        )
    }

    private fun resumeWebVideoPlayback() {
        webView?.evaluateJavascript(
            "(function(){document.querySelectorAll('video').forEach(function(v){if(v.dataset.tmWasPlaying==='1'){v.dataset.tmWasPlaying='';var p=v.play();if(p&&p.catch)p.catch(function(){});}});})();",
            null
        )
    }

    private fun showSaveVideoPrompt(videoId: String) {
        pauseWebVideoPlayback()
        AlertDialog.Builder(this)
            .setTitle(R.string.save_video_title)
            .setMessage(R.string.save_video_message)
            .setCancelable(false)
            .setPositiveButton(R.string.btn_yes) { _, _ ->
                resumeWebVideoPlayback()
                startOfflineVideoDownload(videoId)
            }
            .setNegativeButton(R.string.btn_no) { _, _ ->
                resumeWebVideoPlayback()
            }
            .show()
    }

    private fun cleanYouTubePlaybackUrl(rawUrl: String): String {
        val qIdx = rawUrl.indexOf('?')
        if (qIdx < 0) return rawUrl
        val base = rawUrl.substring(0, qIdx)
        val query = rawUrl.substring(qIdx + 1)
        val dropKeys = setOf("range", "rn", "rbuf", "ump", "srfvp", "alr")
        val kept = query.split('&').filter { part ->
            if (part.isBlank()) {
                false
            } else {
                val eq = part.indexOf('=')
                val rawKey = if (eq >= 0) part.substring(0, eq) else part
                val key = try {
                    Uri.decode(rawKey).lowercase(Locale.ROOT)
                } catch (_: Exception) {
                    rawKey.lowercase(Locale.ROOT)
                }
                key !in dropKeys
            }
        }
        return if (kept.isEmpty()) base else "$base?${kept.joinToString("&")}"
    }

    private fun downloadStreamViaWebView(
        url: String,
        outFile: File,
        targetWebView: WebView? = webView,
        bridgeName: String = "TubeMuteBridge"
    ) {
        if (isFinishing || !OfflineVideoDownloader.isSafeExternalHttpsUrl(url)) {
            throw Exception("Invalid media URL")
        }
        val host = try {
            Uri.parse(url).host?.lowercase(Locale.ROOT).orEmpty()
        } catch (_: Exception) {
            ""
        }
        if (!host.endsWith("googlevideo.com")) {
            throw Exception("Unsupported media host")
        }
        val transferId = UUID.randomUUID().toString()
        val out = FileOutputStream(outFile)
        val transfer = FetchTransfer(out = out, latch = CountDownLatch(1))
        activeFetchTransfers[transferId] = transfer

        val quotedUrl = JSONObject.quote(url)
        val quotedId = JSONObject.quote(transferId)
        val js = """
            (async function(u, id) {
              var bridge = window['$bridgeName'];
              if (!bridge) return;
              function sendChunk(bytes) {
                return new Promise(function(resolve) {
                  var step = 65536;
                  var i = 0;
                  function next() {
                    if (i >= bytes.length) { resolve(); return; }
                    var slice = bytes.subarray(i, Math.min(i + step, bytes.length));
                    i += step;
                    var fr = new FileReader();
                    fr.onload = function() {
                      var res = fr.result || '';
                      var comma = res.indexOf(',');
                      if (comma !== -1) bridge.onMediaChunk(id, res.slice(comma + 1));
                      setTimeout(next, 2);
                    };
                    fr.onerror = function() { setTimeout(next, 2); };
                    fr.readAsDataURL(new Blob([slice]));
                  }
                  next();
                });
              }
              try {
                var res = await fetch(u, { credentials: 'omit' });
                if (res.status === 403) {
                  var chunk = 2 * 1024 * 1024;
                  var start = 0;
                  var total = -1;
                  while (total < 0 || start < total) {
                    var end = total > 0 ? Math.min(start + chunk - 1, total - 1) : (start + chunk - 1);
                    var sep = u.indexOf('?') >= 0 ? '&' : '?';
                    var r = await fetch(u + sep + 'range=' + start + '-' + end, { credentials: 'omit' });
                    if (!r.ok) {
                      bridge.onMediaEnd(id, false, 'HTTP ' + r.status);
                      return;
                    }
                    var buf = new Uint8Array(await r.arrayBuffer());
                    if (buf.length === 0) break;
                    await sendChunk(buf);
                    start += buf.length;
                    if (buf.length < chunk) break;
                  }
                  bridge.onMediaEnd(id, true, '');
                  return;
                }
                if (!res.ok) {
                  bridge.onMediaEnd(id, false, 'HTTP ' + res.status);
                  return;
                }
                var reader = res.body && res.body.getReader ? res.body.getReader() : null;
                if (!reader) {
                  var full = new Uint8Array(await res.arrayBuffer());
                  await sendChunk(full);
                  bridge.onMediaEnd(id, true, '');
                  return;
                }
                while (true) {
                  var part = await reader.read();
                  if (part.done) break;
                  if (part.value && part.value.length > 0) {
                    await sendChunk(part.value);
                  }
                }
                bridge.onMediaEnd(id, true, '');
              } catch (e) {
                try {
                  bridge.onMediaEnd(id, false, String(e && e.message ? e.message : e));
                } catch (_) {}
              }
            })($quotedUrl, $quotedId);
        """.trimIndent()

        try {
            runOnUiThread {
                val player = targetWebView
                if (isFinishing || player == null) {
                    synchronized(transfer) {
                        if (!transfer.closed) {
                            transfer.closed = true
                            try { transfer.out.close() } catch (_: Exception) {}
                        }
                    }
                    transfer.error = "WebView unavailable"
                    transfer.ok = false
                    transfer.latch.countDown()
                } else {
                    player.evaluateJavascript(js, null)
                }
            }
            val finished = transfer.latch.await(1800L, TimeUnit.SECONDS)
            if (!finished) {
                throw Exception("WebView fetch timeout")
            }
            if (!transfer.ok) {
                throw Exception(transfer.error.ifBlank { "WebView fetch failed" })
            }
            if (!outFile.exists() || outFile.length() < 10_000L) {
                throw Exception("Empty media stream")
            }
        } finally {
            activeFetchTransfers.remove(transferId)
            synchronized(transfer) {
                if (!transfer.closed) {
                    transfer.closed = true
                    try { transfer.out.flush() } catch (_: Exception) {}
                    try { transfer.out.close() } catch (_: Exception) {}
                }
            }
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun resolveAndDownloadViaNoMseWebView(videoId: String, outFile: File): Boolean {
        if (isFinishing) return false
        val resolveId = UUID.randomUUID().toString()
        val urlLatch = CountDownLatch(1)
        activeHiddenLatches[resolveId] = urlLatch
        val resolvedUrlRef = AtomicReference<String?>(null)
        val sniffedBackupRef = AtomicReference<String?>(null)
        val hiddenUaRef = AtomicReference<String>(currentWebUserAgent)
        val hiddenViewRef = AtomicReference<WebView?>(null)
        val switchedToWatch = java.util.concurrent.atomic.AtomicBoolean(false)

        val noMsePrefixJs = """
            try{Object.defineProperty(window,'MediaSource',{value:undefined,writable:false,configurable:false});}catch(e){}
            try{Object.defineProperty(window,'WebKitMediaSource',{value:undefined,writable:false,configurable:false});}catch(e){}
            try{Object.defineProperty(window,'ManagedMediaSource',{value:undefined,writable:false,configurable:false});}catch(e){}
        """.trimIndent().replace("\n", "")

        fun destroyHiddenResolverView() {
            activeHiddenLatches.remove(resolveId)
            val viewToDestroy = activeHiddenViews.remove(resolveId) ?: hiddenViewRef.getAndSet(null)
            if (viewToDestroy != null) {
                runOnUiThread {
                    try {
                        viewToDestroy.stopLoading()
                        rootContainer?.removeView(viewToDestroy)
                        viewToDestroy.removeAllViews()
                        viewToDestroy.destroy()
                    } catch (_: Exception) {
                    }
                }
            }
        }

        try {
            runOnUiThread {
                val container = rootContainer
                if (isFinishing || container == null) {
                    urlLatch.countDown()
                    return@runOnUiThread
                }
                val hidden = WebView(this).apply {
                    alpha = 0f
                    isFocusable = false
                    isFocusableInTouchMode = false
                    layoutParams = FrameLayout.LayoutParams(1, 1)
                }
                hiddenViewRef.set(hidden)
                activeHiddenViews[resolveId] = hidden
                container.addView(hidden)

                val cm = CookieManager.getInstance()
                cm.setAcceptCookie(true)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                    cm.setAcceptThirdPartyCookies(hidden, true)
                }
                val st = hidden.settings
                st.javaScriptEnabled = true
                st.domStorageEnabled = true
                st.databaseEnabled = true
                st.loadsImagesAutomatically = false
                st.mediaPlaybackRequiresUserGesture = false
                st.cacheMode = WebSettings.LOAD_NO_CACHE
                val ua = st.userAgentString.orEmpty()
                    .replace(Regex(";\\s*wv(?=\\s*[;)])"), "")
                    .replace("Version/4.0 ", "")
                if (ua.isNotBlank()) {
                    st.userAgentString = ua
                    hiddenUaRef.set(ua)
                }

                val bridge = object {
                    @JavascriptInterface
                    fun onProgressiveUrl(rawUrl: String?) {
                        val candidate = rawUrl?.trim().orEmpty()
                        if (!OfflineVideoDownloader.isSafeExternalHttpsUrl(candidate)) return
                        val lower = candidate.lowercase(Locale.ROOT)
                        if (!lower.contains("googlevideo.com/videoplayback")) return
                        if (lower.contains("sabr=1") || lower.contains("ump=1")) return
                        val cleaned = cleanYouTubePlaybackUrl(candidate)
                        if (resolvedUrlRef.compareAndSet(null, cleaned)) {
                            urlLatch.countDown()
                        }
                    }

                    @JavascriptInterface
                    fun onEmbedUnavailable() {
                        if (switchedToWatch.compareAndSet(false, true)) {
                            runOnUiThread {
                                val hv = hiddenViewRef.get()
                                if (hv != null && !isFinishing) {
                                    hv.loadUrl("https://m.youtube.com/watch?v=${Uri.encode(videoId)}")
                                }
                            }
                        }
                    }
                }
                hidden.addJavascriptInterface(bridge, "TubeMuteHiddenBridge")

                hidden.webViewClient = object : WebViewClient() {
                    override fun shouldInterceptRequest(
                        view: WebView?,
                        request: WebResourceRequest?
                    ): WebResourceResponse? {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
                            val reqUrl = request?.url?.toString().orEmpty()
                            val reqHost = request?.url?.host?.lowercase(Locale.ROOT).orEmpty()
                            val lowerReq = reqUrl.lowercase(Locale.ROOT)
                            if (isBlockedAdOrCasinoHost(reqHost) || isBlockedAdUrl(reqUrl)) {
                                val isJson = lowerReq.contains("/youtubei/") ||
                                    lowerReq.contains("/get_midroll_info") ||
                                    lowerReq.contains("alt=json")
                                return WebResourceResponse(
                                    if (isJson) "application/json" else "text/plain",
                                    "utf-8",
                                    200,
                                    "OK",
                                    mapOf("Access-Control-Allow-Origin" to "*"),
                                    ByteArrayInputStream((if (isJson) "{}" else "").toByteArray(Charsets.UTF_8))
                                )
                            }
                            val pathNoQuery = lowerReq.substringBefore('?')
                            if (reqHost.endsWith("ggpht.com") ||
                                reqHost.endsWith("googleusercontent.com") ||
                                (reqHost.endsWith("ytimg.com") && !lowerReq.contains("/base.js")) ||
                                pathNoQuery.endsWith(".css") ||
                                pathNoQuery.endsWith(".woff") ||
                                pathNoQuery.endsWith(".woff2") ||
                                pathNoQuery.endsWith(".png") ||
                                pathNoQuery.endsWith(".jpg") ||
                                pathNoQuery.endsWith(".webp") ||
                                lowerReq.contains("/youtubei/v1/next") ||
                                lowerReq.contains("/youtubei/v1/browse") ||
                                lowerReq.contains("/youtubei/v1/guide") ||
                                lowerReq.contains("/youtubei/v1/log_event")
                            ) {
                                return WebResourceResponse(
                                    "text/plain",
                                    "utf-8",
                                    200,
                                    "OK",
                                    mapOf("Access-Control-Allow-Origin" to "*"),
                                    ByteArrayInputStream(ByteArray(0))
                                )
                            }
                            if ((reqHost.endsWith("youtube.com") || reqHost.endsWith("ytimg.com")) &&
                                reqUrl.contains("/base.js") &&
                                OfflineVideoDownloader.isSafeExternalHttpsUrl(reqUrl)
                            ) {
                                try {
                                    val conn = (URL(reqUrl).openConnection() as HttpURLConnection).apply {
                                        connectTimeout = 8000
                                        readTimeout = 15000
                                        setRequestProperty("User-Agent", hiddenUaRef.get())
                                    }
                                    try {
                                        if (conn.responseCode in 200..299) {
                                            val bodyBytes = conn.inputStream.use { inp ->
                                                val bos = ByteArrayOutputStream()
                                                val buf = ByteArray(16384)
                                                while (true) {
                                                    val r = inp.read(buf)
                                                    if (r <= 0) break
                                                    bos.write(buf, 0, r)
                                                }
                                                bos.toByteArray()
                                            }
                                            val prefixBytes = (noMsePrefixJs + "\n").toByteArray(Charsets.UTF_8)
                                            val combined = ByteArray(prefixBytes.size + bodyBytes.size)
                                            System.arraycopy(prefixBytes, 0, combined, 0, prefixBytes.size)
                                            System.arraycopy(bodyBytes, 0, combined, prefixBytes.size, bodyBytes.size)
                                            return WebResourceResponse(
                                                "application/javascript",
                                                "utf-8",
                                                200,
                                                "OK",
                                                mapOf("Access-Control-Allow-Origin" to "*"),
                                                ByteArrayInputStream(combined)
                                            )
                                        }
                                    } finally {
                                        conn.disconnect()
                                    }
                                } catch (_: Exception) {
                                }
                            }
                            if (reqHost.endsWith("googlevideo.com") && reqUrl.contains("/videoplayback") &&
                                !reqUrl.contains("source=yt_live_broadcast") && !reqUrl.contains("&live=1")
                            ) {
                                val method = request?.method ?: "GET"
                                if (method.equals("GET", ignoreCase = true) &&
                                    !lowerReq.contains("sabr=1") && !lowerReq.contains("ump=1") &&
                                    (lowerReq.contains("mime=video/mp4") || lowerReq.contains("mime=video%2fmp4"))
                                ) {
                                    val itag = request?.url?.getQueryParameter("itag")?.toIntOrNull() ?: 0
                                    val isAv1 = itag in 394..402 || itag == 571 || itag in 694..702
                                    if (!isAv1) {
                                        val cleaned = cleanYouTubePlaybackUrl(reqUrl)
                                        if (itag == 18 || sniffedBackupRef.get() == null) {
                                            sniffedBackupRef.set(cleaned)
                                        }
                                    }
                                }
                            }
                        }
                        return null
                    }

                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        super.onPageStarted(view, url, favicon)
                        view?.evaluateJavascript(noMsePrefixJs, null)
                        injectYouTubeAdGuard(view)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        super.onPageFinished(view, url)
                        view?.evaluateJavascript(noMsePrefixJs, null)
                        injectYouTubeAdGuard(view)
                        val pollJs = """
                            (function() {
                              if (window.__tmHiddenPoll) return;
                              window.__tmHiddenPoll = true;
                              var ticks = 0;
                              var timer = setInterval(function() {
                                ticks++;
                                if (ticks > 55) { clearInterval(timer); return; }
                                if (location.pathname.indexOf('/embed/') === 0 && document.querySelector('.ytp-error')) {
                                  clearInterval(timer);
                                  if (window.TubeMuteHiddenBridge) window.TubeMuteHiddenBridge.onEmbedUnavailable();
                                  return;
                                }
                                var ad = document.querySelector('.ad-showing');
                                var vids = document.querySelectorAll('video');
                                for (var i = 0; i < vids.length; i++) {
                                  var v = vids[i];
                                  try { v.muted = true; } catch (e) {}
                                  if (ad) {
                                    try { if (isFinite(v.duration) && v.duration > 1 && v.currentTime < v.duration - 0.3) v.currentTime = v.duration - 0.1; } catch (e) {}
                                    continue;
                                  }
                                  var s = v.currentSrc || v.src || '';
                                  if (s.indexOf('https://') === 0 && s.indexOf('googlevideo.com/videoplayback') !== -1 &&
                                      s.indexOf('sabr=1') === -1 && s.indexOf('ump=1') === -1) {
                                    try { v.pause(); v.removeAttribute('src'); v.load(); } catch (e) {}
                                    clearInterval(timer);
                                    if (window.TubeMuteHiddenBridge) window.TubeMuteHiddenBridge.onProgressiveUrl(s);
                                    return;
                                  }
                                  if (v.paused) {
                                    try { var p = v.play(); if (p && p.catch) p.catch(function(){}); } catch (e) {}
                                  }
                                }
                                var playBtn = document.querySelector('button.ytp-large-play-button, .ytm-autonav-play-button, button[aria-label*="Play"]');
                                if (playBtn) { try { playBtn.click(); } catch (e) {} }
                              }, 300);
                            })();
                        """.trimIndent()
                        view?.evaluateJavascript(pollJs, null)
                    }
                }
                hidden.loadUrl("https://www.youtube.com/embed/${Uri.encode(videoId)}?autoplay=1&mute=1&playsinline=1")
            }

            urlLatch.await(16L, TimeUnit.SECONDS)
            val resolvedUrl = resolvedUrlRef.get() ?: sniffedBackupRef.get()
            destroyHiddenResolverView()
            if (resolvedUrl.isNullOrBlank() || isFinishing) return false

            try {
                OfflineVideoDownloader.downloadStreamWithRangeFallback(
                    url = resolvedUrl,
                    userAgent = hiddenUaRef.get(),
                    referer = "https://m.youtube.com/",
                    origin = "https://m.youtube.com",
                    attachCookies = true,
                    outFile = outFile
                )
                if (outFile.exists() && outFile.length() >= 30_000L) {
                    return true
                }
            } catch (_: Exception) {
            }

            downloadStreamViaWebView(
                url = resolvedUrl,
                outFile = outFile,
                targetWebView = webView,
                bridgeName = "TubeMuteBridge"
            )
            return outFile.exists() && outFile.length() >= 30_000L
        } finally {
            destroyHiddenResolverView()
        }
    }

    private fun startOfflineVideoDownload(videoId: String) {
        if (downloadingVideoIds.contains(videoId)) return
        downloadingVideoIds.add(videoId)
        Toast.makeText(this, R.string.video_download_started, Toast.LENGTH_SHORT).show()
        val fallbackTitle = webView?.title.orEmpty()
        val fallbackVideoUrl = if (lastSniffedYtVideoId == videoId) lastSniffedYtVideoUrl else ""
        val fallbackAudioUrl = if (lastSniffedYtVideoId == videoId && lastSniffedYtVideoItag != 18) {
            lastSniffedYtAudioUrl
        } else {
            ""
        }
        val fallbackUa = currentWebUserAgent
        thread {
            try {
                val savedUri = OfflineVideoDownloader.download360p(
                    context = applicationContext,
                    videoId = videoId,
                    fallbackTitle = fallbackTitle,
                    fallbackVideoUrl = fallbackVideoUrl,
                    fallbackAudioUrl = fallbackAudioUrl,
                    fallbackUserAgent = fallbackUa,
                    webFetchFallback = { url, outFile -> downloadStreamViaWebView(url, outFile) },
                    webProgressiveFallback = { vid, _, outFile -> resolveAndDownloadViaNoMseWebView(vid, outFile) }
                )
                runOnUiThread {
                    downloadingVideoIds.remove(videoId)
                    if (!isFinishing) {
                        showVideoDownloadedDialog(savedUri)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    downloadingVideoIds.remove(videoId)
                    if (!isFinishing) {
                        Toast.makeText(
                            this,
                            getString(R.string.video_download_failed, e.message ?: ""),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }

    private fun updatePromoBannerUi() {
        val isPhone = isSmartphoneDevice()
        promoBannerView?.let { existing ->
            (existing.parent as? FrameLayout)?.removeView(existing)
        }
        promoBannerView = null
        refreshTvStartScreenInfo()
        if (!currentPromoActive || currentPromoText.isBlank() || promoDismissedThisSession) {
            return
        }
        val targetParent: FrameLayout? = if (isPhone) {
            rootContainer
        } else {
            // On TV, keep playback completely free of overlays: only show promo on Start Screen.
            if (tvStartScreen?.visibility == View.VISIBLE) tvStartPromoContainer else null
        }
        val container = targetParent ?: return
        val density = resources.displayMetrics.density
        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 14f * density
            setColor(Color.argb(215, 15, 23, 42))
            setStroke((1 * density).toInt(), Color.argb(120, 56, 189, 248))
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = bg
            setPadding((12 * density).toInt(), (8 * density).toInt(), (8 * density).toInt(), (8 * density).toInt())
            isFocusable = false
            isFocusableInTouchMode = false
            layoutParams = if (isPhone) {
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                ).apply {
                    leftMargin = (14 * density).toInt()
                    rightMargin = (14 * density).toInt()
                    bottomMargin = (14 * density).toInt()
                }
            } else {
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                    Gravity.CENTER
                )
            }
        }
        val textView = TextView(this).apply {
            text = currentPromoText
            setTextColor(Color.WHITE)
            textSize = if (isPhone) 12f else 12f
            maxLines = 2
            ellipsize = TextUtils.TruncateAt.END
            isFocusable = false
            isFocusableInTouchMode = false
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = (8 * density).toInt()
            }
        }
        bar.addView(textView)

        if (currentPromoUrl.isNotBlank()) {
            val ctaBg = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 10f * density
                setColor(Color.rgb(225, 29, 72))
            }
            val ctaView = TextView(this).apply {
                text = currentPromoCta.ifBlank { getString(R.string.promo_default_cta) }
                setTextColor(Color.WHITE)
                textSize = 11f
                setTypeface(null, Typeface.BOLD)
                background = ctaBg
                setPadding((10 * density).toInt(), (5 * density).toInt(), (10 * density).toInt(), (5 * density).toInt())
                isFocusable = !isPhone
                isFocusableInTouchMode = false
                setOnClickListener { openUrlInBrowser(currentPromoUrl) }
            }
            bar.addView(ctaView)
            bar.setOnClickListener { openUrlInBrowser(currentPromoUrl) }
        }

        val closeView = TextView(this).apply {
            text = "\u2715"
            setTextColor(Color.argb(200, 226, 232, 240))
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding((10 * density).toInt(), (4 * density).toInt(), (8 * density).toInt(), (4 * density).toInt())
            isFocusable = false
            isFocusableInTouchMode = false
            setOnClickListener {
                promoDismissedThisSession = true
                updatePromoBannerUi()
            }
        }
        bar.addView(closeView)
        container.addView(bar)
        promoBannerView = bar
    }

    private fun injectYouTubeAdGuard(targetWebView: WebView? = webView) {
        val player = targetWebView ?: return
        val isTv = !isSmartphoneDevice()
        val js = """
            (function() {
              var FEED_AD_KEYS = {
                adSlotRenderer: 1,
                displayAdRenderer: 1,
                promotedSparklesWebRenderer: 1,
                promotedSparklesTextSearchRenderer: 1,
                promotedVideoRenderer: 1,
                tvPromotedVideoRenderer: 1,
                inFeedAdLayoutRenderer: 1,
                statementBannerRenderer: 1,
                compactPromotedItemRenderer: 1,
                adPlacementRenderer: 1,
                searchPyvRenderer: 1,
                bannerPromoRenderer: 1,
                brandVideoShelfRenderer: 1
              };
              function isAdItem(item) {
                if (!item || typeof item !== 'object') return false;
                for (var k in FEED_AD_KEYS) {
                  if (k in item) return true;
                }
                if (item.richItemRenderer && item.richItemRenderer.content && typeof item.richItemRenderer.content === 'object') {
                  var rc = item.richItemRenderer.content;
                  for (var k2 in FEED_AD_KEYS) {
                    if (k2 in rc) return true;
                  }
                }
                if (item.tileRenderer && (item.tileRenderer.contentType === 'TILE_CONTENT_TYPE_AD' || item.tileRenderer.adInfo)) {
                  return true;
                }
                return false;
              }
              function stripAdKeys(obj, depth) {
                if (!obj || typeof obj !== 'object') return;
                var d = depth || 0;
                if (d > 8) return;
                if (Array.isArray(obj)) {
                  if (obj.length > 0 && obj.length <= 200) {
                    for (var idx = obj.length - 1; idx >= 0; idx--) {
                      var el = obj[idx];
                      if (isAdItem(el)) {
                        try { obj.splice(idx, 1); } catch (e) {}
                      } else if (el && typeof el === 'object') {
                        stripAdKeys(el, d + 1);
                      }
                    }
                  }
                  return;
                }
                try {
                  delete obj.adPlacements;
                  delete obj.playerAds;
                  delete obj.adSlots;
                  delete obj.adBreakHeartbeatParams;
                  delete obj.adBreakParams;
                  delete obj.playerAdParams;
                  delete obj.mastheadAd;
                  var recurseKeys = [
                    'playerResponse', 'watchNextResponse', 'response', 'data',
                    'contents', 'items', 'onResponseReceivedActions',
                    'sectionListRenderer', 'shelfRenderer', 'horizontalListRenderer',
                    'tvBrowseRenderer', 'tvSurfaceContentRenderer', 'tvSecondaryNavRenderer',
                    'gridRenderer', 'richGridRenderer', 'tabRenderer', 'twoColumnBrowseResultsRenderer',
                    'singleColumnBrowseResultsRenderer', 'content', 'primaryContents', 'secondaryContents',
                    'appendContinuationItemsAction', 'continuationItems', 'shelf', 'header'
                  ];
                  for (var rk = 0; rk < recurseKeys.length; rk++) {
                    var key = recurseKeys[rk];
                    if (obj[key] && typeof obj[key] === 'object') {
                      stripAdKeys(obj[key], d + 1);
                    }
                  }
                } catch (e) {}
              }
              function isYtAdApiUrl(u) {
                if (!u) return false;
                return u.indexOf('/youtubei/v1/player') !== -1 ||
                       u.indexOf('/youtubei/v1/next') !== -1 ||
                       u.indexOf('/youtubei/v1/browse') !== -1 ||
                       u.indexOf('/youtubei/v1/search') !== -1;
              }
              if (!window.__tmInitPropBound) {
                window.__tmInitPropBound = true;
                try {
                  var cachedInitPr = window.ytInitialPlayerResponse;
                  stripAdKeys(cachedInitPr, 0);
                  Object.defineProperty(window, 'ytInitialPlayerResponse', {
                    configurable: true,
                    enumerable: true,
                    get: function() { return cachedInitPr; },
                    set: function(val) {
                      stripAdKeys(val, 0);
                      cachedInitPr = val;
                    }
                  });
                } catch (e) {}
                try {
                  var cachedInitData = window.ytInitialData;
                  stripAdKeys(cachedInitData, 0);
                  Object.defineProperty(window, 'ytInitialData', {
                    configurable: true,
                    enumerable: true,
                    get: function() { return cachedInitData; },
                    set: function(val) {
                      stripAdKeys(val, 0);
                      cachedInitData = val;
                    }
                  });
                } catch (e) {}
              }
              stripAdKeys(window.ytInitialPlayerResponse, 0);
              stripAdKeys(window.ytInitialData, 0);
              if (!window.__tmYtNetHook) {
                window.__tmYtNetHook = true;
                if (typeof JSON !== 'undefined' && typeof JSON.parse === 'function') {
                  var origJsonParse = JSON.parse;
                  JSON.parse = function(text, reviver) {
                    var res = origJsonParse.call(this, text, reviver);
                    if (res && typeof res === 'object') {
                      if (!Array.isArray(res) &&
                          ('adPlacements' in res || 'playerAds' in res || 'adSlots' in res ||
                           'adBreakHeartbeatParams' in res || 'adBreakParams' in res ||
                           'playerAdParams' in res || 'playerResponse' in res ||
                           'watchNextResponse' in res || 'streamingData' in res ||
                           'contents' in res && ('responseContext' in res))) {
                        stripAdKeys(res, 0);
                      } else if (Array.isArray(res) && res.length <= 16) {
                        for (var i = 0; i < res.length; i++) {
                          if (res[i] && typeof res[i] === 'object' &&
                              ('adPlacements' in res[i] || 'playerAds' in res[i] || 'adSlots' in res[i] ||
                               'playerResponse' in res[i] || 'watchNextResponse' in res[i] || 'response' in res[i])) {
                            stripAdKeys(res[i], 0);
                          }
                        }
                      }
                    }
                    return res;
                  };
                }
                if (typeof Response !== 'undefined' && Response.prototype) {
                  var origRespJson = Response.prototype.json;
                  var origRespText = Response.prototype.text;
                  if (typeof origRespJson === 'function') {
                    Response.prototype.json = function() {
                      var u = (this && this.url) ? String(this.url) : '';
                      return origRespJson.apply(this, arguments).then(function(data) {
                        if (isYtAdApiUrl(u)) {
                          stripAdKeys(data, 0);
                        }
                        return data;
                      });
                    };
                  }
                  if (typeof origRespText === 'function') {
                    Response.prototype.text = function() {
                      var u = (this && this.url) ? String(this.url) : '';
                      return origRespText.apply(this, arguments).then(function(txt) {
                        if (isYtAdApiUrl(u) &&
                            txt && (txt.indexOf('adPlacements') !== -1 || txt.indexOf('playerAds') !== -1 ||
                                    txt.indexOf('adSlots') !== -1 || txt.indexOf('playerAdParams') !== -1 ||
                                    txt.indexOf('adSlotRenderer') !== -1 || txt.indexOf('promotedVideoRenderer') !== -1 ||
                                    txt.indexOf('tvPromotedVideoRenderer') !== -1 || txt.indexOf('displayAdRenderer') !== -1)) {
                          try {
                            var data = JSON.parse(txt);
                            stripAdKeys(data, 0);
                            return JSON.stringify(data);
                          } catch (e) {}
                        }
                        return txt;
                      });
                    };
                  }
                }
                if (typeof window.fetch === 'function') {
                  var origFetch = window.fetch.bind(window);
                  window.fetch = function(input, init) {
                    var reqUrl = (typeof input === 'string') ? input : (input && input.url ? input.url : '');
                    if (reqUrl.indexOf('/youtubei/v1/player/ad_break') !== -1 ||
                        reqUrl.indexOf('/get_midroll_info') !== -1 ||
                        reqUrl.indexOf('/pagead/') !== -1) {
                      return Promise.resolve(new Response('{}', {
                        status: 200,
                        headers: { 'Content-Type': 'application/json' }
                      }));
                    }
                    return origFetch(input, init);
                  };
                }
                if (typeof XMLHttpRequest !== 'undefined' && XMLHttpRequest.prototype) {
                  var origOpen = XMLHttpRequest.prototype.open;
                  XMLHttpRequest.prototype.open = function(method, url) {
                    var xhr = this;
                    xhr.__tmUrl = typeof url === 'string' ? url : String(url || '');
                    if (!xhr.__tmBound) {
                      xhr.__tmBound = true;
                      xhr.addEventListener('readystatechange', function() {
                        var u = xhr.__tmUrl || '';
                        if (xhr.readyState === 4 && xhr.status >= 200 && xhr.status < 300 && isYtAdApiUrl(u)) {
                          try {
                            if (xhr.responseType === '' || xhr.responseType === 'text') {
                              var txt = xhr.responseText;
                              if (txt && (txt.indexOf('adPlacements') !== -1 || txt.indexOf('playerAds') !== -1 ||
                                          txt.indexOf('adSlots') !== -1 || txt.indexOf('playerAdParams') !== -1 ||
                                          txt.indexOf('adSlotRenderer') !== -1 || txt.indexOf('promotedVideoRenderer') !== -1 ||
                                          txt.indexOf('tvPromotedVideoRenderer') !== -1 || txt.indexOf('displayAdRenderer') !== -1)) {
                                var parsed = JSON.parse(txt);
                                stripAdKeys(parsed, 0);
                                var cleaned = JSON.stringify(parsed);
                                Object.defineProperty(xhr, 'responseText', { configurable: true, get: function() { return cleaned; } });
                                Object.defineProperty(xhr, 'response', { configurable: true, get: function() { return cleaned; } });
                              }
                            } else if (xhr.responseType === 'json' && xhr.response && typeof xhr.response === 'object') {
                              var jsonObj = xhr.response;
                              stripAdKeys(jsonObj, 0);
                              Object.defineProperty(xhr, 'response', { configurable: true, get: function() { return jsonObj; } });
                            }
                          } catch (e) {}
                        }
                      });
                    }
                    return origOpen.apply(this, arguments);
                  };
                }
              }
              var isTv = ${if (isTv) "true" else "false"};
              if (!document.getElementById('tm-yt-ad-css')) {
                var st = document.createElement('style');
                st.id = 'tm-yt-ad-css';
                if (isTv) {
                  // On YouTube TV, avoid collapsing ytlr-ad-slot-renderer with display:none because
                  // that traps spatial D-Pad focus on a zero-size element in row 1.
                  st.textContent = [
                    'ytlr-ad-overlay-renderer',
                    'ytlr-ad-info-renderer',
                    'ytlr-ad-badge-renderer',
                    '.ytp-ad-overlay-container',
                    '.ytp-ad-player-overlay',
                    '.ytp-ad-text-overlay',
                    '.ytp-ad-banner-host',
                    '.ytp-ad-preview-container',
                    '.ytp-ad-message-container'
                  ].join(',') + '{visibility:hidden!important;opacity:0!important;pointer-events:none!important;}' +
                  '.html5-video-player.ad-showing video,.html5-video-player.ad-interrupting video,video.tm-ad-hiding{opacity:0!important;}';
                } else {
                  st.textContent = [
                    'ytd-ad-slot-renderer',
                    'ytd-display-ad-renderer',
                    'ytd-promoted-sparkles-web-renderer',
                    'ytd-promoted-video-renderer',
                    'ytd-companion-slot-renderer',
                    'ytm-promoted-sparkles-web-renderer',
                    'ytm-companion-ad-renderer',
                    'ytm-ad-slot-renderer',
                    'ytm-statement-banner-renderer',
                    '#player-ads',
                    '.ytp-ad-overlay-container',
                    '.ytp-ad-player-overlay',
                    '.ytp-ad-text-overlay',
                    '.ytp-ad-banner-host',
                    '.ytp-ad-preview-container',
                    '.ytp-ad-message-container'
                  ].join(',') + '{display:none!important;height:0!important;opacity:0!important;pointer-events:none!important;}' +
                  '.html5-video-player.ad-showing video,.html5-video-player.ad-interrupting video,video.tm-ad-hiding{opacity:0!important;}';
                }
                (document.head || document.documentElement).appendChild(st);
              }
              var unhideTimer = null;
              var lastTvSkipMs = 0;
              function evictTvAdFocus() {
                if (!isTv) return;
                var adSlots = document.querySelectorAll('ytlr-ad-slot-renderer, [class*="ad-slot"]');
                for (var i = 0; i < adSlots.length; i++) {
                  var slot = adSlots[i];
                  try {
                    slot.setAttribute('aria-hidden', 'true');
                    slot.setAttribute('tabindex', '-1');
                    slot.style.opacity = '0.25';
                  } catch (e) {}
                }
                var active = document.activeElement;
                if (active && active.closest && (active.closest('ytlr-ad-slot-renderer') || active.closest('ytlr-ad-overlay-renderer') || active.closest('ytlr-ad-info-renderer'))) {
                  var now = Date.now();
                  if (now - lastTvSkipMs > 280) {
                    lastTvSkipMs = now;
                    try {
                      var tiles = document.querySelectorAll('ytlr-tile-renderer, ytlr-video-card-renderer');
                      for (var t = 0; t < tiles.length; t++) {
                        var tile = tiles[t];
                        if (!tile.closest('ytlr-ad-slot-renderer')) {
                          var r = tile.getBoundingClientRect();
                          if (r.width > 40 && r.height > 40 && r.top >= 0) {
                            tile.focus();
                            break;
                          }
                        }
                      }
                    } catch (e) {}
                    try {
                      active.dispatchEvent(new KeyboardEvent('keydown', { key: 'ArrowRight', code: 'ArrowRight', keyCode: 39, which: 39, bubbles: true }));
                    } catch (e) {}
                  }
                }
              }
              function clickSkipButtons() {
                var skipBtns = document.querySelectorAll('.ytp-skip-ad-button,.ytp-ad-skip-button,.ytp-ad-skip-button-modern,.ytp-ad-survey-answer-button,button[class*="skip-ad"],ytlr-skip-button-renderer button,ytlr-skip-button-renderer');
                for (var i = 0; i < skipBtns.length; i++) {
                  try { skipBtns[i].click(); } catch (e) {}
                }
              }
              function runAdGuardTick() {
                stripAdKeys(window.ytInitialPlayerResponse, 0);
                if (isTv) { evictTvAdFocus(); }
                var adShowing = document.getElementsByClassName('ad-showing');
                var adInterrupt = document.getElementsByClassName('ad-interrupting');
                var hasAd = (adShowing.length > 0 || adInterrupt.length > 0);
                var v = document.querySelector('video');
                if (hasAd) {
                  clickSkipButtons();
                }
                if (hasAd && v) {
                  if (unhideTimer) { clearTimeout(unhideTimer); unhideTimer = null; }
                  if (v.dataset.tmAdActive !== '1') {
                    v.dataset.tmAdActive = '1';
                    v.dataset.tmOrigMuted = v.muted ? '1' : '0';
                    v.dataset.tmOrigRate = String(v.playbackRate || 1);
                  }
                  v.classList.add('tm-ad-hiding');
                  v.muted = true;
                  if (v.readyState >= 1 && v.duration && isFinite(v.duration) && v.duration > 0.35 && v.duration < 1800) {
                    var target = v.duration - 0.02;
                    if (target > v.currentTime + 0.12) {
                      try { v.currentTime = target; } catch (e) {}
                    }
                  }
                  if (!isTv) {
                    try { v.playbackRate = 4; } catch (e) {}
                  } else {
                    try { v.playbackRate = 1; } catch (e) {}
                  }
                } else if (v && v.dataset.tmAdActive === '1') {
                  v.dataset.tmAdActive = '';
                  v.muted = (v.dataset.tmOrigMuted === '1');
                  var origRate = parseFloat(v.dataset.tmOrigRate || '1');
                  try { v.playbackRate = (isFinite(origRate) && origRate > 0) ? origRate : 1; } catch (e) {}
                  if (unhideTimer) clearTimeout(unhideTimer);
                  unhideTimer = setTimeout(function() {
                    unhideTimer = null;
                    var stillAd = document.getElementsByClassName('ad-showing').length > 0 ||
                                  document.getElementsByClassName('ad-interrupting').length > 0;
                    if (!stillAd && v) { v.classList.remove('tm-ad-hiding'); }
                  }, 140);
                }
              }
              if (!window.__tmAdEvtBound) {
                window.__tmAdEvtBound = true;
                document.addEventListener('durationchange', runAdGuardTick, true);
                document.addEventListener('loadedmetadata', runAdGuardTick, true);
              }
              if (!window.__tmYtAdGuard) {
                window.__tmYtAdGuard = true;
                setInterval(runAdGuardTick, 180);
              }
              runAdGuardTick();
            })();
        """.trimIndent()
        player.evaluateJavascript(js, null)
    }

    private fun isLikelyProgressiveMp4Url(url: String): Boolean {
        if (!url.startsWith("https://", ignoreCase = true)) return false
        val lower = url.lowercase(Locale.ROOT)
        if (lower.contains("youtube.com") || lower.contains("youtu.be") ||
            lower.contains("googlevideo.com") || isBlockedAdUrl(lower)
        ) {
            return false
        }
        if (lower.contains(".m3u8") || lower.contains(".mpd") || lower.contains(".m4a") ||
            lower.contains("bytestart=") || lower.contains("byteend=") ||
            lower.contains("range=") || lower.contains("dash_") ||
            lower.contains("mime=audio") || lower.contains("mime_type=audio")
        ) {
            return false
        }
        val pathOnly = lower.substringBefore('?')
        return pathOnly.endsWith(".mp4") ||
            lower.contains("mime=video/mp4") ||
            lower.contains("mime=video%2fmp4") ||
            lower.contains("mime_type=video_mp4")
    }

    private fun injectExternalVideoWatcher() {
        val player = webView ?: return
        if (isYouTubeHost(currentWebUrl) || isGoogleAuthUrl(currentWebUrl)) return
        val js = """
            (function() {
              if (location.hostname.indexOf('youtube.') !== -1 || location.hostname === 'youtu.be') return;
              try { window.open = function() { return null; }; } catch (e) {}
              function cleanAds() {
                var sels = ['ins.adsbygoogle','[id*="adfox"]','[id*="mgid"]','[class*="teaser"]','a[href*="777"]','a[href*="casino"]','a[href*="1xbet"]','a[href*="vulkan"]'];
                for (var i = 0; i < sels.length; i++) {
                  var list = document.querySelectorAll(sels[i]);
                  for (var j = 0; j < list.length; j++) { list[j].style.setProperty('display', 'none', 'important'); }
                }
                var all = document.querySelectorAll('div,a');
                var w = window.innerWidth || 360, h = window.innerHeight || 640;
                for (var k = 0; k < all.length; k++) {
                  var el = all[k];
                  if (el.querySelector('video,iframe')) continue;
                  var cs = window.getComputedStyle(el);
                  if (cs.position === 'fixed' && parseInt(cs.zIndex || '0', 10) >= 500) {
                    var r = el.getBoundingClientRect();
                    if (r.width >= w * 0.65 && r.height >= h * 0.65) {
                      el.style.setProperty('display', 'none', 'important');
                    }
                  }
                }
              }
              cleanAds();
              setTimeout(cleanAds, 1200);
              function findMetaOrFbMp4() {
                var metas = ['meta[property="og:video:secure_url"]','meta[property="og:video:url"]','meta[property="og:video"]'];
                for (var i = 0; i < metas.length; i++) {
                  var m = document.querySelector(metas[i]);
                  if (m && m.content && m.content.indexOf('https://') === 0 && m.content.indexOf('.m3u8') === -1) {
                    return m.content;
                  }
                }
                var scripts = document.scripts;
                var keys = ['"browser_native_sd_url":"', '"playable_url":"', '"sd_src_no_ratelimit":"', '"sd_src":"'];
                for (var k = 0; k < keys.length; k++) {
                  var key = keys[k];
                  for (var s = scripts.length - 1; s >= 0; s--) {
                    var txt = scripts[s].textContent || '';
                    var idx = txt.lastIndexOf(key);
                    if (idx !== -1) {
                      var start = idx + key.length;
                      var end = txt.indexOf('"', start);
                      if (end > start && end - start < 2000) {
                        try {
                          var decoded = JSON.parse('"' + txt.slice(start, end) + '"');
                          if (decoded && decoded.indexOf('https://') === 0) return decoded;
                        } catch (e) {}
                      }
                    }
                  }
                }
                return '';
              }
              function inspectVideo(v) {
                if (!v || (v.duration && v.duration < 3)) return;
                var src = v.currentSrc || v.src || '';
                if (!src) {
                  var s = v.querySelector('source');
                  if (s && s.src) src = s.src;
                }
                if (src && src.indexOf('https://') === 0 && src.indexOf('.m3u8') === -1 && src.indexOf('.mpd') === -1) {
                  window.TubeMuteBridge && window.TubeMuteBridge.onVideoCandidate(src, document.title || '', location.href);
                  return;
                }
                var alt = findMetaOrFbMp4();
                if (alt) {
                  window.TubeMuteBridge && window.TubeMuteBridge.onVideoCandidate(alt, document.title || '', location.href);
                } else if (src && src.indexOf('blob:') === 0) {
                  window.TubeMuteBridge && window.TubeMuteBridge.onBlobVideoPlaying(document.title || '', location.href);
                }
              }
              window.__tmScanExternalVideos = function() {
                var vids = document.querySelectorAll('video');
                for (var i = 0; i < vids.length; i++) {
                  if (!vids[i].paused && !vids[i].ended && vids[i].readyState >= 2) {
                    inspectVideo(vids[i]);
                    break;
                  }
                }
              };
              if (!window.__tmExtBound) {
                window.__tmExtBound = true;
                document.addEventListener('play', function(e) {
                  if (e && e.target && e.target.tagName === 'VIDEO') {
                    setTimeout(function() { inspectVideo(e.target); }, 600);
                  }
                }, true);
              }
              window.__tmScanExternalVideos();
            })();
        """.trimIndent()
        player.evaluateJavascript(js, null)
    }

    private inner class ExternalVideoBridge {
        @JavascriptInterface
        fun onVideoCandidate(videoUrl: String?, pageTitle: String?, pageUrl: String?) {
            val media = videoUrl?.trim().orEmpty()
            val title = pageTitle?.trim().orEmpty()
            val page = pageUrl?.trim().orEmpty()
            runOnUiThread {
                handleExternalVideoCandidate(media, title, page)
            }
        }

        @JavascriptInterface
        fun onBlobVideoPlaying(pageTitle: String?, pageUrl: String?) {
            val sniffed = lastSniffedMp4Url
            val page = pageUrl?.trim().orEmpty()
            if (sniffed.isBlank()) return
            val title = pageTitle?.trim().orEmpty()
            runOnUiThread {
                if (lastSniffedPageUrl.isBlank() || sameUrlOrigin(lastSniffedPageUrl, page)) {
                    handleExternalVideoCandidate(sniffed, title, page)
                }
            }
        }

        @JavascriptInterface
        fun onMediaChunk(transferId: String?, base64Chunk: String?) {
            if (transferId.isNullOrBlank() || base64Chunk.isNullOrEmpty()) return
            val transfer = activeFetchTransfers[transferId] ?: return
            try {
                val bytes = Base64.decode(base64Chunk, Base64.DEFAULT)
                if (bytes.isNotEmpty()) {
                    synchronized(transfer) {
                        if (!transfer.closed) {
                            transfer.out.write(bytes)
                        }
                    }
                }
            } catch (e: Exception) {
                transfer.error = e.message ?: "Chunk write error"
                transfer.ok = false
                synchronized(transfer) {
                    if (!transfer.closed) {
                        transfer.closed = true
                        try { transfer.out.close() } catch (_: Exception) {}
                    }
                }
                transfer.latch.countDown()
            }
        }

        @JavascriptInterface
        fun onMediaEnd(transferId: String?, success: Boolean, errMsg: String?) {
            if (transferId.isNullOrBlank()) return
            val transfer = activeFetchTransfers[transferId] ?: return
            synchronized(transfer) {
                if (!transfer.closed) {
                    transfer.closed = true
                    try { transfer.out.flush() } catch (_: Exception) {}
                    try { transfer.out.close() } catch (_: Exception) {}
                }
            }
            if (transfer.error.isBlank()) {
                transfer.ok = success
                if (!success) {
                    transfer.error = errMsg?.takeIf { it.isNotBlank() } ?: "WebView fetch error"
                }
            }
            transfer.latch.countDown()
        }
    }

    private fun sameUrlOrigin(a: String, b: String): Boolean {
        return try {
            val ua = Uri.parse(a)
            val ub = Uri.parse(b)
            ua.host?.equals(ub.host, ignoreCase = true) == true
        } catch (_: Exception) {
            false
        }
    }

    private fun handleExternalVideoCandidate(mediaUrl: String, pageTitle: String, pageUrl: String) {
        if (!isSmartphoneDevice() || isFinishing || offlineOverlay != null) return
        if (isYouTubeHost(currentWebUrl) || isYouTubeHost(pageUrl)) return
        if (!OfflineVideoDownloader.isSafeHttpsSyntaxAndLiteral(mediaUrl)) return
        val key = mediaUrl.substringBefore('#')
        if (promptedExternalMediaUrls.contains(key) || downloadingExternalMediaUrls.contains(key)) return
        promptedExternalMediaUrls.add(key)

        videoPromptRunnable?.let { mainHandler.removeCallbacks(it) }
        val runnable = Runnable {
            if (isFinishing || offlineOverlay != null || isYouTubeHost(currentWebUrl)) return@Runnable
            showSaveExternalVideoPrompt(mediaUrl, pageTitle, pageUrl)
        }
        videoPromptRunnable = runnable
        mainHandler.postDelayed(runnable, 1000L)
    }

    private fun showSaveExternalVideoPrompt(mediaUrl: String, pageTitle: String, pageUrl: String) {
        pauseWebVideoPlayback()
        AlertDialog.Builder(this)
            .setTitle(R.string.save_video_title)
            .setMessage(R.string.save_external_video_message)
            .setCancelable(false)
            .setPositiveButton(R.string.btn_yes) { _, _ ->
                resumeWebVideoPlayback()
                startExternalVideoDownload(mediaUrl, pageTitle, pageUrl)
            }
            .setNegativeButton(R.string.btn_no) { _, _ ->
                resumeWebVideoPlayback()
            }
            .show()
    }

    private fun startExternalVideoDownload(mediaUrl: String, pageTitle: String, pageUrl: String) {
        val key = mediaUrl.substringBefore('#')
        if (downloadingExternalMediaUrls.contains(key)) return
        downloadingExternalMediaUrls.add(key)
        Toast.makeText(this, R.string.video_download_started_mp4, Toast.LENGTH_SHORT).show()
        val ua = currentWebUserAgent
        val referer = pageUrl.ifBlank { currentWebUrl }
        thread {
            try {
                val savedUri = OfflineVideoDownloader.downloadDirectMp4(
                    context = applicationContext,
                    mediaUrl = mediaUrl,
                    pageTitle = pageTitle,
                    referer = referer,
                    userAgent = ua
                )
                runOnUiThread {
                    downloadingExternalMediaUrls.remove(key)
                    if (!isFinishing) {
                        showVideoDownloadedDialog(savedUri)
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    downloadingExternalMediaUrls.remove(key)
                    if (!isFinishing) {
                        Toast.makeText(
                            this,
                            getString(R.string.video_download_failed, e.message ?: ""),
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
    }

    private fun showVideoDownloadedDialog(savedUri: Uri) {
        pauseWebVideoPlayback()
        AlertDialog.Builder(this)
            .setTitle(R.string.video_downloaded_title)
            .setMessage(R.string.video_downloaded_message)
            .setCancelable(false)
            .setPositiveButton(R.string.btn_watch_offline) { _, _ ->
                switchToOfflineVideo(savedUri)
            }
            .setNegativeButton(R.string.btn_continue_watching) { _, _ ->
                resumeWebVideoPlayback()
            }
            .show()
    }

    private fun switchToOfflineVideo(savedUri: Uri) {
        val player = webView
        if (player == null) {
            openOfflineVideoPlayer(savedUri, 0)
            return
        }
        player.evaluateJavascript(
            "(function(){var v=document.querySelector('video');return v?Math.floor(v.currentTime*1000):0;})()"
        ) { raw ->
            val posMs = raw?.trim()?.toIntOrNull() ?: 0
            openOfflineVideoPlayer(savedUri, posMs)
        }
    }

    private fun openOfflineVideoPlayer(videoUri: Uri, startPosMs: Int) {
        if (customView != null) hideCustomView()
        pauseWebVideoPlayback()
        webView?.onPause()
        closeOfflineVideoPlayer(resumeWeb = false)

        val container = rootContainer ?: run {
            launchExternalVideoPlayer(videoUri)
            return
        }
        val overlay = FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            isClickable = true
            isFocusable = true
        }
        val videoView = VideoView(this)
        val controller = MediaController(this)
        controller.setAnchorView(videoView)
        videoView.setMediaController(controller)
        videoView.layoutParams = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT,
            Gravity.CENTER
        )
        videoView.setOnPreparedListener { mp ->
            if (startPosMs > 1000 && startPosMs < mp.duration) {
                mp.seekTo(startPosMs)
            }
            mp.start()
        }
        videoView.setOnErrorListener { _, _, _ ->
            closeOfflineVideoPlayer(resumeWeb = true)
            launchExternalVideoPlayer(videoUri)
            true
        }

        val density = resources.displayMetrics.density
        val btnSize = (40 * density).toInt()
        val margin = (14 * density).toInt()
        val closeBg = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(Color.argb(170, 15, 23, 42))
            setStroke((1 * density).toInt(), Color.argb(120, 255, 255, 255))
        }
        val closeBtn = TextView(this).apply {
            text = "\u2715"
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
            background = closeBg
            layoutParams = FrameLayout.LayoutParams(btnSize, btnSize, Gravity.TOP or Gravity.END).apply {
                topMargin = margin
                rightMargin = margin
            }
            setOnClickListener { closeOfflineVideoPlayer(resumeWeb = true) }
        }

        overlay.addView(videoView)
        overlay.addView(closeBtn)
        container.addView(
            overlay,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        offlineOverlay = overlay
        offlineVideoView = videoView
        videoView.setVideoURI(videoUri)
        videoView.requestFocus()
    }

    private fun closeOfflineVideoPlayer(resumeWeb: Boolean) {
        offlineVideoView?.stopPlayback()
        offlineVideoView = null
        offlineOverlay?.let { overlay ->
            rootContainer?.removeView(overlay)
        }
        offlineOverlay = null
        if (resumeWeb) {
            webView?.onResume()
            webView?.requestFocus()
        }
    }

    private fun launchExternalVideoPlayer(videoUri: Uri) {
        try {
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(videoUri, "video/mp4")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(intent)
        } catch (_: Exception) {
            Toast.makeText(this, R.string.video_open_error, Toast.LENGTH_LONG).show()
        }
    }

    private fun immersiveSystemUiFlags(): Int = (
        View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
        View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
        View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
    )

    private fun hideCustomView() {
        if (customView == null) return
        customView = null
        setContentView(rootContainer)
        rootContainer?.visibility = View.VISIBLE
        smartphoneControlsBar?.visibility = View.VISIBLE
        window.decorView.systemUiVisibility = previousSystemUiVisibility
        val callback = customViewCallback
        customViewCallback = null
        callback?.onCustomViewHidden()
        webView?.requestFocus()
    }

    private fun showTvBackMenuDialog() {
        AlertDialog.Builder(this)
            .setTitle(R.string.app_name)
            .setMessage(R.string.tv_back_menu_message)
            .setPositiveButton(R.string.tv_home_menu) { _, _ -> showTvStartScreen() }
            .setNeutralButton(R.string.settings_title) { _, _ -> showSettingsDialog() }
            .setNegativeButton(R.string.btn_exit) { _, _ -> finish() }
            .show()
    }

    override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
        if (event != null && !isSmartphoneDevice() && event.keyCode == KeyEvent.KEYCODE_BACK) {
            when (event.action) {
                KeyEvent.ACTION_DOWN -> {
                    if (event.repeatCount == 0 && offlineOverlay == null && customView == null) {
                        tvBackLongPressTriggered = false
                        tvBackLongPressRunnable?.let { mainHandler.removeCallbacks(it) }
                        val runnable = Runnable {
                            if (!isFinishing) {
                                tvBackLongPressTriggered = true
                                showSettingsDialog()
                            }
                        }
                        tvBackLongPressRunnable = runnable
                        mainHandler.postDelayed(runnable, 650L)
                    }
                    if (tvBackLongPressTriggered) return true
                }
                KeyEvent.ACTION_UP -> {
                    tvBackLongPressRunnable?.let { mainHandler.removeCallbacks(it) }
                    tvBackLongPressRunnable = null
                    if (tvBackLongPressTriggered) {
                        tvBackLongPressTriggered = false
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_MENU ||
            keyCode == KeyEvent.KEYCODE_SETTINGS ||
            keyCode == KeyEvent.KEYCODE_INFO ||
            keyCode == KeyEvent.KEYCODE_GUIDE ||
            keyCode == KeyEvent.KEYCODE_MEDIA_TOP_MENU ||
            keyCode == KeyEvent.KEYCODE_PROG_YELLOW ||
            keyCode == KeyEvent.KEYCODE_PROG_BLUE
        ) {
            showSettingsDialog()
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && offlineOverlay != null) {
            closeOfflineVideoPlayer(resumeWeb = true)
            return true
        }
        if (keyCode == KeyEvent.KEYCODE_BACK && customView != null) {
            hideCustomView()
            return true
        }
        return super.onKeyDown(keyCode, event)
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        if (offlineOverlay != null) { closeOfflineVideoPlayer(resumeWeb = true); return }
        if (customView != null) { hideCustomView(); return }
        if (!isSmartphoneDevice() && tvStartScreen?.visibility == View.VISIBLE) {
            super.onBackPressed()
            return
        }
        val player = webView
        if (player != null && player.canGoBack()) {
            player.goBack()
        } else if (!isSmartphoneDevice()) {
            showTvStartScreen()
        } else {
            super.onBackPressed()
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus && customView != null) window.decorView.systemUiVisibility = immersiveSystemUiFlags()
    }

    private fun flushWebCookies() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                CookieManager.getInstance().flush()
            } catch (_: Exception) {
            }
        }
    }

    private fun resetYouTubeSession() {
        val cookieManager = CookieManager.getInstance()
        webView?.stopLoading()
        val finishReset = {
            runOnUiThread {
                if (isFinishing) return@runOnUiThread
                try {
                    WebStorage.getInstance().deleteAllData()
                } catch (_: Exception) {
                }
                webView?.apply {
                    clearCache(true)
                    clearHistory()
                    clearFormData()
                }
                flushWebCookies()
                Toast.makeText(this, R.string.youtube_session_reset_done, Toast.LENGTH_SHORT).show()
                openUrlInWebView(youtubeStartUrl(), customBrowsing = false)
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            cookieManager.removeSessionCookies {
                cookieManager.removeAllCookies {
                    finishReset()
                }
            }
        } else {
            @Suppress("DEPRECATION")
            cookieManager.removeAllCookie()
            finishReset()
        }
    }

    override fun onResume() {
        super.onResume()
        if (offlineOverlay == null && tvStartScreen?.visibility != View.VISIBLE) {
            webView?.onResume()
        }
        if (awaitingInstallPermission) {
            val pending = pendingUpdateApkFile
            if (pending != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val allowed = try {
                    packageManager.canRequestPackageInstalls()
                } catch (_: Exception) {
                    false
                }
                if (allowed) {
                    awaitingInstallPermission = false
                    pendingUpdateApkFile = null
                    mainHandler.postDelayed({
                        if (!isFinishing) launchApkInstaller(pending)
                    }, 250L)
                }
            }
        }
    }

    override fun onPause() {
        flushWebCookies()
        if (!isGoogleAuthUrl(currentWebUrl) && !isGoogleAuthUrl(webView?.url)) {
            pauseWebVideoPlayback()
        }
        super.onPause()
    }

    override fun onStop() {
        flushWebCookies()
        super.onStop()
    }

    override fun onDestroy() {
        tvBackLongPressRunnable?.let { mainHandler.removeCallbacks(it) }
        tvBackLongPressRunnable = null
        tvAuthScanRunnable?.let { mainHandler.removeCallbacks(it) }
        tvAuthScanRunnable = null
        videoPromptRunnable?.let { mainHandler.removeCallbacks(it) }
        videoPromptRunnable = null
        for (latch in activeHiddenLatches.values) {
            latch.countDown()
        }
        activeHiddenLatches.clear()
        for (hv in activeHiddenViews.values) {
            try {
                hv.stopLoading()
                hv.loadUrl("about:blank")
                rootContainer?.removeView(hv)
                hv.removeAllViews()
                hv.destroy()
            } catch (_: Exception) {}
        }
        activeHiddenViews.clear()
        for (transfer in activeFetchTransfers.values) {
            transfer.ok = false
            transfer.error = "Cancelled"
            synchronized(transfer) {
                if (!transfer.closed) {
                    transfer.closed = true
                    try { transfer.out.close() } catch (_: Exception) {}
                }
            }
            transfer.latch.countDown()
        }
        activeFetchTransfers.clear()
        closeOfflineVideoPlayer(resumeWeb = false)
        flushWebCookies()
        customViewCallback?.onCustomViewHidden()
        customViewCallback = null
        customView = null
        webView?.apply { stopLoading(); loadUrl("about:blank"); removeAllViews(); destroy() }
        webView = null
        updateDownloadCancelFlag?.set(true)
        updateDownloadCancelFlag = null
        try { updateProgressDialog?.dismiss() } catch (_: Exception) {}
        updateProgressDialog = null
        tvAuthInputBtn = null
        tvAuthNextBtn = null
        tvAuthQrBtn = null
        tvAuthHelperBar = null
        tvStartWatchBtn = null
        tvStartUpdateBtn = null
        tvStartSubtitleView = null
        tvStartPromoContainer = null
        tvStartScreen = null
        smartphoneControlsBar = null
        promoBannerView = null
        rootContainer = null
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        super.onDestroy()
    }
}
