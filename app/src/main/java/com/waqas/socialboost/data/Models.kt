package com.waqas.socialboost.data

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * منصة ترويج واكتشاف حسابات اجتماعية بصيغة مشروعة:
 * العملات الداخلية تُستثمر في إبراز الحساب داخل المنصة فقط،
 * ولا توجد أي مكافأة مشروطة بمتابعة حساب بعينه، ولا قراءة
 * لحالة متابعة على أي منصة خارجية.
 */

enum class Platform(val id: String, val label: String, val badge: String) {
    TIKTOK("tiktok", "تيك توك", "♪"),
    INSTAGRAM("instagram", "إنستغرام", "◎"),
    FACEBOOK("facebook", "فيسبوك", "f");

    companion object {
        fun fromId(id: String): Platform =
            values().firstOrNull { it.id == id } ?: TIKTOK
    }
}

object Categories {
    val ALL = listOf(
        "ترفيه", "تقنية", "طبخ", "رياضة", "تعليم", "أعمال وتسويق",
        "موضة وجمال", "سفر", "ألعاب", "خواطر وأدب", "دين ومجتمع", "أخرى"
    )
}

data class BoostUser(
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val photo: String = "",
    val coins: Long = 0,
    val role: String = "user",
    val banned: Boolean = false,
    val profileComplete: Boolean = false,
    val profileRewardClaimed: Boolean = false,
    val lastDailyClaimAt: Long = 0,
    val referralCode: String = "",
    val invitedBy: String = "",
    val createdAt: Long = 0,
    val updatedAt: Long = 0
) {
    val isAdmin: Boolean get() = role == "admin"
}

/** مسودة الملف الشخصي مربوطة بصاحبها: لا تظهر لحساب آخر أبدًا. */
data class ProfileDraft(
    val ownerUid: String = "",
    val name: String = "",
    val photo: String = ""
)

object ProfileDraftLogic {
    /**
     * عند تبديل الحساب تُستبدل المسودة كلها باسم وصورة صاحب
     * الجلسة الحالية من الخادم، وعند بقاء الحساب نفسه تُحفظ
     * تعديلات لم تُحفظ بعد ولا تُمسح أثناء الكتابة.
     */
    fun bind(
        current: ProfileDraft, uid: String,
        serverName: String, serverPhoto: String
    ): ProfileDraft =
        if (uid.isNotBlank() && current.ownerUid == uid) {
            current.copy(
                name = current.name.ifBlank { serverName },
                photo = current.photo.ifBlank { serverPhoto }
            )
        } else {
            ProfileDraft(ownerUid = uid, name = serverName, photo = serverPhoto)
        }

    fun clear(): ProfileDraft = ProfileDraft()
}

/**
 * عرض صورة البروفايل دائرة منسقة: قصّ مربع متناسب لا يمدد
 * الصورة، ومنحاز لأعلى الصورة الطولية حتى يبقى الوجه والرأس
 * ظاهرين بدل قصّهما من المنتصف، وأحرف أولى عند غياب الصورة.
 */
object AvatarLogic {
    /** الأحرف الأولى من أول كلمتين في الاسم، أو نجمة عند غيابه. */
    fun initials(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (parts.isEmpty()) return "✦"
        return parts.take(2).joinToString("") { it.first().uppercase() }
    }

    /**
     * مستطيل القصّ المربع داخل صورة بعرض وارتفاع معلومين:
     * يعيد [x, y, side]. الصورة الطولية تُقصّ من قرب أعلاها
     * (انحياز 18٪ من الفائض) حفظًا للرأس والوجه، والعريضة
     * تُقصّ من منتصفها أفقيًا.
     */
    fun squareCrop(width: Int, height: Int): IntArray {
        if (width <= 0 || height <= 0) return intArrayOf(0, 0, 0)
        val side = minOf(width, height)
        val x = (width - side) / 2
        val y = ((height - side) * 0.18f).toInt()
        return intArrayOf(x, y, side)
    }
}

/** قرار احتفال العملات: عند الكسب الفعلي فقط، ولا يتكرر بلا كسب جديد. */
object CoinCelebrationLogic {
    fun welcomeDue(createdAt: Long, now: Long, alreadyCelebrated: Boolean): Boolean =
        !alreadyCelebrated && createdAt > 0 && now - createdAt in 0..300_000L

    fun profileRewardEarned(claimedBefore: Boolean, claimedAfter: Boolean): Boolean =
        !claimedBefore && claimedAfter
}

/**
 * تحديث الرصيد حيًا أثناء فتح التطبيق: جلب دوري قصير ما دام
 * التطبيق في الواجهة، فيظهر رصيد الهدية خلال ثوانٍ دون إعادة
 * تشغيل. الزيادة الخارجية (هدية أدمن) تُحتفل مرة واحدة فقط،
 * لأن الرصيد المعروف يُحدَّث فور رصدها فلا تتكرر في الجلب التالي.
 */
object LiveBalanceLogic {
    /** كل خمس ثوانٍ: ظهور سريع دون إفراط في الطلبات أو البطارية. */
    const val POLL_INTERVAL_MS = 5_000L

    /**
     * مقدار الزيادة التي لم يسببها المستخدم من داخل التطبيق.
     * أول جلب بعد الدخول أو تبديل الحساب لا احتفال فيه، والنقصان
     * أو الثبات لا احتفال فيه، وكسب محلي معلّق يُخصم من الزيادة
     * حتى لا يُحتفل به مرتين.
     */
    fun externalGain(previous: Long?, current: Long, locallyPending: Long): Long {
        if (previous == null) return 0L
        val delta = current - previous
        if (delta <= 0L) return 0L
        return (delta - locallyPending.coerceAtLeast(0L)).coerceAtLeast(0L)
    }
}

data class SocialAccount(
    val id: String = "",
    val ownerId: String = "",
    val ownerName: String = "",
    val ownerPhoto: String = "",
    val platform: String = Platform.TIKTOK.id,
    val username: String = "",
    val displayName: String = "",
    val category: String = "أخرى",
    val description: String = "",
    val url: String = "",
    val clicks: Long = 0,
    val visits: Long = 0,
    val boostStartedAt: Long = 0,
    val boostUntil: Long = 0,
    val published: Boolean = true,
    val banned: Boolean = false,
    val reportCount: Long = 0,
    val createdAt: Long = 0,
    val updatedAt: Long = 0
) {
    fun isBoosted(now: Long = System.currentTimeMillis()): Boolean =
        boostUntil > now && published && !banned

    fun boostRemainingMs(now: Long = System.currentTimeMillis()): Long =
        (boostUntil - now).coerceAtLeast(0)
}

data class CoinTransaction(
    val id: String = "",
    val ownerId: String = "",
    val type: String = "",
    val amount: Long = 0,
    val note: String = "",
    val accountId: String = "",
    val createdAt: Long = 0
)

data class AccountEvent(
    val id: String = "",
    val ownerId: String = "",
    val accountId: String = "",
    val type: String = "", // click أو visit
    val visitorId: String = "",
    val createdAt: Long = 0
)

data class AppNotification(
    val id: String = "",
    val ownerId: String = "",
    val title: String = "",
    val body: String = "",
    val read: Boolean = false,
    val createdAt: Long = 0
)

data class AccountReport(
    val id: String = "",
    val reporterId: String = "",
    val accountId: String = "",
    val reason: String = "",
    val status: String = "open",
    val createdAt: Long = 0
)

/** باقة إبراز: مدة بالأيام مقابل عملات داخلية. */
data class BoostPackage(val days: Int, val coins: Long, val label: String)

object CoinRules {
    const val WELCOME_COINS = 100L
    const val PROFILE_COMPLETE_COINS = 30L
    const val DAILY_COINS = 20L
    const val REFERRAL_COINS = 30L
    const val MAX_ACCOUNTS_PER_USER = 10

    val PACKAGES = listOf(
        BoostPackage(1, 50, "يوم واحد"),
        BoostPackage(3, 120, "ثلاثة أيام"),
        BoostPackage(7, 250, "أسبوع"),
        BoostPackage(30, 800, "شهر")
    )

    /** نهاية الإبراز الجديد: يمتد من نهاية الحالي إن كان فعالًا. */
    fun boostEnd(currentBoostUntil: Long, days: Int, now: Long): Long {
        val start = maxOf(now, currentBoostUntil)
        return start + days.toLong() * 24L * 60L * 60L * 1000L
    }

    fun canAfford(balance: Long, cost: Long): Boolean = cost > 0 && balance >= cost

    /** التسجيل اليومي متاح مرة كل يوم تقويمي بتوقيت الجهاز. */
    fun dailyClaimAvailable(lastClaimAt: Long, now: Long): Boolean {
        if (lastClaimAt <= 0L) return true
        val a = java.util.Calendar.getInstance().apply { timeInMillis = lastClaimAt }
        val b = java.util.Calendar.getInstance().apply { timeInMillis = now }
        return a.get(java.util.Calendar.YEAR) != b.get(java.util.Calendar.YEAR) ||
            a.get(java.util.Calendar.DAY_OF_YEAR) != b.get(java.util.Calendar.DAY_OF_YEAR)
    }
}

object UsernameRules {
    private val TIKTOK = Regex("^[A-Za-z0-9._]{2,24}$")
    private val INSTAGRAM = Regex("^[A-Za-z0-9._]{1,30}$")
    private val FACEBOOK = Regex("^[A-Za-z0-9.]{5,50}$")

    /** ينظّف اسم المستخدم من @ والروابط الملصقة والمسافات. */
    fun clean(raw: String): String {
        var value = raw.trim()
        value = value.substringAfter("://", value)
        value = value.substringAfter("tiktok.com/", value)
        value = value.substringAfter("instagram.com/", value)
        value = value.substringAfter("facebook.com/", value)
        value = value.substringBefore('?').substringBefore('/').trim()
        return value.removePrefix("@").trim()
    }

    fun isValid(platform: Platform, raw: String): Boolean {
        val username = clean(raw)
        if (username.isBlank() || username.contains("..")) return false
        if (username.startsWith(".") || username.endsWith(".")) return false
        return when (platform) {
            Platform.TIKTOK -> TIKTOK.matches(username)
            Platform.INSTAGRAM -> INSTAGRAM.matches(username)
            Platform.FACEBOOK -> FACEBOOK.matches(username)
        }
    }

    fun profileUrl(platform: Platform, raw: String): String {
        val username = clean(raw)
        return when (platform) {
            Platform.TIKTOK -> "https://www.tiktok.com/@$username"
            Platform.INSTAGRAM -> "https://www.instagram.com/$username/"
            Platform.FACEBOOK -> "https://www.facebook.com/$username"
        }
    }

    fun errorMessage(platform: Platform): String = when (platform) {
        Platform.TIKTOK -> "اسم مستخدم تيك توك: حروف وأرقام ونقطة وشرطة سفلية، من 2 إلى 24."
        Platform.INSTAGRAM -> "اسم مستخدم إنستغرام: حروف وأرقام ونقطة وشرطة سفلية، حتى 30."
        Platform.FACEBOOK -> "اسم مستخدم فيسبوك: حروف وأرقام ونقطة، من 5 إلى 50."
    }
}

object DiscoveryLogic {
    /** المبرزة أولًا ثم الأحدث، مع إخفاء المحظورة وغير المنشورة. */
    fun sortForDiscovery(
        accounts: List<SocialAccount>,
        now: Long = System.currentTimeMillis()
    ): List<SocialAccount> = accounts
        .filter { it.published && !it.banned }
        .sortedWith(
            compareByDescending<SocialAccount> { it.isBoosted(now) }
                .thenByDescending { it.boostUntil }
                .thenByDescending { it.createdAt }
        )

    fun filter(
        accounts: List<SocialAccount>,
        platformId: String?,
        category: String?,
        query: String
    ): List<SocialAccount> {
        val q = query.trim().lowercase()
        return accounts.filter { account ->
            (platformId == null || account.platform == platformId) &&
                (category == null || account.category == category) &&
                (q.isBlank() ||
                    account.username.lowercase().contains(q) ||
                    account.displayName.lowercase().contains(q) ||
                    account.description.lowercase().contains(q) ||
                    account.ownerName.lowercase().contains(q))
        }
    }
}

data class PeriodReport(
    val clicks: Long = 0,
    val visits: Long = 0,
    val coinsSpent: Long = 0,
    val coinsEarned: Long = 0,
    val boosts: Long = 0
)

object ReportLogic {
    fun periodStart(now: Long, monthly: Boolean): Long {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = now }
        cal.set(java.util.Calendar.HOUR_OF_DAY, 0)
        cal.set(java.util.Calendar.MINUTE, 0)
        cal.set(java.util.Calendar.SECOND, 0)
        cal.set(java.util.Calendar.MILLISECOND, 0)
        if (monthly) cal.set(java.util.Calendar.DAY_OF_MONTH, 1)
        return cal.timeInMillis
    }

    fun report(
        events: List<AccountEvent>,
        transactions: List<CoinTransaction>,
        now: Long,
        monthly: Boolean
    ): PeriodReport {
        val from = periodStart(now, monthly)
        val periodEvents = events.filter { it.createdAt >= from }
        val periodTx = transactions.filter { it.createdAt >= from }
        return PeriodReport(
            clicks = periodEvents.count { it.type == "click" }.toLong(),
            visits = periodEvents.count { it.type == "visit" }.toLong(),
            coinsSpent = periodTx.filter { it.amount < 0 }.sumOf { -it.amount },
            coinsEarned = periodTx.filter { it.amount > 0 }.sumOf { it.amount },
            boosts = periodTx.count { it.type == "boost" }.toLong()
        )
    }
}
