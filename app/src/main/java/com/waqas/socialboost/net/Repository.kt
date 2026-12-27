package com.waqas.socialboost.net

import android.content.Context
import com.waqas.socialboost.data.AccountEvent
import com.waqas.socialboost.data.AccountReport
import com.waqas.socialboost.data.AppNotification
import com.waqas.socialboost.data.BoostPackage
import com.waqas.socialboost.data.BoostUser
import com.waqas.socialboost.data.CoinRules
import com.waqas.socialboost.data.CoinTransaction
import com.waqas.socialboost.data.SocialAccount
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

/**
 * واجهة بيانات المنصة. كل الدوال حاجبة وتُستدعى من خيط خلفي.
 * لا توجد هنا أي عملية مكافأة مقابل متابعة حساب خارجي.
 */
interface BoostRepository {
    val isDemo: Boolean
    val uid: String
    val email: String
    val isSignedIn: Boolean

    fun signUp(name: String, email: String, password: String)
    fun signIn(email: String, password: String)
    /** تبادل رمز قوقل/فيسبوك بجلسة Firebase عند توفر إعداداتهما. */
    fun signInWithProvider(providerId: String, providerToken: String)
    fun signOut()
    /** حذف حساب المستخدم نفسه وبياناته نهائيًا (شرط Google Play). */
    fun deleteMyAccount()

    fun fetchMe(): BoostUser?
    fun saveProfile(name: String, photo: String)
    fun fetchAccounts(): List<SocialAccount>
    fun fetchMyAccounts(): List<SocialAccount>
    fun saveAccount(account: SocialAccount): String
    fun deleteAccount(accountId: String)
    fun recordVisit(account: SocialAccount)
    fun recordClick(account: SocialAccount)

    fun fetchTransactions(): List<CoinTransaction>
    fun fetchMyEvents(): List<AccountEvent>
    fun grantCoins(amount: Long, type: String, note: String, userPatch: Map<String, Any> = emptyMap()): Long
    fun spendOnBoost(account: SocialAccount, pkg: BoostPackage): SocialAccount

    fun fetchNotifications(): List<AppNotification>
    fun markNotificationRead(notificationId: String)
    fun notifySelf(title: String, body: String)

    fun reportAccount(account: SocialAccount, reason: String)
    fun fetchReports(): List<AccountReport>
    fun setAccountBanned(accountId: String, banned: Boolean)
    fun setReportStatus(reportId: String, status: String)

    fun applyReferralCode(code: String)
    fun claimReferralRewards(): Int
}

fun referralCodeFor(uid: String): String =
    "WQ" + uid.filter { it.isLetterOrDigit() }.take(8).uppercase()
        .ifBlank { UUID.randomUUID().toString().take(8).uppercase() }

fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(20)

/** يختار مستودع Firebase إن حُقنت إعداداته، وإلا الوضع التجريبي المحلي. */
fun createRepository(context: Context): BoostRepository =
    if (FirebaseConfig.isEmbedded) FirebaseRepository(context)
    else DemoRepository(context)

// ---------------------------------------------------------------------
// وضع تجريبي محلي: يعمل كاملًا على الجهاز حتى تُحقن إعدادات Firebase،
// ببيانات محفوظة في SharedPreferences وحسابات اكتشاف نموذجية موسومة.
// ---------------------------------------------------------------------

class DemoRepository(context: Context) : BoostRepository {
    override val isDemo = true
    private val prefs = context.getSharedPreferences("boost_demo", Context.MODE_PRIVATE)

    override var uid: String
        get() = prefs.getString("uid", "") ?: ""
        private set(value) = prefs.edit().putString("uid", value).apply()
    override var email: String
        get() = prefs.getString("email", "") ?: ""
        private set(value) = prefs.edit().putString("email", value).apply()
    override val isSignedIn: Boolean get() = uid.isNotBlank()

    private fun load(key: String): JSONArray =
        try { JSONArray(prefs.getString(key, "[]")) } catch (e: Exception) { JSONArray() }

    private fun save(key: String, array: JSONArray) =
        prefs.edit().putString(key, array.toString()).apply()

    private fun hash(password: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(password.toByteArray()).joinToString("") { "%02x".format(it) }

    override fun signUp(name: String, email: String, password: String) {
        val users = load("users")
        for (i in 0 until users.length()) {
            if (users.getJSONObject(i).optString("email").equals(email.trim(), true)) {
                throw FirebaseException("هذا البريد مسجل من قبل، سجّل الدخول.")
            }
        }
        val id = newId()
        val now = System.currentTimeMillis()
        users.put(JSONObject()
            .put("uid", id).put("name", name.trim()).put("email", email.trim())
            .put("passHash", hash(password)).put("photo", "")
            .put("coins", CoinRules.WELCOME_COINS).put("role", "user")
            .put("banned", false).put("profileComplete", false)
            .put("profileRewardClaimed", false).put("lastDailyClaimAt", 0L)
            .put("referralCode", referralCodeFor(id)).put("invitedBy", "")
            .put("createdAt", now).put("updatedAt", now))
        save("users", users)
        uid = id; this.email = email.trim()
        addTx(CoinRules.WELCOME_COINS, "welcome", "عملات ترحيبية عند إنشاء الحساب", "")
        notifySelf("أهلًا بك في روّج حسابك", "حصلت على ${CoinRules.WELCOME_COINS} عملة ترحيبية لإبراز حسابك.")
        seedDemoAccounts()
    }

    override fun signIn(email: String, password: String) {
        val users = load("users")
        for (i in 0 until users.length()) {
            val u = users.getJSONObject(i)
            if (u.optString("email").equals(email.trim(), true) &&
                u.optString("passHash") == hash(password)
            ) {
                uid = u.optString("uid"); this.email = email.trim()
                seedDemoAccounts()
                return
            }
        }
        throw FirebaseException("البريد أو كلمة المرور غير صحيحة.")
    }

    override fun signInWithProvider(providerId: String, providerToken: String) {
        throw FirebaseException("دخول قوقل وفيسبوك يحتاج إعدادات Firebase الخاصة بالمنصة أولًا.")
    }

    override fun signOut() { uid = ""; email = "" }

    override fun deleteMyAccount() {
        // الوضع التجريبي محلي بالكامل: مسح كل بيانات الجهاز.
        prefs.edit().clear().apply()
    }

    private fun userJson(): JSONObject? {
        val users = load("users")
        for (i in 0 until users.length()) {
            val u = users.getJSONObject(i)
            if (u.optString("uid") == uid) return u
        }
        return null
    }

    private fun updateUser(mutator: (JSONObject) -> Unit) {
        val users = load("users")
        for (i in 0 until users.length()) {
            val u = users.getJSONObject(i)
            if (u.optString("uid") == uid) {
                mutator(u)
                u.put("updatedAt", System.currentTimeMillis())
            }
        }
        save("users", users)
    }

    override fun fetchMe(): BoostUser? = userJson()?.let { userFromJson(it) }

    override fun saveProfile(name: String, photo: String) {
        updateUser { u ->
            u.put("name", name.trim())
            if (photo.isNotBlank()) u.put("photo", photo)
            u.put("profileComplete", name.isNotBlank())
        }
        val me = fetchMe() ?: return
        if (me.profileComplete && !me.profileRewardClaimed) {
            grantCoins(
                CoinRules.PROFILE_COMPLETE_COINS, "profile",
                "مكافأة إكمال الملف الشخصي",
                mapOf("profileRewardClaimed" to true)
            )
        }
    }

    private fun seedDemoAccounts() {
        if (load("accounts").length() > 0) return
        val now = System.currentTimeMillis()
        val samples = listOf(
            Triple("tiktok", "waqas.demo", "حساب نموذجي للتجربة"),
            Triple("instagram", "waqas.demo", "حساب نموذجي للتجربة"),
            Triple("facebook", "waqas.demo", "حساب نموذجي للتجربة")
        )
        val accounts = JSONArray()
        samples.forEachIndexed { index, (platform, username, desc) ->
            accounts.put(accountToJson(SocialAccount(
                id = "demo$index", ownerId = "demo-owner", ownerName = "نموذجي",
                platform = platform, username = username,
                displayName = "حساب نموذجي", category = "ترفيه",
                description = desc,
                url = com.waqas.socialboost.data.UsernameRules.profileUrl(
                    com.waqas.socialboost.data.Platform.fromId(platform), username
                ),
                clicks = 0, visits = 0,
                boostStartedAt = if (index == 0) now else 0,
                boostUntil = if (index == 0) now + 86400000L else 0,
                createdAt = now - index * 3600000L, updatedAt = now
            )))
        }
        save("accounts", accounts)
    }

    override fun fetchAccounts(): List<SocialAccount> {
        seedDemoAccounts()
        val accounts = load("accounts")
        return (0 until accounts.length()).map { accountFromJson(accounts.getJSONObject(it)) }
    }

    override fun fetchMyAccounts(): List<SocialAccount> =
        fetchAccounts().filter { it.ownerId == uid }

    override fun saveAccount(account: SocialAccount): String {
        val accounts = load("accounts")
        val now = System.currentTimeMillis()
        val me = fetchMe()
        val toSave = account.copy(
            id = account.id.ifBlank { newId() },
            ownerId = uid,
            ownerName = me?.name ?: "",
            ownerPhoto = me?.photo ?: "",
            updatedAt = now,
            createdAt = if (account.createdAt == 0L) now else account.createdAt
        )
        var replaced = false
        for (i in 0 until accounts.length()) {
            if (accounts.getJSONObject(i).optString("id") == toSave.id) {
                accounts.put(i, accountToJson(toSave)); replaced = true
            }
        }
        if (!replaced) {
            if (fetchMyAccounts().size >= CoinRules.MAX_ACCOUNTS_PER_USER) {
                throw FirebaseException("بلغت حد الحسابات المسموح (${CoinRules.MAX_ACCOUNTS_PER_USER}).")
            }
            accounts.put(accountToJson(toSave))
        }
        save("accounts", accounts)
        return toSave.id
    }

    override fun deleteAccount(accountId: String) {
        val accounts = load("accounts")
        val kept = JSONArray()
        for (i in 0 until accounts.length()) {
            val a = accounts.getJSONObject(i)
            if (!(a.optString("id") == accountId && a.optString("ownerId") == uid)) kept.put(a)
        }
        save("accounts", kept)
    }

    private fun bumpAccount(accountId: String, field: String) {
        val accounts = load("accounts")
        for (i in 0 until accounts.length()) {
            val a = accounts.getJSONObject(i)
            if (a.optString("id") == accountId) {
                a.put(field, a.optLong(field, 0) + 1)
                a.put("updatedAt", System.currentTimeMillis())
            }
        }
        save("accounts", accounts)
    }

    private fun addEvent(account: SocialAccount, type: String) {
        val events = load("events")
        events.put(JSONObject()
            .put("id", newId()).put("ownerId", account.ownerId)
            .put("accountId", account.id).put("type", type)
            .put("visitorId", uid).put("createdAt", System.currentTimeMillis()))
        save("events", events)
    }

    override fun recordVisit(account: SocialAccount) {
        if (account.ownerId == uid) return
        bumpAccount(account.id, "visits"); addEvent(account, "visit")
    }

    override fun recordClick(account: SocialAccount) {
        if (account.ownerId == uid) return
        bumpAccount(account.id, "clicks"); addEvent(account, "click")
    }

    private fun addTx(amount: Long, type: String, note: String, accountId: String) {
        val txs = load("transactions")
        txs.put(JSONObject()
            .put("id", newId()).put("ownerId", uid).put("type", type)
            .put("amount", amount).put("note", note).put("accountId", accountId)
            .put("createdAt", System.currentTimeMillis()))
        save("transactions", txs)
    }

    override fun fetchTransactions(): List<CoinTransaction> {
        val txs = load("transactions")
        return (0 until txs.length()).map { txFromJson(txs.getJSONObject(it)) }
            .filter { it.ownerId == uid }
            .sortedByDescending { it.createdAt }
    }

    override fun fetchMyEvents(): List<AccountEvent> {
        val events = load("events")
        return (0 until events.length()).map { eventFromJson(events.getJSONObject(it)) }
            .filter { it.ownerId == uid }
            .sortedByDescending { it.createdAt }
    }

    override fun grantCoins(
        amount: Long, type: String, note: String, userPatch: Map<String, Any>
    ): Long {
        var balance = 0L
        updateUser { u ->
            balance = u.optLong("coins", 0) + amount
            u.put("coins", balance)
            userPatch.forEach { (k, v) -> u.put(k, v) }
        }
        addTx(amount, type, note, "")
        notifySelf("عملات جديدة", "$note: +$amount عملة. رصيدك الآن $balance.")
        return balance
    }

    override fun spendOnBoost(account: SocialAccount, pkg: BoostPackage): SocialAccount {
        val me = fetchMe() ?: throw FirebaseException("سجّل الدخول أولًا.")
        if (!CoinRules.canAfford(me.coins, pkg.coins)) {
            throw FirebaseException("رصيدك ${me.coins} عملة لا يكفي باقة ${pkg.label} (${pkg.coins} عملة).")
        }
        val now = System.currentTimeMillis()
        val updated = account.copy(
            boostStartedAt = now,
            boostUntil = CoinRules.boostEnd(account.boostUntil, pkg.days, now),
            updatedAt = now
        )
        updateUser { it.put("coins", me.coins - pkg.coins) }
        saveAccount(updated)
        addTx(-pkg.coins, "boost", "إبراز @${account.username} لمدة ${pkg.label}", account.id)
        notifySelf("بدأ إبراز حسابك", "حساب @${account.username} مبرز الآن لمدة ${pkg.label}.")
        return updated
    }

    override fun fetchNotifications(): List<AppNotification> {
        val items = load("notifications")
        return (0 until items.length()).map { notifFromJson(items.getJSONObject(it)) }
            .filter { it.ownerId == uid }
            .sortedByDescending { it.createdAt }
    }

    override fun markNotificationRead(notificationId: String) {
        val items = load("notifications")
        for (i in 0 until items.length()) {
            val n = items.getJSONObject(i)
            if (n.optString("id") == notificationId) n.put("read", true)
        }
        save("notifications", items)
    }

    override fun notifySelf(title: String, body: String) {
        if (uid.isBlank()) return
        val items = load("notifications")
        items.put(JSONObject()
            .put("id", newId()).put("ownerId", uid).put("title", title)
            .put("body", body).put("read", false)
            .put("createdAt", System.currentTimeMillis()))
        save("notifications", items)
    }

    override fun reportAccount(account: SocialAccount, reason: String) {
        val reports = load("reports")
        reports.put(JSONObject()
            .put("id", newId()).put("reporterId", uid)
            .put("accountId", account.id).put("reason", reason)
            .put("status", "open").put("createdAt", System.currentTimeMillis()))
        save("reports", reports)
        bumpAccount(account.id, "reportCount")
    }

    override fun fetchReports(): List<AccountReport> {
        val reports = load("reports")
        return (0 until reports.length()).map { reportFromJson(reports.getJSONObject(it)) }
            .sortedByDescending { it.createdAt }
    }

    override fun setAccountBanned(accountId: String, banned: Boolean) {
        val accounts = load("accounts")
        for (i in 0 until accounts.length()) {
            val a = accounts.getJSONObject(i)
            if (a.optString("id") == accountId) a.put("banned", banned)
        }
        save("accounts", accounts)
    }

    override fun setReportStatus(reportId: String, status: String) {
        val reports = load("reports")
        for (i in 0 until reports.length()) {
            val r = reports.getJSONObject(i)
            if (r.optString("id") == reportId) r.put("status", status)
        }
        save("reports", reports)
    }

    override fun applyReferralCode(code: String) {
        val me = fetchMe() ?: throw FirebaseException("سجّل الدخول أولًا.")
        if (me.invitedBy.isNotBlank()) throw FirebaseException("استعملت كود دعوة من قبل.")
        val clean = code.trim().uppercase()
        if (clean == me.referralCode) throw FirebaseException("لا تستطيع استعمال كود دعوتك نفسه.")
        val users = load("users")
        var inviterUid = ""
        for (i in 0 until users.length()) {
            val u = users.getJSONObject(i)
            if (u.optString("referralCode") == clean) inviterUid = u.optString("uid")
        }
        if (inviterUid.isBlank()) throw FirebaseException("كود الدعوة غير موجود.")
        updateUser { it.put("invitedBy", inviterUid) }
        val claims = load("referralClaims")
        claims.put(JSONObject()
            .put("id", newId()).put("inviterUid", inviterUid)
            .put("inviteeUid", uid).put("claimed", false)
            .put("createdAt", System.currentTimeMillis()))
        save("referralClaims", claims)
        grantCoins(CoinRules.REFERRAL_COINS, "referral", "مكافأة الانضمام بدعوة صديق")
    }

    override fun claimReferralRewards(): Int {
        val claims = load("referralClaims")
        var count = 0
        for (i in 0 until claims.length()) {
            val c = claims.getJSONObject(i)
            if (count < 3 && c.optString("inviterUid") == uid && !c.optBoolean("claimed", false)) {
                c.put("claimed", true); count++
            }
        }
        save("referralClaims", claims)
        if (count > 0) {
            grantCoins(
                CoinRules.REFERRAL_COINS * count, "referral",
                "مكافأة دعوة $count صديق إلى التطبيق"
            )
        }
        return count
    }
}

// تحويلات JSON مشتركة بين الوضع التجريبي وFirebase.
fun userFromJson(f: JSONObject) = BoostUser(
    uid = f.optString("uid"), name = f.optString("name"),
    email = f.optString("email"), photo = f.optString("photo"),
    coins = f.optLong("coins", 0), role = f.optString("role", "user"),
    banned = f.optBoolean("banned", false),
    profileComplete = f.optBoolean("profileComplete", false),
    profileRewardClaimed = f.optBoolean("profileRewardClaimed", false),
    lastDailyClaimAt = f.optLong("lastDailyClaimAt", 0),
    referralCode = f.optString("referralCode"),
    invitedBy = f.optString("invitedBy"),
    createdAt = f.optLong("createdAt", 0), updatedAt = f.optLong("updatedAt", 0)
)

fun accountToJson(a: SocialAccount): JSONObject = JSONObject()
    .put("id", a.id).put("ownerId", a.ownerId).put("ownerName", a.ownerName)
    .put("ownerPhoto", a.ownerPhoto).put("platform", a.platform)
    .put("username", a.username).put("displayName", a.displayName)
    .put("category", a.category).put("description", a.description)
    .put("url", a.url).put("clicks", a.clicks).put("visits", a.visits)
    .put("boostStartedAt", a.boostStartedAt).put("boostUntil", a.boostUntil)
    .put("published", a.published).put("banned", a.banned)
    .put("reportCount", a.reportCount)
    .put("createdAt", a.createdAt).put("updatedAt", a.updatedAt)

fun accountFromJson(f: JSONObject) = SocialAccount(
    id = f.optString("id"), ownerId = f.optString("ownerId"),
    ownerName = f.optString("ownerName"), ownerPhoto = f.optString("ownerPhoto"),
    platform = f.optString("platform", "tiktok"), username = f.optString("username"),
    displayName = f.optString("displayName"), category = f.optString("category", "أخرى"),
    description = f.optString("description"), url = f.optString("url"),
    clicks = f.optLong("clicks", 0), visits = f.optLong("visits", 0),
    boostStartedAt = f.optLong("boostStartedAt", 0),
    boostUntil = f.optLong("boostUntil", 0),
    published = f.optBoolean("published", true),
    banned = f.optBoolean("banned", false),
    reportCount = f.optLong("reportCount", 0),
    createdAt = f.optLong("createdAt", 0), updatedAt = f.optLong("updatedAt", 0)
)

fun txFromJson(f: JSONObject) = CoinTransaction(
    id = f.optString("id"), ownerId = f.optString("ownerId"),
    type = f.optString("type"), amount = f.optLong("amount", 0),
    note = f.optString("note"), accountId = f.optString("accountId"),
    createdAt = f.optLong("createdAt", 0)
)

fun eventFromJson(f: JSONObject) = AccountEvent(
    id = f.optString("id"), ownerId = f.optString("ownerId"),
    accountId = f.optString("accountId"), type = f.optString("type"),
    visitorId = f.optString("visitorId"), createdAt = f.optLong("createdAt", 0)
)

fun notifFromJson(f: JSONObject) = AppNotification(
    id = f.optString("id"), ownerId = f.optString("ownerId"),
    title = f.optString("title"), body = f.optString("body"),
    read = f.optBoolean("read", false), createdAt = f.optLong("createdAt", 0)
)

fun reportFromJson(f: JSONObject) = AccountReport(
    id = f.optString("id"), reporterId = f.optString("reporterId"),
    accountId = f.optString("accountId"), reason = f.optString("reason"),
    status = f.optString("status", "open"), createdAt = f.optLong("createdAt", 0)
)
