package com.waqas.socialboost

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.GetCredentialResponse
import androidx.credentials.exceptions.GetCredentialException
import androidx.credentials.exceptions.NoCredentialException
import com.facebook.CallbackManager
import com.facebook.FacebookCallback
import com.facebook.FacebookException
import com.facebook.FacebookSdk
import com.facebook.login.LoginManager
import com.facebook.login.LoginResult
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import java.security.MessageDigest
import java.security.SecureRandom
import android.os.Handler
import android.os.Looper
import android.text.Editable
import android.text.TextWatcher
import android.util.Base64
import android.view.Gravity
import android.view.WindowInsets
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.widget.ArrayAdapter
import android.widget.CheckBox
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.Spinner
import android.widget.TextView
import com.waqas.socialboost.data.AccountEvent
import com.waqas.socialboost.data.AccountReport
import com.waqas.socialboost.data.AppNotification
import com.waqas.socialboost.data.AvatarLogic
import com.waqas.socialboost.data.BoostUser
import com.waqas.socialboost.data.Categories
import com.waqas.socialboost.data.CoinCelebrationLogic
import com.waqas.socialboost.data.CoinRules
import com.waqas.socialboost.data.CoinTransaction
import com.waqas.socialboost.data.DiscoveryLogic
import com.waqas.socialboost.data.LiveBalanceLogic
import com.waqas.socialboost.data.Platform
import com.waqas.socialboost.data.ProfileDraft
import com.waqas.socialboost.data.ProfileDraftLogic
import com.waqas.socialboost.data.ReportLogic
import com.waqas.socialboost.data.SocialAccount
import com.waqas.socialboost.data.UsernameRules
import com.waqas.socialboost.net.BoostRepository
import com.waqas.socialboost.net.FirebaseConfig
import com.waqas.socialboost.net.createRepository
import com.waqas.socialboost.ui.Palette
import com.waqas.socialboost.ui.addFull
import com.waqas.socialboost.ui.addWeighted
import com.waqas.socialboost.ui.card
import com.waqas.socialboost.ui.column
import com.waqas.socialboost.ui.dp
import com.waqas.socialboost.ui.goldGradient
import com.waqas.socialboost.ui.gradient
import com.waqas.socialboost.ui.ovalGradient
import com.waqas.socialboost.ui.input
import com.waqas.socialboost.ui.primaryButton
import com.waqas.socialboost.ui.rounded
import com.waqas.socialboost.ui.row
import com.waqas.socialboost.ui.scrollOf
import com.waqas.socialboost.ui.softButton
import com.waqas.socialboost.ui.space
import com.waqas.socialboost.ui.text
import com.waqas.socialboost.ui.toast
import java.io.ByteArrayOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * منصة «روّج حسابك» لترويج واكتشاف حسابات تيك توك وإنستغرام
 * وفيسبوك. العملات الداخلية للإبراز داخل المنصة فقط، والزائر
 * ينتقل للحساب ويتابع باختياره الحر؛ لا مكافأة على المتابعة
 * ولا قراءة لحالة متابعة على أي منصة خارجية.
 */
class MainActivity : Activity() {

    private lateinit var repo: BoostRepository
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    private var me: BoostUser? = null
    private var accounts: List<SocialAccount> = emptyList()
    private var transactions: List<CoinTransaction> = emptyList()
    private var events: List<AccountEvent> = emptyList()
    private var notifications: List<AppNotification> = emptyList()
    private var reports: List<AccountReport> = emptyList()

    private var tab = "discover"
    private var authMode = "login"
    private var busy = false

    // مسودات محفوظة خارج الشاشة حتى لا تُمسح الخانات أثناء الكتابة.
    private var draftName = ""
    private var draftEmail = ""
    private var draftPassword = ""
    private var draftReferral = ""
    private var draftSearch = ""
    // مسودة الملف مربوطة بـuid صاحبها، وتُمسح عند الخروج وتبديل الحساب.
    private var profileDraft = ProfileDraft()
    private var pendingPhotoUid = ""
    private var filterPlatform: String? = null
    private var filterCategory: String? = null
    private var reportMonthly = false

    // احتفال عملات معلّق: يُضبط عند كسب فعلي فقط ويُستهلك مرة واحدة.
    private var pendingCelebrationCoins = 0L
    private var profileRewardClaimedBefore: Boolean? = null
    private var coinBadge: TextView? = null

    // تحديث الرصيد حيًا: آخر رصيد معروف لهذا الحساب، وجلب دوري
    // ما دام التطبيق في الواجهة والمستخدم مسجلًا.
    private var lastKnownCoins: Long? = null
    private var inForeground = false
    private var liveRefreshScheduled = false
    private val liveRefreshRunnable = Runnable {
        liveRefreshScheduled = false
        if (!inForeground) return@Runnable
        refreshBalanceLive()
        scheduleLiveRefresh()
    }

    private var editingAccount: SocialAccount? = null
    private var formPlatform = Platform.TIKTOK
    private var formUsername = ""
    private var formDisplayName = ""
    private var formCategory = Categories.ALL.first()
    private var formDescription = ""
    private var formPublished = true

    /**
     * targetSdk 35+ يفرض edge-to-edge: المحتوى يرسم خلف شريطي
     * الحالة والتنقل. نغلّف كل شاشة بحاوية تضيف حشوة بمقدار
     * أشرطة النظام ولوحة المفاتيح حتى لا يُحجب أي عنصر.
     */
    override fun setContentView(view: View?) {
        if (view == null) { super.setContentView(view); return }
        val container = FrameLayout(this).apply {
            setBackgroundColor(Palette.DEEP)
            addView(view, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            ))
            setOnApplyWindowInsetsListener { v, insets ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val bars = insets.getInsets(
                        WindowInsets.Type.systemBars() or WindowInsets.Type.ime()
                    )
                    v.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                } else {
                    @Suppress("DEPRECATION")
                    v.setPadding(
                        insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                        insets.systemWindowInsetRight, insets.systemWindowInsetBottom
                    )
                }
                insets
            }
        }
        super.setContentView(container)
        container.requestApplyInsets()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repo = createRepository(this)
        showSplash()
        // شاشة البداية تنتقل حتمًا بعد مهلة قصيرة مهما حدث.
        mainHandler.postDelayed({
            if (repo.isSignedIn) loadAll { renderMain() } else renderAuth()
        }, 1200)
    }

    override fun onResume() {
        super.onResume()
        inForeground = true
        // تحديث فوري عند العودة إلى الواجهة ثم جلب دوري كل خمس ثوانٍ.
        if (::repo.isInitialized && repo.isSignedIn && me != null) {
            refreshBalanceLive()
        }
        scheduleLiveRefresh()
    }

    override fun onPause() {
        inForeground = false
        mainHandler.removeCallbacks(liveRefreshRunnable)
        liveRefreshScheduled = false
        super.onPause()
    }

    override fun onDestroy() {
        mainHandler.removeCallbacks(liveRefreshRunnable)
        executor.shutdownNow()
        super.onDestroy()
    }

    private fun scheduleLiveRefresh() {
        if (!inForeground || liveRefreshScheduled) return
        if (!::repo.isInitialized || !repo.isSignedIn) return
        liveRefreshScheduled = true
        mainHandler.postDelayed(
            liveRefreshRunnable, LiveBalanceLogic.POLL_INTERVAL_MS
        )
    }

    /**
     * جلب خفيف للملف والرصيد أثناء فتح التطبيق، فيظهر رصيد هدية
     * الأدمن خلال ثوانٍ دون إغلاق أو زر. عند تغيّر الرصيد تُجلب
     * المعاملات والإشعارات معه ليظهر إشعار الهدية. لا يعمل أثناء
     * عملية جارية أو كسب محلي معلّق حتى لا يتكرر الاحتفال، ونتيجة
     * جلسة سابقة أو خلفية تُهمل فلا يتسرب رصيد حساب لآخر.
     */
    private fun refreshBalanceLive() {
        if (!inForeground || busy || pendingCelebrationCoins > 0) return
        if (!::repo.isInitialized || !repo.isSignedIn || me == null) return
        val uidAtStart = repo.uid
        executor.execute {
            try {
                val user = repo.fetchMe() ?: return@execute
                val changed = lastKnownCoins != null &&
                    user.coins != lastKnownCoins
                val txs = if (changed) repo.fetchTransactions() else null
                val notifs = if (changed) repo.fetchNotifications() else null
                runOnUiThread {
                    if (!inForeground || repo.uid != uidAtStart || busy) {
                        return@runOnUiThread
                    }
                    val gain = LiveBalanceLogic.externalGain(
                        lastKnownCoins, user.coins, pendingCelebrationCoins
                    )
                    lastKnownCoins = user.coins
                    me = user
                    if (txs != null) transactions = txs
                    if (notifs != null) notifications = notifs
                    profileDraft = ProfileDraftLogic.bind(
                        profileDraft, repo.uid, user.name, user.photo
                    )
                    if (!changed) return@runOnUiThread
                    // إعادة الرسم عند تغيّر فعلي فقط، ودون مقاطعة كتابة
                    // جارية أو نموذج حساب مفتوح حتى لا تُمسح خانة.
                    val typing = currentFocus is EditText
                    if (!typing && editingAccount == null) renderMain()
                    else coinBadge?.text = "🪙 ${user.coins}"
                    if (gain > 0) {
                        playCoinChime()
                        animateCoins(gain, user.coins)
                    }
                }
            } catch (e: Exception) {
                // جلب دوري صامت: فشله لا يزعج المستخدم، والتالي يعوّضه.
            }
        }
    }

    // ---------- أدوات عامة ----------

    private fun <T> runRepo(
        block: () -> T,
        onDone: (T) -> Unit = {},
        onError: (String) -> Unit = { toast(it) }
    ) {
        if (busy) return
        busy = true
        executor.execute {
            try {
                val result = block()
                runOnUiThread { busy = false; onDone(result) }
            } catch (e: Exception) {
                runOnUiThread {
                    busy = false
                    onError(e.message ?: "تعذر إتمام العملية، حاول لاحقًا.")
                }
            }
        }
    }

    private fun loadAll(after: () -> Unit) {
        val uidAtStart = repo.uid
        runRepo({
            val user = repo.fetchMe()
            val all = repo.fetchAccounts()
            val txs = repo.fetchTransactions()
            val evs = repo.fetchMyEvents()
            val notifs = repo.fetchNotifications()
            val reps = if (user?.isAdmin == true) repo.fetchReports() else emptyList()
            listOf(user, all, txs, evs, notifs, reps)
        }, onDone = { result ->
            // نتيجة جلسة سابقة بعد تبديل الحساب: تُهمل ولا تُعرض.
            if (repo.uid != uidAtStart) return@runRepo
            @Suppress("UNCHECKED_CAST")
            me = result[0] as BoostUser?
            @Suppress("UNCHECKED_CAST")
            accounts = result[1] as List<SocialAccount>
            @Suppress("UNCHECKED_CAST")
            transactions = result[2] as List<CoinTransaction>
            @Suppress("UNCHECKED_CAST")
            events = result[3] as List<AccountEvent>
            @Suppress("UNCHECKED_CAST")
            notifications = result[4] as List<AppNotification>
            @Suppress("UNCHECKED_CAST")
            reports = result[5] as List<AccountReport>
            profileDraft = ProfileDraftLogic.bind(
                profileDraft, repo.uid, me?.name ?: "", me?.photo ?: ""
            )
            lastKnownCoins = me?.coins
            checkBoostExpiry()
            after()
            maybeCelebrateCoins()
            scheduleLiveRefresh()
        }, onError = { message ->
            toast(message)
            if (repo.isSignedIn) renderMain() else renderAuth()
        })
    }

    /**
     * مسح حالة الجلسة كلها من الذاكرة: الملف والحسابات والعملات
     * والمسودات والنماذج، حتى لا يتسرب شيء لحساب آخر يدخل بعدها.
     */
    private fun clearUserState(clearAuthDrafts: Boolean) {
        me = null
        accounts = emptyList(); transactions = emptyList()
        events = emptyList(); notifications = emptyList(); reports = emptyList()
        profileDraft = ProfileDraftLogic.clear()
        pendingCelebrationCoins = 0L
        profileRewardClaimedBefore = null
        coinBadge = null
        // رصيد الحساب السابق لا يُقارن برصيد من يدخل بعده أبدًا.
        lastKnownCoins = null
        pendingPhotoUid = ""
        draftSearch = ""; filterPlatform = null; filterCategory = null
        reportMonthly = false
        editingAccount = null
        formPlatform = Platform.TIKTOK
        formUsername = ""; formDisplayName = ""
        formCategory = Categories.ALL.first()
        formDescription = ""; formPublished = true
        tab = "discover"
        if (clearAuthDrafts) {
            draftName = ""; draftEmail = ""; draftPassword = ""; draftReferral = ""
        }
    }

    /**
     * احتفال كسب العملات: عملات ذهبية تدور وتقفز وتطير نحو شارة
     * الرصيد مع عدّاد يزداد ورنين قصير مولّد داخل التطبيق.
     * يعمل عند كسب فعلي فقط، مرة واحدة، دون حجب اللمس.
     */
    private fun maybeCelebrateCoins() {
        val user = me ?: return
        var amount = pendingCelebrationCoins
        pendingCelebrationCoins = 0L
        val claimedBefore = profileRewardClaimedBefore
        profileRewardClaimedBefore = null
        if (claimedBefore != null && CoinCelebrationLogic.profileRewardEarned(
                claimedBefore, user.profileRewardClaimed
            )
        ) amount += CoinRules.PROFILE_COMPLETE_COINS
        val prefs = getSharedPreferences("boost_local", MODE_PRIVATE)
        val welcomeKey = "welcomeCelebrated:${repo.uid}"
        if (CoinCelebrationLogic.welcomeDue(
                user.createdAt, System.currentTimeMillis(),
                prefs.getBoolean(welcomeKey, false)
            )
        ) {
            prefs.edit().putBoolean(welcomeKey, true).apply()
            amount += CoinRules.WELCOME_COINS
        }
        if (amount <= 0) return
        playCoinChime()
        animateCoins(amount, user.coins)
    }

    private fun animateCoins(amount: Long, newBalance: Long) {
        val decor = window.decorView as? FrameLayout ?: return
        val width = decor.width.takeIf { it > 0 } ?: return
        val height = decor.height.takeIf { it > 0 } ?: return
        // عدّاد الرصيد يزداد تدريجيًا حتى القيمة الجديدة.
        coinBadge?.let { badge ->
            val from = (newBalance - amount).coerceAtLeast(0)
            android.animation.ValueAnimator.ofInt(from.toInt(), newBalance.toInt())
                .apply {
                    duration = 1100
                    addUpdateListener {
                        if (badge.isAttachedToWindow) {
                            badge.text = "🪙 ${it.animatedValue}"
                        }
                    }
                    start()
                }
        }
        val label = text(
            "+$amount 🪙", 30f, Palette.ORANGE, true, Gravity.CENTER
        ).apply {
            isClickable = false; isFocusable = false
            setShadowLayer(6f, 0f, 2f, 0x66000000)
        }
        decor.addView(label, FrameLayout.LayoutParams(dp(220), dp(60)).apply {
            leftMargin = width / 2 - dp(110); topMargin = height / 2 - dp(120)
        })
        label.scaleX = 0.4f; label.scaleY = 0.4f; label.alpha = 0f
        label.animate().alpha(1f).scaleX(1.15f).scaleY(1.15f)
            .translationY(-dp(50).toFloat()).setDuration(450)
            .withEndAction {
                label.animate().alpha(0f).translationY(-dp(110).toFloat())
                    .setDuration(650)
                    .withEndAction { decor.removeView(label) }.start()
            }.start()
        // سبع عملات ذهبية: قفز ودوران ثم تطاير نحو أعلى الشاشة.
        repeat(7) { i ->
            val coin = text("🪙", 34f, Palette.GOLD, true, Gravity.CENTER).apply {
                isClickable = false; isFocusable = false
                background = goldGradient(this@MainActivity)
                setPadding(dp(6), dp(2), dp(6), dp(2))
            }
            val startX = width / 2 - dp(30) + (i - 3) * dp(26)
            val startY = height / 2
            decor.addView(coin, FrameLayout.LayoutParams(dp(60), dp(60)).apply {
                leftMargin = startX; topMargin = startY
            })
            coin.alpha = 0f
            coin.animate().alpha(1f)
                .translationY(-dp(90 + (i % 3) * 40).toFloat())
                .rotationY(720f).setStartDelay(i * 70L).setDuration(480)
                .withEndAction {
                    coin.animate()
                        .translationX((width - dp(90) - startX).toFloat())
                        .translationY(-(startY - dp(30)).toFloat())
                        .rotationY(1080f).scaleX(0.35f).scaleY(0.35f).alpha(0.15f)
                        .setDuration(620)
                        .withEndAction { decor.removeView(coin) }.start()
                }.start()
        }
    }

    /** رنين عملات قصير يُولَّد برمجيًا، يحترم كتم الجهاز. */
    private fun playCoinChime() {
        try {
            val audio = getSystemService(Context.AUDIO_SERVICE)
                as android.media.AudioManager
            if (audio.ringerMode == android.media.AudioManager.RINGER_MODE_SILENT) return
            if (audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) == 0) return
        } catch (e: Exception) { return }
        executor.execute {
            try {
                val sampleRate = 44100
                val durationMs = 420
                val count = sampleRate * durationMs / 1000
                val pcm = ShortArray(count)
                for (i in 0 until count) {
                    val t = i.toDouble() / sampleRate
                    // نغمتان متعاقبتان كرنين عملة: مي ثم سي عالية.
                    val freq = if (t < 0.09) 1318.5 else 1975.5
                    val envelope = kotlin.math.exp(-9.0 * t)
                    val value = kotlin.math.sin(2 * Math.PI * freq * t) * envelope
                    pcm[i] = (value * 16000).toInt().toShort()
                }
                val track = android.media.AudioTrack.Builder()
                    .setAudioAttributes(
                        android.media.AudioAttributes.Builder()
                            .setUsage(android.media.AudioAttributes.USAGE_GAME)
                            .setContentType(
                                android.media.AudioAttributes.CONTENT_TYPE_SONIFICATION
                            ).build()
                    )
                    .setAudioFormat(
                        android.media.AudioFormat.Builder()
                            .setSampleRate(sampleRate)
                            .setEncoding(android.media.AudioFormat.ENCODING_PCM_16BIT)
                            .setChannelMask(android.media.AudioFormat.CHANNEL_OUT_MONO)
                            .build()
                    )
                    .setBufferSizeInBytes(count * 2)
                    .setTransferMode(android.media.AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, count)
                track.play()
                Thread.sleep(durationMs + 120L)
                track.release()
            } catch (e: Exception) { /* الصوت ترف لا يعيق الكسب */ }
        }
    }

    private fun checkBoostExpiry() {
        val prefs = getSharedPreferences("boost_local", MODE_PRIVATE)
        val key = "expiryNotified:${repo.uid}"
        val notified = prefs.getStringSet(key, emptySet()) ?: emptySet()
        val now = System.currentTimeMillis()
        val expired = accounts.filter {
            it.ownerId == repo.uid && it.boostUntil in 1 until now &&
                now - it.boostUntil < 7L * 86400000L &&
                "${it.id}:${it.boostUntil}" !in notified
        }
        if (expired.isEmpty()) return
        val updated = notified.toMutableSet()
        expired.forEach { updated.add("${it.id}:${it.boostUntil}") }
        prefs.edit().putStringSet(key, updated).apply()
        executor.execute {
            expired.forEach {
                try {
                    repo.notifySelf(
                        "انتهى إبراز حسابك",
                        "انتهت فترة إبراز @${it.username}، تستطيع تجديدها بالعملات من حساباتي."
                    )
                } catch (e: Exception) { /* إشعار محلي تاليًا */ }
            }
        }
        expired.forEach { toast("انتهى إبراز @${it.username}") }
    }

    private fun watch(edit: EditText, setter: (String) -> Unit) {
        edit.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {
                setter(s?.toString() ?: "")
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun fmtDate(millis: Long): String =
        if (millis <= 0) "—"
        else SimpleDateFormat("yyyy/MM/dd HH:mm", Locale("ar")).format(Date(millis))

    private fun boostRemainingText(account: SocialAccount): String {
        val remaining = account.boostRemainingMs()
        if (remaining <= 0) return "غير مبرز"
        val days = remaining / 86400000L
        val hours = (remaining % 86400000L) / 3600000L
        return when {
            days > 0 -> "مبرز: باقي $days يوم و$hours ساعة"
            hours > 0 -> "مبرز: باقي $hours ساعة"
            else -> "مبرز: أقل من ساعة"
        }
    }

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: Exception) {
            toast("تعذر فتح الرابط على هذا الهاتف.")
        }
    }

    // ---------- شاشة البداية والدخول ----------

    private fun showSplash() {
        val root = column(24).apply {
            gravity = Gravity.CENTER
            background = gradient(this@MainActivity, 0)
        }
        val icon = ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher)
            layoutParams = LinearLayout.LayoutParams(dp(150), dp(150))
        }
        root.addView(icon)
        root.addFull(text("روّج حسابك", 34f, Color.WHITE, true, Gravity.CENTER), 16)
        root.addFull(
            text(
                "اكتشف حسابات تيك توك وإنستغرام وفيسبوك،\nوأبرز حسابك بالعملات داخل المنصة",
                16f, Color.WHITE, false, Gravity.CENTER
            ), 8
        )
        setContentView(root)
    }

    private fun renderAuth() {
        val root = column(20)
        val hero = column(18).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            background = gradient(this@MainActivity, 26)
            elevation = dp(4).toFloat()
        }
        hero.addView(ImageView(this).apply {
            setImageResource(R.drawable.ic_launcher)
            layoutParams = LinearLayout.LayoutParams(dp(92), dp(92))
        })
        hero.addFull(text("روّج حسابك", 32f, Color.WHITE, true, Gravity.CENTER), 10)
        hero.addFull(
            text(
                "اكتشف حسابات اجتماعية وأبرز حسابك بالعملات الذهبية داخل المنصة، والمتابعة اختيار حر للزائر.",
                15f, Color.WHITE, false, Gravity.CENTER
            ), 6
        )
        hero.addFull(
            text(
                "🪙 ${CoinRules.WELCOME_COINS} عملة ترحيبية عند إنشاء حسابك",
                15f, Palette.INK, true, Gravity.CENTER
            ).apply {
                background = goldGradient(this@MainActivity)
                setPadding(dp(14), dp(7), dp(14), dp(7))
            }, 12
        )
        root.addFull(hero, 4)
        if (repo.isDemo) {
            root.addFull(demoBanner(), 14)
        }
        val toggle = row()
        toggle.addWeighted(softButton(
            "تسجيل الدخول", if (authMode == "login") Color.WHITE else Palette.BLUE
        ) { authMode = "login"; renderAuth() }.apply {
            if (authMode == "login") background = gradient(this@MainActivity, 14)
        })
        toggle.addWeighted(softButton(
            "حساب جديد", if (authMode == "register") Color.WHITE else Palette.BLUE
        ) { authMode = "register"; renderAuth() }.apply {
            if (authMode == "register") background = gradient(this@MainActivity, 14)
        })
        root.addFull(toggle, 16)

        if (authMode == "register") {
            val nameInput = input("الاسم الكامل", draftName)
            watch(nameInput) { draftName = it }
            root.addFull(nameInput, 10)
        }
        val emailInput = input("البريد الإلكتروني", draftEmail)
        watch(emailInput) { draftEmail = it }
        root.addFull(emailInput, 10)
        val passInput = input("كلمة المرور", draftPassword, password = true)
        watch(passInput) { draftPassword = it }
        root.addFull(passInput, 10)
        if (authMode == "register") {
            val referralInput = input("كود دعوة صديق (اختياري)", draftReferral)
            watch(referralInput) { draftReferral = it }
            root.addFull(referralInput, 10)
        }
        root.addFull(primaryButton(
            if (authMode == "register") "إنشاء الحساب والحصول على ${CoinRules.WELCOME_COINS} عملة"
            else "تسجيل الدخول"
        ) { submitAuth() }, 14)

        root.addFull(text("أو تابع عبر", 14f, Palette.MUTED, false, Gravity.CENTER), 18)
        root.addFull(softButton("الدخول بحساب قوقل") { providerLogin("google.com") }, 8)
        root.addFull(softButton("الدخول بحساب فيسبوك") { providerLogin("facebook.com") }, 8)
        setContentView(scrollOf(root))
    }

    private fun demoBanner(): View = text(
        "وضع تجريبي محلي حتى تُحقن إعدادات Firebase الخاصة بالمنصة؛ بياناتك محفوظة على هذا الجهاز فقط.",
        14f, Palette.ORANGE, true, Gravity.CENTER
    ).apply {
        background = rounded(0xFFFFF3E0.toInt(), 12, this@MainActivity)
        setPadding(dp(12), dp(10), dp(12), dp(10))
    }

    private var facebookCallbackManager: CallbackManager? = null

    private fun providerLogin(providerId: String) {
        if (repo.isDemo) {
            toast("دخول المزودين يعمل على سيرفر Firebase الحقيقي فقط.")
            return
        }
        when (providerId) {
            "google.com" -> googleLogin()
            else -> facebookLogin()
        }
    }

    /**
     * دخول قوقل الفعلي عبر Credential Manager: يختار المستخدم
     * حسابه في واجهة قوقل، فيصل id_token ويُبادل بجلسة
     * Firebase عبر signInWithProvider. شرط عمله تسجيل بصمة
     * SHA-1 لمفتاح توقيع التطبيق في مشروع Firebase.
     */
    private fun googleLogin() {
        if (!FirebaseConfig.googleReady) {
            toast("معرف عميل قوقل غير مهيأ بعد.")
            return
        }
        val nonceBytes = ByteArray(32).also { SecureRandom().nextBytes(it) }
        val nonce = MessageDigest.getInstance("SHA-256").digest(nonceBytes)
            .joinToString("") { "%02x".format(it) }
        val option = GetSignInWithGoogleOption.Builder(FirebaseConfig.GOOGLE_WEB_CLIENT_ID)
            .setNonce(nonce)
            .build()
        val request = GetCredentialRequest.Builder()
            .addCredentialOption(option)
            .build()
        val manager = CredentialManager.create(this)
        manager.getCredentialAsync(
            this, request, CancellationSignal(),
            { command -> runOnUiThread(command) },
            object : androidx.credentials.CredentialManagerCallback<
                GetCredentialResponse, GetCredentialException> {
                override fun onResult(result: GetCredentialResponse) {
                    val credential = result.credential
                    if (credential is CustomCredential &&
                        credential.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                    ) {
                        val token = GoogleIdTokenCredential.createFrom(credential.data).idToken
                        finishProviderLogin("google.com", token)
                    } else {
                        toast("تعذر قراءة حساب قوقل المختار.")
                    }
                }

                override fun onError(e: GetCredentialException) {
                    val message = when {
                        e is NoCredentialException ->
                            "لا حساب قوقل متاح على هذا الهاتف، أضف حسابًا أو ادخل بالبريد."
                        e.message?.contains("28444") == true ||
                            e.message?.lowercase()?.contains("developer console") == true ->
                            "قوقل رفضت الطلب لأن بصمة توقيع التطبيق غير مسجلة بعد في مشروع Firebase."
                        else -> "أُلغي دخول قوقل أو تعذر: ${e.message ?: "حاول مرة أخرى"}"
                    }
                    toast(message)
                }
            }
        )
    }

    /**
     * دخول فيسبوك عبر حزمة Meta الرسمية. يعمل فور ملء
     * FACEBOOK_APP_ID في FirebaseConfig وتفعيل مزود Facebook
     * في Firebase Auth بمعرّف التطبيق وسرّه؛ لا سر في الكود.
     */
    private fun facebookLogin() {
        if (!FirebaseConfig.facebookReady) {
            AlertDialog.Builder(this)
                .setTitle("يحتاج تطبيق Meta أولًا")
                .setMessage(
                    "دخول فيسبوك جاهز في الكود، ويعمل فور إنشاء تطبيق في Meta for Developers وملء معرفه في إعدادات التطبيق وتفعيل مزود فيسبوك في Firebase. دخول البريد وقوقل متاحان الآن."
                )
                .setPositiveButton("فهمت", null)
                .show()
            return
        }
        if (!FacebookSdk.isInitialized()) {
            FacebookSdk.setApplicationId(FirebaseConfig.FACEBOOK_APP_ID)
            FacebookSdk.sdkInitialize(this)
        }
        val callbackManager = CallbackManager.Factory.create()
        facebookCallbackManager = callbackManager
        LoginManager.getInstance().registerCallback(
            callbackManager,
            object : FacebookCallback<LoginResult> {
                override fun onSuccess(result: LoginResult) {
                    finishProviderLogin(
                        "facebook.com", result.accessToken.token
                    )
                }

                override fun onCancel() = toast("أُلغي دخول فيسبوك.")
                override fun onError(error: FacebookException) =
                    toast("تعذر دخول فيسبوك: ${error.message ?: "حاول مرة أخرى"}")
            }
        )
        LoginManager.getInstance()
            .logInWithReadPermissions(this, listOf("public_profile", "email"))
    }

    private fun finishProviderLogin(providerId: String, token: String) {
        runRepo({
            repo.signInWithProvider(providerId, token)
            if (draftReferral.isNotBlank()) {
                try { repo.applyReferralCode(draftReferral) } catch (e: Exception) { /* يُبلَّغ تاليًا */ }
            }
        }, onDone = {
            clearUserState(clearAuthDrafts = true)
            loadAll { renderMain() }
        })
    }

    private fun submitAuth() {
        val email = draftEmail.trim()
        val password = draftPassword
        if (!email.contains("@") || !email.contains(".")) {
            toast("أدخل بريدًا إلكترونيًا صحيحًا."); return
        }
        if (password.length < 6) {
            toast("كلمة المرور 6 أحرف على الأقل."); return
        }
        if (authMode == "register" && draftName.isBlank()) {
            toast("أدخل اسمك الكامل."); return
        }
        runRepo({
            if (authMode == "register") repo.signUp(draftName, email, password)
            else repo.signIn(email, password)
            if (authMode == "register" && draftReferral.isNotBlank()) {
                try { repo.applyReferralCode(draftReferral) } catch (e: Exception) { /* يُبلَّغ تاليًا */ }
            }
        }, onDone = {
            clearUserState(clearAuthDrafts = true)
            loadAll { renderMain() }
        })
    }

    // ---------- الهيكل الرئيسي ----------

    private fun renderMain() {
        val root = column(0)
        root.setBackgroundColor(Palette.BG)
        root.addView(header())
        val content = column(14)
        when (tab) {
            "discover" -> renderDiscover(content)
            "my" -> renderMyAccounts(content)
            "coins" -> renderCoins(content)
            "reports" -> renderReports(content)
            "notifications" -> renderNotifications(content)
            else -> renderProfile(content)
        }
        root.addView(
            scrollOf(content),
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )
        root.addView(tabBar())
        setContentView(root)
    }

    /**
     * صورة بروفايل دائرية منسقة بمقاس ثابت وإطار متدرج من هوية
     * التطبيق: قصّ مربع منحاز لأعلى الصورة يحفظ الوجه والرأس
     * ولا يمدد الصورة، وأحرف أولى من الاسم عند غيابها. تُستعمل
     * في كل موضع تظهر فيه الصورة حتى لا تُقصّ في أي شاشة.
     */
    private fun avatarView(
        photoValue: String, name: String, sizeDp: Int,
        onClick: (() -> Unit)? = null
    ): FrameLayout {
        val frame = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp))
            if (onClick != null) setOnClickListener { onClick() }
        }
        val initials = text(
            AvatarLogic.initials(name), sizeDp * 0.34f, Color.WHITE, true, Gravity.CENTER
        ).apply {
            background = ovalGradient(this@MainActivity)
            gravity = Gravity.CENTER
        }
        frame.addView(
            initials,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        val image = ImageView(this).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            // الإطار المتدرج يظهر حول الصورة بسمك الحشوة، وقصّ
            // المخطط البيضاوي يجعل الصورة نفسها دائرة لا مستطيلًا.
            background = ovalGradient(this@MainActivity)
            val ring = dp(maxOf(2, sizeDp / 28))
            setPadding(ring, ring, ring, ring)
            outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setOval(0, 0, view.width, view.height)
                }
            }
            clipToOutline = true
            visibility = View.GONE
            tag = photoValue
        }
        frame.addView(
            image,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        fun show(bitmap: Bitmap) {
            image.setImageBitmap(squareBitmap(bitmap))
            image.visibility = View.VISIBLE
            initials.visibility = View.GONE
        }
        val bitmap = decodePhoto(photoValue)
        if (bitmap != null) show(bitmap)
        else if (photoValue.startsWith("http")) {
            // صورة مزود الدخول رابط بعيد: تُحمَّل وتُعرض عند وصولها،
            // وتبقى الأحرف الأولى ظاهرة حتى تصل أو إن تعذر تحميلها.
            executor.execute {
                try {
                    val bytes = java.net.URL(photoValue).openStream()
                        .use { it.readBytes() }
                    val remote = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    if (remote != null) runOnUiThread {
                        if (image.tag == photoValue) show(remote)
                    }
                } catch (e: Exception) { /* تبقى الأحرف الأولى */ }
            }
        }
        return frame
    }

    /** قصّ مربع منحاز لأعلى الصورة حتى لا يُقصّ الرأس والوجه. */
    private fun squareBitmap(bitmap: Bitmap): Bitmap {
        val (x, y, side) = AvatarLogic.squareCrop(bitmap.width, bitmap.height)
        if (side <= 0 || (x == 0 && y == 0 && side == bitmap.width &&
                side == bitmap.height)
        ) return bitmap
        return Bitmap.createBitmap(bitmap, x, y, side, side)
    }

    private fun header(): View {
        val bar = row().apply {
            background = gradient(this@MainActivity, 0)
            setPadding(dp(16), dp(12), dp(16), dp(12))
            elevation = dp(4).toFloat()
        }
        bar.addWeighted(text("✦ روّج حسابك", 22f, Color.WHITE, true))
        val badge = text("🪙 ${me?.coins ?: 0}", 17f, Palette.INK, true).apply {
            background = goldGradient(this@MainActivity)
            setPadding(dp(14), dp(6), dp(14), dp(6))
            elevation = dp(2).toFloat()
        }
        coinBadge = badge
        bar.addView(badge)
        val avatar = avatarView(me?.photo ?: "", me?.name ?: "", 42) {
            tab = "profile"
            editingAccount = null
            renderMain()
        }
        avatar.layoutParams = LinearLayout.LayoutParams(dp(42), dp(42)).apply {
            marginStart = dp(10)
        }
        bar.addView(avatar)
        return bar
    }

    private fun tabBar(): View {
        val unread = notifications.count { !it.read }
        val tabs = listOf(
            "discover" to "اكتشاف",
            "my" to "حساباتي",
            "coins" to "العملات",
            "reports" to "تقاريري",
            // العدد في سطر ثانٍ مقصود حتى لا تنكسر كلمة «إشعارات».
            "notifications" to if (unread > 0) "إشعارات\n($unread)" else "إشعارات",
            "profile" to "حسابي"
        )
        val bar = row().apply {
            setBackgroundColor(Color.WHITE)
            setPadding(dp(4), dp(6), dp(4), dp(6))
        }
        tabs.forEach { (id, label) ->
            val button = softButton(label, if (tab == id) Color.WHITE else Palette.MUTED) {
                tab = id
                editingAccount = null
                renderMain()
            }.apply {
                // ستة تبويبات في عرض الشاشة: خط أصغر وحشوة ضيقة
                // وارتفاع موحد وسطرا إشعارات دون انكسار أي كلمة.
                textSize = 12.5f
                maxLines = 2
                gravity = Gravity.CENTER
                setPadding(dp(2), dp(4), dp(2), dp(4))
                setLineSpacing(0f, 1.05f)
            }
            if (tab == id) button.background = gradient(this, 14)
            button.layoutParams =
                LinearLayout.LayoutParams(0, dp(54), 1f).apply {
                    marginEnd = dp(3)
                }
            bar.addView(button)
        }
        return bar
    }

    // ---------- الاكتشاف ----------

    private fun chipRow(options: List<Pair<String, String?>>, selected: String?,
                        onPick: (String?) -> Unit): View {
        val row = row()
        options.forEach { (label, value) ->
            val chip = softButton(
                label, if (selected == value) Color.WHITE else Palette.BLUE
            ) { onPick(value) }
            if (selected == value) chip.background = rounded(Palette.BLUE, 12, this)
            chip.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginEnd = dp(6) }
            row.addView(chip)
        }
        return HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(row)
        }
    }

    private fun renderDiscover(content: LinearLayout) {
        if (repo.isDemo) content.addFull(demoBanner(), 4)
        content.addFull(text("اكتشف حسابات جديدة", 22f, Palette.DEEP, true), 8)
        content.addFull(
            text("الحسابات المبرزة أولًا ثم الأحدث. زيارتك ومتابعتك باختيارك الحر.",
                14f, Palette.MUTED), 4
        )
        val search = input("ابحث باسم المستخدم أو الفئة أو الوصف…", draftSearch)
        watch(search) { draftSearch = it }
        content.addFull(search, 10)
        content.addFull(primaryButton("بحث") { renderMain() }, 8)
        content.addFull(chipRow(
            listOf("الكل" to null) + Platform.values().map { it.label to it.id },
            filterPlatform
        ) { filterPlatform = it; renderMain() }, 10)
        content.addFull(chipRow(
            listOf("كل الفئات" to null) + Categories.ALL.map { it to it },
            filterCategory
        ) { filterCategory = it; renderMain() }, 8)

        val visible = DiscoveryLogic.filter(
            DiscoveryLogic.sortForDiscovery(accounts),
            filterPlatform, filterCategory, draftSearch
        )
        if (visible.isEmpty()) {
            content.addFull(
                text("لا حسابات مطابقة بعد. أضف حسابك من تبويب حساباتي وأبرزه بالعملات.",
                    15f, Palette.MUTED, false, Gravity.CENTER), 24
            )
            return
        }
        // شبكة بطاقات صغيرة متجاورة: عمودان يملآن العرض.
        visible.chunked(2).forEach { pair ->
            val row = row()
            pair.forEach { account -> row.addWeighted(accountCard(account)) }
            if (pair.size == 1) row.addWeighted(space(1))
            content.addFull(row, 10)
        }
    }

    private fun platformColor(platform: Platform): Int = when (platform) {
        Platform.TIKTOK -> 0xFF111111.toInt()
        Platform.INSTAGRAM -> 0xFFC13584.toInt()
        Platform.FACEBOOK -> 0xFF1877F2.toInt()
    }

    private fun accountCard(account: SocialAccount): View {
        val platform = Platform.fromId(account.platform)
        val card = card()
        card.layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            .apply { marginEnd = dp(6); bottomMargin = dp(10) }
        val badge = text(
            "${platform.badge} ${platform.label}", 14f, Color.WHITE, true, Gravity.CENTER
        ).apply {
            background = rounded(platformColor(platform), 10, this@MainActivity)
            setPadding(dp(8), dp(6), dp(8), dp(6))
        }
        card.addFull(badge)
        if (account.isBoosted()) {
            card.addFull(text("⭐ ${boostRemainingText(account)}", 13f, Palette.INK, true).apply {
                background = goldGradient(this@MainActivity)
                setPadding(dp(10), dp(4), dp(10), dp(4))
            }, 6)
        }
        val ownerRow = row()
        val ownerAvatar = avatarView(
            account.ownerPhoto,
            account.ownerName.ifBlank { account.displayName.ifBlank { account.username } },
            44
        )
        ownerRow.addView(ownerAvatar)
        val ownerNames = column(0).apply {
            addView(text("@${account.username}", 16f, Palette.INK, true))
            val shownName = account.displayName.ifBlank { account.ownerName }
            if (shownName.isNotBlank()) {
                addView(text(shownName, 13f, Palette.MUTED))
            }
        }
        ownerNames.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ).apply { marginStart = dp(10) }
        ownerRow.addView(ownerNames)
        card.addFull(ownerRow, 10)
        card.addFull(text("الفئة: ${account.category}", 13f, Palette.BLUE), 4)
        if (account.description.isNotBlank()) {
            card.addFull(text(account.description, 13f, Palette.MUTED), 4)
        }
        card.addFull(
            text("👁 ${account.visits} زيارة • 🔗 ${account.clicks} ضغطة",
                13f, Palette.MUTED), 6
        )
        card.addFull(primaryButton("زيارة الحساب") { visitAccount(account, click = true) }, 8)
        val actions = row()
        actions.addWeighted(softButton("التفاصيل") { showAccountDetails(account) })
        if (account.ownerId != repo.uid) {
            actions.addWeighted(softButton("إبلاغ", Palette.RED) { reportDialog(account) })
        }
        card.addFull(actions, 6)
        return card
    }

    private fun visitAccount(account: SocialAccount, click: Boolean) {
        executor.execute {
            try {
                if (click) repo.recordClick(account) else repo.recordVisit(account)
            } catch (e: Exception) { /* العداد لا يمنع الزيارة */ }
        }
        openUrl(account.url.ifBlank {
            UsernameRules.profileUrl(Platform.fromId(account.platform), account.username)
        })
    }

    private fun showAccountDetails(account: SocialAccount) {
        executor.execute {
            try { repo.recordVisit(account) } catch (e: Exception) { /* تجاهل */ }
        }
        val platform = Platform.fromId(account.platform)
        AlertDialog.Builder(this)
            .setTitle("@${account.username}")
            .setMessage(
                "المنصة: ${platform.label}\n" +
                    "الاسم: ${account.displayName.ifBlank { "—" }}\n" +
                    "الفئة: ${account.category}\n" +
                    "الوصف: ${account.description.ifBlank { "—" }}\n" +
                    "صاحب الحساب: ${account.ownerName.ifBlank { "—" }}\n" +
                    "الزيارات: ${account.visits} • الضغطات: ${account.clicks}\n" +
                    boostRemainingText(account)
            )
            .setPositiveButton("زيارة الحساب") { _, _ -> visitAccount(account, click = true) }
            .setNegativeButton("إغلاق", null)
            .show()
    }

    private fun reportDialog(account: SocialAccount) {
        val reasons = arrayOf("محتوى مسيء", "حساب وهمي أو انتحال", "روابط ضارة", "إزعاج متكرر", "سبب آخر")
        AlertDialog.Builder(this)
            .setTitle("الإبلاغ عن @${account.username}")
            .setItems(reasons) { _, which ->
                runRepo({ repo.reportAccount(account, reasons[which]) }, onDone = {
                    toast("وصل بلاغك، شكرًا لحماية المنصة.")
                    loadAll { renderMain() }
                })
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    // ---------- حساباتي وإضافة حساب ----------

    private fun renderMyAccounts(content: LinearLayout) {
        if (editingAccount != null || formUsername == "__new__") {
            renderAccountForm(content)
            return
        }
        content.addFull(text("حساباتي", 22f, Palette.DEEP, true), 8)
        content.addFull(
            text("أضف حساباتك وأبرزها بالعملات لتظهر أولًا في الاكتشاف.",
                14f, Palette.MUTED), 4
        )
        content.addFull(primaryButton("＋ إضافة حساب") {
            editingAccount = SocialAccount()
            formPlatform = Platform.TIKTOK
            formUsername = ""; formDisplayName = ""
            formCategory = Categories.ALL.first()
            formDescription = ""; formPublished = true
            renderMain()
        }, 12)
        val mine = accounts.filter { it.ownerId == repo.uid }
            .sortedByDescending { it.createdAt }
        if (mine.isEmpty()) {
            content.addFull(
                text("لم تضف حسابًا بعد. أضف أول حساب واحصل على زيارات من الاكتشاف.",
                    15f, Palette.MUTED, false, Gravity.CENTER), 24
            )
            return
        }
        mine.forEach { account -> content.addFull(myAccountCard(account), 10) }
    }

    private fun myAccountCard(account: SocialAccount): View {
        val platform = Platform.fromId(account.platform)
        val card = card()
        val headRow = row()
        headRow.addView(avatarView(me?.photo ?: "", me?.name ?: "", 48))
        val headTexts = column(0).apply {
            addView(text(
                "${platform.badge} @${account.username} • ${platform.label}",
                17f, Palette.INK, true
            ))
            addView(text(
                "الفئة: ${account.category} • 👁 ${account.visits} • 🔗 ${account.clicks}",
                14f, Palette.MUTED
            ))
        }
        headTexts.layoutParams = LinearLayout.LayoutParams(
            0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f
        ).apply { marginStart = dp(12) }
        headRow.addView(headTexts)
        card.addFull(headRow)
        card.addFull(text(
            if (account.banned) "⛔ محظور من الإدارة" else boostRemainingText(account),
            14f, if (account.isBoosted()) Palette.ORANGE else Palette.MUTED, true
        ), 4)
        val actions = row()
        actions.addWeighted(softButton("تعديل") {
            editingAccount = account
            formPlatform = platform
            formUsername = account.username
            formDisplayName = account.displayName
            formCategory = account.category
            formDescription = account.description
            formPublished = account.published
            renderMain()
        })
        actions.addWeighted(softButton("زيارة") { visitAccount(account, click = false) })
        actions.addWeighted(softButton("حذف", Palette.RED) {
            AlertDialog.Builder(this)
                .setTitle("حذف @${account.username}؟")
                .setMessage("سيختفي الحساب من المنصة نهائيًا.")
                .setPositiveButton("حذف") { _, _ ->
                    runRepo({ repo.deleteAccount(account.id) }, onDone = {
                        toast("حُذف الحساب.")
                        loadAll { renderMain() }
                    })
                }
                .setNegativeButton("إلغاء", null)
                .show()
        })
        card.addFull(actions, 10)
        card.addFull(text("إبراز بالعملات (رصيدك ${me?.coins ?: 0}):", 14f, Palette.DEEP, true), 12)
        val packages = row()
        CoinRules.PACKAGES.forEach { pkg ->
            packages.addWeighted(softButton("${pkg.label}\n${pkg.coins} 🪙") {
                confirmBoost(account, pkg)
            })
        }
        card.addFull(packages, 6)
        return card
    }

    private fun confirmBoost(account: SocialAccount, pkg: com.waqas.socialboost.data.BoostPackage) {
        AlertDialog.Builder(this)
            .setTitle("إبراز @${account.username}")
            .setMessage(
                "تُخصم ${pkg.coins} عملة من رصيدك (${me?.coins ?: 0}) ويظهر حسابك أولًا في الاكتشاف لمدة ${pkg.label}."
            )
            .setPositiveButton("إبراز الآن") { _, _ ->
                runRepo({ repo.spendOnBoost(account, pkg) }, onDone = {
                    toast("بدأ إبراز حسابك لمدة ${pkg.label}.")
                    loadAll { renderMain() }
                })
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun spinnerOf(options: List<String>, selected: String,
                          onPick: (String) -> Unit): Spinner {
        val spinner = Spinner(this)
        spinner.adapter = ArrayAdapter(
            this, android.R.layout.simple_spinner_dropdown_item, options
        )
        spinner.setSelection(options.indexOf(selected).coerceAtLeast(0))
        spinner.onItemSelectedListener = object :
            android.widget.AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: android.widget.AdapterView<*>?, view: View?, pos: Int, id: Long
            ) { onPick(options[pos]) }
            override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
        }
        spinner.background = rounded(Color.WHITE, 12, this)
        spinner.setPadding(dp(12), dp(10), dp(12), dp(10))
        return spinner
    }

    private fun renderAccountForm(content: LinearLayout) {
        val editing = editingAccount ?: SocialAccount()
        content.addFull(
            text(if (editing.id.isBlank()) "إضافة حساب" else "تعديل الحساب",
                22f, Palette.DEEP, true), 8
        )
        content.addFull(text("نوع الحساب", 15f, Palette.INK, true), 12)
        content.addFull(spinnerOf(
            Platform.values().map { it.label }, formPlatform.label
        ) { label ->
            formPlatform = Platform.values().first { it.label == label }
        }, 6)
        content.addFull(text("اسم المستخدم", 15f, Palette.INK, true), 12)
        val usernameInput = input("مثال: waqas", formUsername)
        watch(usernameInput) { formUsername = it }
        content.addFull(usernameInput, 6)
        content.addFull(text("الاسم الظاهر (اختياري)", 15f, Palette.INK, true), 12)
        val displayInput = input("اسمك أو اسم قناتك", formDisplayName)
        watch(displayInput) { formDisplayName = it }
        content.addFull(displayInput, 6)
        content.addFull(text("فئة المحتوى", 15f, Palette.INK, true), 12)
        content.addFull(spinnerOf(Categories.ALL, formCategory) { formCategory = it }, 6)
        content.addFull(text("وصف قصير", 15f, Palette.INK, true), 12)
        val descInput = input("ماذا تنشر؟ سطر واحد يجذب الزائر", formDescription, multiline = true)
        watch(descInput) { formDescription = it }
        content.addFull(descInput, 6)
        val publishedBox = CheckBox(this).apply {
            text = "منشور في الاكتشاف"
            isChecked = formPublished
            textSize = 15f
            setOnCheckedChangeListener { _, checked -> formPublished = checked }
        }
        content.addFull(publishedBox, 10)
        content.addFull(primaryButton("حفظ الحساب") { saveAccountForm(editing) }, 14)
        content.addFull(softButton("رجوع") {
            editingAccount = null
            renderMain()
        }, 8)
    }

    private fun saveAccountForm(editing: SocialAccount) {
        val username = UsernameRules.clean(formUsername)
        if (!UsernameRules.isValid(formPlatform, username)) {
            toast(UsernameRules.errorMessage(formPlatform))
            return
        }
        val account = editing.copy(
            platform = formPlatform.id,
            username = username,
            displayName = formDisplayName.trim(),
            category = formCategory,
            description = formDescription.trim().take(160),
            url = UsernameRules.profileUrl(formPlatform, username),
            published = formPublished
        )
        runRepo({ repo.saveAccount(account) }, onDone = {
            editingAccount = null
            toast("حُفظ الحساب @${account.username}.")
            loadAll { renderMain() }
        })
    }

    // ---------- العملات ----------

    private fun renderCoins(content: LinearLayout) {
        val user = me
        content.addFull(text("عملاتي", 22f, Palette.DEEP, true), 8)
        val balanceCard = card().apply {
            background = gradient(this@MainActivity, 24)
            elevation = dp(5).toFloat()
        }
        balanceCard.addFull(text("رصيدك الحالي", 15f, Color.WHITE, false, Gravity.CENTER))
        balanceCard.addFull(
            text("🪙 ${user?.coins ?: 0}", 40f, Palette.GOLD_LIGHT, true, Gravity.CENTER)
                .apply { setShadowLayer(8f, 0f, 3f, 0x66000000) }, 4
        )
        balanceCard.addFull(
            text("العملات للإبراز داخل المنصة فقط، ولا تُشترى بها متابعات.",
                13f, Color.WHITE, false, Gravity.CENTER), 4
        )
        content.addFull(balanceCard, 12)

        content.addFull(text("اكسب عملات داخل التطبيق", 18f, Palette.DEEP, true), 14)
        val dailyAvailable = user != null &&
            CoinRules.dailyClaimAvailable(user.lastDailyClaimAt, System.currentTimeMillis())
        content.addFull(primaryButton(
            if (dailyAvailable) "تسجيل يومي: +${CoinRules.DAILY_COINS} عملة"
            else "أخذت عملات اليوم، عد غدًا"
        ) {
            if (!dailyAvailable) { toast("عد غدًا لعملات جديدة."); return@primaryButton }
            runRepo({
                repo.grantCoins(
                    CoinRules.DAILY_COINS, "daily", "عملات التسجيل اليومي",
                    mapOf("lastDailyClaimAt" to System.currentTimeMillis())
                )
            }, onDone = {
                pendingCelebrationCoins += CoinRules.DAILY_COINS
                toast("أضيفت ${CoinRules.DAILY_COINS} عملة إلى رصيدك.")
                loadAll { renderMain() }
            })
        }, 10)
        if (user != null && !user.profileRewardClaimed) {
            content.addFull(softButton("أكمل ملفك الشخصي: +${CoinRules.PROFILE_COMPLETE_COINS} عملة") {
                tab = "profile"; renderMain()
            }, 8)
        }

        content.addFull(text("ادعُ أصدقاءك إلى التطبيق", 18f, Palette.DEEP, true), 18)
        content.addFull(
            text("كود دعوتك: ${user?.referralCode ?: "—"} — تحصل أنت وصديقك على ${CoinRules.REFERRAL_COINS} عملة عند انضمامه بالكود.",
                14f, Palette.MUTED), 6
        )
        val inviteActions = row()
        inviteActions.addWeighted(softButton("نسخ الكود") {
            val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("referral", user?.referralCode ?: ""))
            toast("نُسخ كود الدعوة.")
        })
        inviteActions.addWeighted(softButton("مشاركة الدعوة") {
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(
                    Intent.EXTRA_TEXT,
                    "انضم إلى منصة روّج حسابك لاكتشاف حسابات اجتماعية وإبراز حسابك. كود دعوتي: ${user?.referralCode ?: ""}"
                )
            }
            startActivity(Intent.createChooser(share, "مشاركة الدعوة"))
        })
        inviteActions.addWeighted(softButton("استلام مكافآت الدعوة") {
            runRepo({ repo.claimReferralRewards() }, onDone = { count ->
                if (count > 0) pendingCelebrationCoins += CoinRules.REFERRAL_COINS * count
                toast(if (count > 0) "استلمت مكافأة $count دعوة." else "لا مكافآت دعوة بانتظارك.")
                loadAll { renderMain() }
            })
        })
        content.addFull(inviteActions, 8)
        if (user != null && user.invitedBy.isBlank()) {
            val codeInput = input("كود دعوة صديقك", draftReferral)
            watch(codeInput) { draftReferral = it }
            content.addFull(codeInput, 10)
            content.addFull(softButton("تطبيق كود الدعوة") {
                if (draftReferral.isBlank()) { toast("أدخل كود الدعوة."); return@softButton }
                runRepo({ repo.applyReferralCode(draftReferral) }, onDone = {
                    pendingCelebrationCoins += CoinRules.REFERRAL_COINS
                    draftReferral = ""
                    toast("طُبق الكود وأضيفت مكافأتك.")
                    loadAll { renderMain() }
                })
            }, 8)
        }

        content.addFull(text("باقات الإبراز", 18f, Palette.DEEP, true), 18)
        CoinRules.PACKAGES.forEach { pkg ->
            content.addFull(
                text("⭐ ${pkg.label}: ${pkg.coins} عملة — ظهور أولًا في الاكتشاف",
                    15f, Palette.INK), 6
            )
        }
        content.addFull(softButton("إبراز حساب من حساباتي") {
            tab = "my"; renderMain()
        }, 10)

        content.addFull(text("سجل المعاملات", 18f, Palette.DEEP, true), 18)
        if (transactions.isEmpty()) {
            content.addFull(text("لا معاملات بعد.", 14f, Palette.MUTED), 8)
        }
        transactions.take(50).forEach { tx ->
            val card = card()
            card.addFull(text(
                "${if (tx.amount >= 0) "＋" else "－"} ${kotlin.math.abs(tx.amount)} 🪙",
                16f, if (tx.amount >= 0) Palette.GREEN else Palette.RED, true
            ))
            card.addFull(text(tx.note, 14f, Palette.INK), 2)
            card.addFull(text(fmtDate(tx.createdAt), 12f, Palette.MUTED), 2)
            content.addFull(card, 8)
        }
    }

    // ---------- التقارير ----------

    private fun renderReports(content: LinearLayout) {
        content.addFull(text("تقاريري", 22f, Palette.DEEP, true), 8)
        val toggle = row()
        toggle.addWeighted(softButton("اليوم") { reportMonthly = false; renderMain() })
        toggle.addWeighted(softButton("هذا الشهر") { reportMonthly = true; renderMain() })
        content.addFull(toggle, 10)
        val report = ReportLogic.report(
            events, transactions, System.currentTimeMillis(), reportMonthly
        )
        val summary = card()
        summary.addFull(text(
            if (reportMonthly) "ملخص هذا الشهر" else "ملخص اليوم",
            17f, Palette.DEEP, true
        ))
        summary.addFull(text("👁 زيارات حساباتك: ${report.visits}", 15f, Palette.INK), 6)
        summary.addFull(text("🔗 ضغطات زيارة الحساب: ${report.clicks}", 15f, Palette.INK), 4)
        summary.addFull(text("⭐ مرات الإبراز: ${report.boosts}", 15f, Palette.INK), 4)
        summary.addFull(text("🪙 عملات مصروفة: ${report.coinsSpent}", 15f, Palette.INK), 4)
        summary.addFull(text("🪙 عملات مكتسبة: ${report.coinsEarned}", 15f, Palette.INK), 4)
        content.addFull(summary, 12)

        content.addFull(text("أداء كل حساب", 18f, Palette.DEEP, true), 14)
        val mine = accounts.filter { it.ownerId == repo.uid }
        if (mine.isEmpty()) {
            content.addFull(text("أضف حسابًا لترى أداءه هنا.", 14f, Palette.MUTED), 8)
        }
        mine.forEach { account ->
            val card = card()
            card.addFull(text(
                "${Platform.fromId(account.platform).badge} @${account.username}",
                16f, Palette.INK, true
            ))
            card.addFull(text(
                "إجمالي الزيارات ${account.visits} • إجمالي الضغطات ${account.clicks}",
                14f, Palette.MUTED), 4
            )
            card.addFull(text(boostRemainingText(account), 14f, Palette.ORANGE, true), 4)
            if (account.boostUntil > 0) {
                card.addFull(text(
                    "الإبراز حتى ${fmtDate(account.boostUntil)}", 13f, Palette.MUTED), 2
                )
            }
            content.addFull(card, 8)
        }
    }

    // ---------- الإشعارات ----------

    private fun renderNotifications(content: LinearLayout) {
        content.addFull(text("إشعاراتي", 22f, Palette.DEEP, true), 8)
        if (notifications.isEmpty()) {
            content.addFull(
                text("لا إشعارات بعد. تصلك هنا أخبار عملاتك وانتهاء إبراز حساباتك.",
                    14f, Palette.MUTED, false, Gravity.CENTER), 24
            )
            return
        }
        notifications.forEach { notification ->
            val card = card()
            card.addFull(text(
                (if (notification.read) "" else "🔴 ") + notification.title,
                16f, Palette.INK, true
            ))
            card.addFull(text(notification.body, 14f, Palette.MUTED), 4)
            card.addFull(text(fmtDate(notification.createdAt), 12f, Palette.MUTED), 4)
            if (!notification.read) {
                card.addFull(softButton("تعليم كمقروء") {
                    runRepo({ repo.markNotificationRead(notification.id) }, onDone = {
                        loadAll { renderMain() }
                    })
                }, 8)
            }
            content.addFull(card, 8)
        }
    }

    // ---------- الملف الشخصي والإدارة ----------

    private fun renderProfile(content: LinearLayout) {
        val user = me
        content.addFull(text("حسابي", 22f, Palette.DEEP, true), 8)
        if (repo.isDemo) content.addFull(demoBanner(), 8)
        // بطاقة بروفايل أنيقة: صورة دائرية في المنتصف بإطار متدرج
        // وأيقونة كاميرا، وتحتها الاسم والبريد وشارتا الرصيد والدعوة.
        val profileCard = card()
        val photoValue = profileDraft.photo.ifBlank { user?.photo ?: "" }
        val avatarWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(128), dp(128)).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                topMargin = dp(6)
            }
        }
        avatarWrap.addView(
            avatarView(photoValue, profileDraft.name.ifBlank { user?.name ?: "" }, 128) {
                pickPhoto()
            },
            FrameLayout.LayoutParams(dp(128), dp(128))
        )
        val cameraBadge = text("📷", 16f, Color.WHITE, true, Gravity.CENTER).apply {
            background = gradient(this@MainActivity, 999)
            gravity = Gravity.CENTER
            elevation = dp(4).toFloat()
            setOnClickListener { pickPhoto() }
        }
        avatarWrap.addView(
            cameraBadge,
            FrameLayout.LayoutParams(dp(38), dp(38)).apply {
                gravity = Gravity.BOTTOM or Gravity.START
            }
        )
        profileCard.addView(avatarWrap)
        profileCard.addFull(
            text(
                profileDraft.name.ifBlank { user?.name ?: "" },
                21f, Palette.INK, true, Gravity.CENTER
            ), 12
        )
        profileCard.addFull(
            text(user?.email ?: repo.email, 14f, Palette.MUTED, false, Gravity.CENTER), 4
        )
        val chips = row().apply { gravity = Gravity.CENTER }
        chips.addView(text("🪙 ${user?.coins ?: 0} عملة", 15f, Palette.INK, true).apply {
            background = goldGradient(this@MainActivity)
            setPadding(dp(16), dp(7), dp(16), dp(7))
        })
        val referralChip = text(
            "كود دعوتك: ${user?.referralCode ?: "—"}", 14f, Palette.BLUE, true
        ).apply {
            background = rounded(Palette.PALE, 999, this@MainActivity).apply {
                setStroke(dp(1), Palette.STROKE)
            }
            setPadding(dp(16), dp(7), dp(16), dp(7))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { marginStart = dp(10) }
        }
        chips.addView(referralChip)
        profileCard.addFull(chips, 14)
        profileCard.addFull(softButton("تغيير صورة البروفايل") { pickPhoto() }, 14)
        content.addFull(profileCard, 12)
        content.addFull(text("الاسم الكامل", 15f, Palette.INK, true), 14)
        val nameInput = input("اسمك الكامل", profileDraft.name)
        watch(nameInput) {
            if (profileDraft.ownerUid == repo.uid) {
                profileDraft = profileDraft.copy(name = it)
            }
        }
        content.addFull(nameInput, 6)
        content.addFull(primaryButton("حفظ الملف الشخصي") {
            if (profileDraft.ownerUid != repo.uid) {
                toast("أعد تحميل حسابك قبل حفظ الملف."); return@primaryButton
            }
            if (profileDraft.name.isBlank()) { toast("أدخل اسمك."); return@primaryButton }
            val draftToSave = profileDraft
            profileRewardClaimedBefore = user?.profileRewardClaimed ?: false
            runRepo({ repo.saveProfile(draftToSave.name, draftToSave.photo) }, onDone = {
                toast("حُفظ ملفك الشخصي.")
                loadAll { renderMain() }
            })
        }, 14)

        if (user?.isAdmin == true) renderAdmin(content)

        content.addFull(softButton("تسجيل الخروج", Palette.RED) {
            repo.signOut()
            // إنهاء جلسة فيسبوك أيضًا حتى يمكن الدخول بحساب آخر.
            try {
                if (FacebookSdk.isInitialized()) LoginManager.getInstance().logOut()
            } catch (e: Exception) { /* جلسة المنصة أُغلقت أصلًا */ }
            clearUserState(clearAuthDrafts = true)
            authMode = "login"
            renderAuth()
        }, 20)
        content.addFull(softButton("حذف حسابي وبياناتي نهائيًا", Palette.RED) {
            AlertDialog.Builder(this)
                .setTitle("حذف الحساب نهائيًا؟")
                .setMessage(
                    "سيُحذف حسابك في روّج حسابك وكل بياناتك: ملفك وحساباتك " +
                    "المدرجة وعملاتك وإشعاراتك، ولا يمكن التراجع عن ذلك."
                )
                .setPositiveButton("احذف حسابي") { _, _ ->
                    runRepo({ repo.deleteMyAccount() }, onDone = {
                        try {
                            if (FacebookSdk.isInitialized()) {
                                LoginManager.getInstance().logOut()
                            }
                        } catch (e: Exception) { /* الحساب حُذف أصلًا */ }
                        clearUserState(clearAuthDrafts = true)
                        authMode = "login"
                        toast("حُذف حسابك وبياناتك نهائيًا.")
                        renderAuth()
                    })
                }
                .setNegativeButton("إلغاء", null)
                .show()
        }, 12)
    }

    private fun renderAdmin(content: LinearLayout) {
        content.addFull(text("إدارة المنصة", 20f, Palette.DEEP, true), 22)
        content.addFull(
            text("بلاغات مفتوحة: ${reports.count { it.status == "open" }}",
                15f, Palette.MUTED), 6
        )
        reports.filter { it.status == "open" }.forEach { report ->
            val account = accounts.firstOrNull { it.id == report.accountId }
            val card = card()
            card.addFull(text(
                "بلاغ عن @${account?.username ?: report.accountId}",
                16f, Palette.INK, true
            ))
            card.addFull(text("السبب: ${report.reason} • ${fmtDate(report.createdAt)}",
                14f, Palette.MUTED), 4)
            val actions = row()
            if (account != null) {
                actions.addWeighted(softButton(
                    if (account.banned) "رفع الحظر" else "حظر الحساب",
                    Palette.RED
                ) {
                    runRepo({
                        repo.setAccountBanned(account.id, !account.banned)
                        repo.setReportStatus(report.id, "closed")
                    }, onDone = {
                        toast(if (account.banned) "رُفع الحظر." else "حُظر الحساب المسيء.")
                        loadAll { renderMain() }
                    })
                })
            }
            actions.addWeighted(softButton("إغلاق البلاغ") {
                runRepo({ repo.setReportStatus(report.id, "closed") }, onDone = {
                    loadAll { renderMain() }
                })
            })
            card.addFull(actions, 8)
            content.addFull(card, 8)
        }
        content.addFull(text("كل الحسابات", 17f, Palette.DEEP, true), 14)
        accounts.sortedByDescending { it.reportCount }.take(30).forEach { account ->
            val card = card()
            card.addFull(text(
                "${Platform.fromId(account.platform).badge} @${account.username}" +
                    if (account.banned) " ⛔" else "",
                15f, Palette.INK, true
            ))
            card.addFull(text(
                "بلاغات: ${account.reportCount} • زيارات ${account.visits} • ضغطات ${account.clicks}",
                13f, Palette.MUTED), 4
            )
            card.addFull(softButton(
                if (account.banned) "رفع الحظر" else "حظر", Palette.RED
            ) {
                runRepo({ repo.setAccountBanned(account.id, !account.banned) }, onDone = {
                    loadAll { renderMain() }
                })
            }, 8)
            content.addFull(card, 8)
        }
    }

    // ---------- صورة البروفايل ----------

    private fun pickPhoto() {
        pendingPhotoUid = repo.uid
        val intent = Intent(Intent.ACTION_PICK).apply { type = "image/*" }
        try {
            @Suppress("DEPRECATION")
            startActivityForResult(intent, REQUEST_PHOTO)
        } catch (e: Exception) {
            toast("تعذر فتح المعرض على هذا الهاتف.")
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        facebookCallbackManager?.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PHOTO || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        executor.execute {
            try {
                val bitmap = contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it)
                } ?: throw Exception("no image")
                // تُحفظ الصورة مربعة مقصوصة من قرب أعلاها حتى
                // يظهر الوجه كاملًا في الدائرة في كل الشاشات.
                val scaled = scaleBitmap(squareBitmap(bitmap), 400)
                val out = ByteArrayOutputStream()
                scaled.compress(Bitmap.CompressFormat.JPEG, 80, out)
                val base64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
                runOnUiThread {
                    if (pendingPhotoUid != repo.uid ||
                        profileDraft.ownerUid != repo.uid
                    ) return@runOnUiThread
                    profileDraft = profileDraft.copy(
                        photo = "data:image/jpeg;base64,$base64"
                    )
                    toast("اختيرت الصورة، اضغط حفظ الملف الشخصي.")
                    renderMain()
                }
            } catch (e: Exception) {
                runOnUiThread { toast("تعذر قراءة الصورة المختارة.") }
            }
        }
    }

    private fun scaleBitmap(bitmap: Bitmap, maxSide: Int): Bitmap {
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest <= maxSide) return bitmap
        val ratio = maxSide.toFloat() / longest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    private fun decodePhoto(dataUri: String): Bitmap? {
        if (!dataUri.startsWith("data:image")) return null
        return try {
            val bytes = Base64.decode(dataUri.substringAfter(","), Base64.DEFAULT)
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        } catch (e: Exception) {
            null
        }
    }

    companion object {
        private const val REQUEST_PHOTO = 4101
    }
}
