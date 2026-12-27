package com.waqas.socialboost.net

import android.content.Context
import android.content.SharedPreferences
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
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

class FirebaseException(message: String) : Exception(message)

/**
 * مستودع Firebase عبر واجهات REST الرسمية (Auth + Firestore)
 * دون SDK خارجي. المجموعات: boost_users وboost_accounts
 * وboost_transactions وboost_events وboost_notifications
 * وboost_reports وboost_referral_codes وboost_referral_claims.
 * الحماية بقواعد firestore.rules في جذر المشروع.
 */
class FirebaseRepository(context: Context) : BoostRepository {
    override val isDemo = false
    private val prefs: SharedPreferences =
        context.getSharedPreferences("boost_session", Context.MODE_PRIVATE)

    override var uid: String
        get() = prefs.getString("uid", "") ?: ""
        private set(value) = prefs.edit().putString("uid", value).apply()
    override var email: String
        get() = prefs.getString("email", "") ?: ""
        private set(value) = prefs.edit().putString("email", value).apply()
    override val isSignedIn: Boolean get() = uid.isNotBlank()

    private var idToken: String
        get() = prefs.getString("idToken", "") ?: ""
        set(value) = prefs.edit().putString("idToken", value).apply()
    private var refreshToken: String
        get() = prefs.getString("refreshToken", "") ?: ""
        set(value) = prefs.edit().putString("refreshToken", value).apply()
    private var tokenExpiresAt: Long
        get() = prefs.getLong("tokenExpiresAt", 0L)
        set(value) = prefs.edit().putLong("tokenExpiresAt", value).apply()

    // ---------- المصادقة ----------

    override fun signUp(name: String, email: String, password: String) {
        authRequest("signUp", email, password)
        ensureUserDocument(name)
    }

    override fun signIn(email: String, password: String) {
        authRequest("signInWithPassword", email, password)
        ensureUserDocument("")
    }

    /**
     * تبادل رمز مزود خارجي (قوقل: id_token، فيسبوك: access_token)
     * بجلسة Firebase. الحصول على الرمز نفسه يحتاج إعدادات OAuth
     * الموثقة في FirebaseConfig، فلا يُدّعى عمله قبل توفرها.
     */
    override fun signInWithProvider(providerId: String, providerToken: String) {
        val postBody = when (providerId) {
            "google.com" -> "id_token=${enc(providerToken)}&providerId=google.com"
            "facebook.com" -> "access_token=${enc(providerToken)}&providerId=facebook.com"
            else -> throw FirebaseException("مزود دخول غير معروف.")
        }
        val url = "https://identitytoolkit.googleapis.com/v1/accounts:signInWithIdp" +
            "?key=${enc(FirebaseConfig.WEB_API_KEY)}"
        val body = JSONObject()
            .put("postBody", postBody)
            .put("requestUri", "http://localhost")
            .put("returnIdpCredential", true)
            .put("returnSecureToken", true)
        val response = postJson(url, body, null)
        storeSession(response)
        email = response.optString("email", email)
        // اسم وصورة مزود دخول هذا الحساب نفسه فقط، لا أي جلسة سابقة.
        ensureUserDocument(
            response.optString("displayName"),
            response.optString("photoUrl")
        )
    }

    override fun signOut() = prefs.edit().clear().apply()

    /**
     * حذف حساب المستخدم نهائيًا (شرط Google Play عند إنشاء الحسابات):
     * حساباته الاجتماعية المدرجة وإشعاراته ومعاملاته وأحداثه وكود
     * دعوته ومستند ملفه، ثم حساب Firebase Auth نفسه. تتطلب قواعد
     * Firestore المنشورة السماح للمالك بحذف مستنداته (firestore.rules).
     */
    override fun deleteMyAccount() {
        ensureFreshToken()
        val myUid = uid
        fun deleteOwned(collection: String, field: String) {
            queryByField(collection, field, myUid).forEach { (id, _) ->
                runCatching {
                    requestRaw("DELETE", "${documentsBase()}/$collection/${enc(id)}", "", idToken)
                }
            }
        }
        deleteOwned("boost_accounts", "ownerId")
        deleteOwned("boost_notifications", "ownerId")
        deleteOwned("boost_transactions", "ownerId")
        deleteOwned("boost_events", "ownerId")
        deleteOwned("boost_referral_codes", "uid")
        runCatching {
            requestRaw("DELETE", "${documentsBase()}/boost_users/${enc(myUid)}", "", idToken)
        }
        val url = "https://identitytoolkit.googleapis.com/v1/accounts:delete" +
            "?key=${enc(FirebaseConfig.WEB_API_KEY)}"
        postJson(url, JSONObject().put("idToken", idToken), null)
        prefs.edit().clear().apply()
    }

    private fun authRequest(action: String, email: String, password: String) {
        val url = "https://identitytoolkit.googleapis.com/v1/accounts:$action" +
            "?key=${enc(FirebaseConfig.WEB_API_KEY)}"
        val body = JSONObject()
            .put("email", email.trim())
            .put("password", password)
            .put("returnSecureToken", true)
        val response = postJson(url, body, null)
        this.email = email.trim()
        storeSession(response)
    }

    private fun storeSession(response: JSONObject) {
        uid = response.optString("localId")
        idToken = response.optString("idToken")
        refreshToken = response.optString("refreshToken")
        val expiresIn = response.optString("expiresIn").toLongOrNull() ?: 3600L
        tokenExpiresAt = System.currentTimeMillis() + expiresIn * 1000L
        if (uid.isBlank() || idToken.isBlank()) {
            throw FirebaseException("تعذر إتمام تسجيل الدخول، حاول مرة أخرى.")
        }
    }

    private fun ensureFreshToken() {
        if (uid.isBlank() || refreshToken.isBlank()) {
            throw FirebaseException("سجّل الدخول أولًا.")
        }
        if (System.currentTimeMillis() < tokenExpiresAt - 60_000L) return
        val url = "https://securetoken.googleapis.com/v1/token" +
            "?key=${enc(FirebaseConfig.WEB_API_KEY)}"
        val body = JSONObject()
            .put("grant_type", "refresh_token")
            .put("refresh_token", refreshToken)
        val response = postJson(url, body, null)
        idToken = response.optString("id_token")
        refreshToken = response.optString("refresh_token", refreshToken)
        val expiresIn = response.optString("expires_in").toLongOrNull() ?: 3600L
        tokenExpiresAt = System.currentTimeMillis() + expiresIn * 1000L
        if (idToken.isBlank()) throw FirebaseException("انتهت الجلسة، سجّل الدخول من جديد.")
    }

    private fun ensureUserDocument(name: String, photo: String = "") {
        ensureFreshToken()
        val existing = getDocumentOrNull("boost_users", uid)
        if (existing != null) {
            // ملف محفوظ لا يُكتب فوقه؛ يُملأ الفراغ فقط من مزود الدخول.
            val fill = mutableMapOf<String, Any>()
            if (existing.optString("name").isBlank() && name.isNotBlank()) {
                fill["name"] = name.trim()
            }
            if (existing.optString("photo").isBlank() && photo.isNotBlank()) {
                fill["photo"] = photo
            }
            if (fill.isNotEmpty()) {
                fill["updatedAt"] = System.currentTimeMillis()
                patchDocument("boost_users", uid, fill)
            }
            return
        }
        val now = System.currentTimeMillis()
        val code = referralCodeFor(uid)
        createDocument("boost_users", uid, mapOf(
            "uid" to uid, "name" to name.trim(), "email" to email,
            "photo" to photo, "coins" to CoinRules.WELCOME_COINS,
            "role" to "user", "banned" to false,
            "profileComplete" to false, "profileRewardClaimed" to false,
            "lastDailyClaimAt" to 0L, "referralCode" to code,
            "invitedBy" to "", "createdAt" to now, "updatedAt" to now
        ))
        createDocument("boost_referral_codes", code, mapOf(
            "uid" to uid, "createdAt" to now
        ))
        addTx(CoinRules.WELCOME_COINS, "welcome", "عملات ترحيبية عند إنشاء الحساب", "")
        notifySelf("أهلًا بك في روّج حسابك", "حصلت على ${CoinRules.WELCOME_COINS} عملة ترحيبية لإبراز حسابك.")
    }

    // ---------- المستخدم والملف ----------

    override fun fetchMe(): BoostUser? {
        ensureFreshToken()
        // جلسة مستعادة أو دخول مزود لم يكتمل إنشاء ملفه: أنشئه الآن
        // مع العملات الترحيبية بدل عرض رصيد صفر.
        if (getDocumentOrNull("boost_users", uid) == null) {
            ensureUserDocument("")
        }
        val fields = getDocumentOrNull("boost_users", uid) ?: return null
        return userFromJson(fields.put("uid", uid))
    }

    override fun saveProfile(name: String, photo: String) {
        if (uid.isBlank()) throw FirebaseException("سجّل الدخول أولًا.")
        ensureFreshToken()
        val patch = mutableMapOf<String, Any>(
            "name" to name.trim(),
            "profileComplete" to name.isNotBlank(),
            "updatedAt" to System.currentTimeMillis()
        )
        if (photo.isNotBlank()) patch["photo"] = photo
        patchDocument("boost_users", uid, patch)
        val me = fetchMe() ?: return
        if (me.profileComplete && !me.profileRewardClaimed) {
            grantCoins(
                CoinRules.PROFILE_COMPLETE_COINS, "profile",
                "مكافأة إكمال الملف الشخصي",
                mapOf("profileRewardClaimed" to true)
            )
        }
    }

    // ---------- الحسابات والاكتشاف ----------

    override fun fetchAccounts(): List<SocialAccount> {
        ensureFreshToken()
        // قواعد Firestore ترفض سرد المجموعة دون تصفية (403)،
        // لذا استعلم بالمنشورة غير المحظورة وحساباتي ثم ادمج.
        val published = queryPublishedAccounts()
        val mine = queryByField("boost_accounts", "ownerId", uid)
        return (published + mine)
            .distinctBy { it.first }
            .map { (id, f) -> accountFromJson(f.put("id", id)) }
            .filter { it.username.isNotBlank() }
    }

    override fun fetchMyAccounts(): List<SocialAccount> {
        ensureFreshToken()
        return queryByField("boost_accounts", "ownerId", uid)
            .map { (id, f) -> accountFromJson(f.put("id", id)) }
            .filter { it.username.isNotBlank() }
    }

    private fun queryPublishedAccounts(): List<Pair<String, JSONObject>> {
        fun boolFilter(field: String, value: Boolean) = JSONObject().put(
            "fieldFilter", JSONObject()
                .put("field", JSONObject().put("fieldPath", field))
                .put("op", "EQUAL")
                .put("value", JSONObject().put("booleanValue", value))
        )
        val structured = JSONObject()
            .put("from", JSONArray().put(JSONObject().put("collectionId", "boost_accounts")))
            .put(
                "where", JSONObject().put(
                    "compositeFilter", JSONObject()
                        .put("op", "AND")
                        .put(
                            "filters", JSONArray()
                                .put(boolFilter("published", true))
                                .put(boolFilter("banned", false))
                        )
                )
            )
            .put("limit", 300)
        val body = JSONObject().put("structuredQuery", structured)
        val raw = requestRaw("POST", "${documentsBase()}:runQuery", body.toString(), idToken)
        val rows = JSONArray(raw)
        val result = mutableListOf<Pair<String, JSONObject>>()
        for (i in 0 until rows.length()) {
            val doc = rows.getJSONObject(i).optJSONObject("document") ?: continue
            result.add(
                docIdFromName(doc.optString("name")) to
                    decodeFields(doc.optJSONObject("fields") ?: JSONObject())
            )
        }
        return result
    }

    override fun saveAccount(account: SocialAccount): String {
        ensureFreshToken()
        val now = System.currentTimeMillis()
        val me = fetchMe()
        val toSave = account.copy(
            ownerId = uid,
            ownerName = me?.name ?: "",
            ownerPhoto = me?.photo ?: "",
            updatedAt = now,
            createdAt = if (account.createdAt == 0L) now else account.createdAt
        )
        val fields = accountFields(toSave)
        return if (account.id.isBlank()) {
            if (fetchMyAccounts().size >= CoinRules.MAX_ACCOUNTS_PER_USER) {
                throw FirebaseException("بلغت حد الحسابات المسموح (${CoinRules.MAX_ACCOUNTS_PER_USER}).")
            }
            createDocument("boost_accounts", null, fields)
        } else {
            patchDocument("boost_accounts", account.id, fields)
            account.id
        }
    }

    override fun deleteAccount(accountId: String) {
        ensureFreshToken()
        requestRaw("DELETE", "${documentsBase()}/boost_accounts/${enc(accountId)}", "", idToken)
    }

    override fun recordVisit(account: SocialAccount) = recordEvent(account, "visit", "visits")
    override fun recordClick(account: SocialAccount) = recordEvent(account, "click", "clicks")

    private fun recordEvent(account: SocialAccount, type: String, counterField: String) {
        if (account.ownerId == uid) return
        ensureFreshToken()
        val current = getDocumentOrNull("boost_accounts", account.id) ?: return
        patchDocument("boost_accounts", account.id, mapOf(
            counterField to current.optLong(counterField, 0) + 1,
            "updatedAt" to System.currentTimeMillis()
        ))
        createDocument("boost_events", null, mapOf(
            "ownerId" to account.ownerId, "accountId" to account.id,
            "type" to type, "visitorId" to uid,
            "createdAt" to System.currentTimeMillis()
        ))
    }

    // ---------- العملات والإبراز ----------

    private fun addTx(amount: Long, type: String, note: String, accountId: String) {
        createDocument("boost_transactions", null, mapOf(
            "ownerId" to uid, "type" to type, "amount" to amount,
            "note" to note, "accountId" to accountId,
            "createdAt" to System.currentTimeMillis()
        ))
    }

    override fun fetchTransactions(): List<CoinTransaction> {
        ensureFreshToken()
        return queryByField("boost_transactions", "ownerId", uid)
            .map { (id, f) -> txFromJson(f.put("id", id)) }
            .sortedByDescending { it.createdAt }
    }

    override fun fetchMyEvents(): List<AccountEvent> {
        ensureFreshToken()
        return queryByField("boost_events", "ownerId", uid)
            .map { (id, f) -> eventFromJson(f.put("id", id)) }
            .sortedByDescending { it.createdAt }
    }

    override fun grantCoins(
        amount: Long, type: String, note: String, userPatch: Map<String, Any>
    ): Long {
        ensureFreshToken()
        val me = fetchMe() ?: throw FirebaseException("سجّل الدخول أولًا.")
        val balance = me.coins + amount
        val patch = userPatch.toMutableMap()
        patch["coins"] = balance
        patch["updatedAt"] = System.currentTimeMillis()
        patchDocument("boost_users", uid, patch)
        addTx(amount, type, note, "")
        notifySelf("عملات جديدة", "$note: +$amount عملة. رصيدك الآن $balance.")
        return balance
    }

    override fun spendOnBoost(account: SocialAccount, pkg: BoostPackage): SocialAccount {
        ensureFreshToken()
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
        patchDocument("boost_users", uid, mapOf(
            "coins" to me.coins - pkg.coins, "updatedAt" to now
        ))
        patchDocument("boost_accounts", account.id, mapOf(
            "boostStartedAt" to updated.boostStartedAt,
            "boostUntil" to updated.boostUntil,
            "updatedAt" to now
        ))
        addTx(-pkg.coins, "boost", "إبراز @${account.username} لمدة ${pkg.label}", account.id)
        notifySelf("بدأ إبراز حسابك", "حساب @${account.username} مبرز الآن لمدة ${pkg.label}.")
        return updated
    }

    // ---------- الإشعارات والإبلاغ والإدارة ----------

    override fun fetchNotifications(): List<AppNotification> {
        ensureFreshToken()
        return queryByField("boost_notifications", "ownerId", uid)
            .map { (id, f) -> notifFromJson(f.put("id", id)) }
            .sortedByDescending { it.createdAt }
    }

    override fun markNotificationRead(notificationId: String) {
        ensureFreshToken()
        patchDocument("boost_notifications", notificationId, mapOf("read" to true))
    }

    override fun notifySelf(title: String, body: String) {
        if (uid.isBlank()) return
        ensureFreshToken()
        createDocument("boost_notifications", null, mapOf(
            "ownerId" to uid, "title" to title, "body" to body,
            "read" to false, "createdAt" to System.currentTimeMillis()
        ))
    }

    override fun reportAccount(account: SocialAccount, reason: String) {
        ensureFreshToken()
        createDocument("boost_reports", null, mapOf(
            "reporterId" to uid, "accountId" to account.id,
            "reason" to reason, "status" to "open",
            "createdAt" to System.currentTimeMillis()
        ))
        val current = getDocumentOrNull("boost_accounts", account.id)
        if (current != null) {
            patchDocument("boost_accounts", account.id, mapOf(
                "reportCount" to current.optLong("reportCount", 0) + 1,
                "updatedAt" to System.currentTimeMillis()
            ))
        }
    }

    override fun fetchReports(): List<AccountReport> {
        ensureFreshToken()
        return listCollection("boost_reports")
            .map { (id, f) -> reportFromJson(f.put("id", id)) }
            .sortedByDescending { it.createdAt }
    }

    override fun setAccountBanned(accountId: String, banned: Boolean) {
        ensureFreshToken()
        patchDocument("boost_accounts", accountId, mapOf(
            "banned" to banned, "updatedAt" to System.currentTimeMillis()
        ))
    }

    override fun setReportStatus(reportId: String, status: String) {
        ensureFreshToken()
        patchDocument("boost_reports", reportId, mapOf("status" to status))
    }

    // ---------- الدعوات ----------

    override fun applyReferralCode(code: String) {
        ensureFreshToken()
        val me = fetchMe() ?: throw FirebaseException("سجّل الدخول أولًا.")
        if (me.invitedBy.isNotBlank()) throw FirebaseException("استعملت كود دعوة من قبل.")
        val clean = code.trim().uppercase()
        if (clean == me.referralCode) throw FirebaseException("لا تستطيع استعمال كود دعوتك نفسه.")
        val codeDoc = getDocumentOrNull("boost_referral_codes", clean)
            ?: throw FirebaseException("كود الدعوة غير موجود.")
        val inviterUid = codeDoc.optString("uid")
        if (inviterUid.isBlank() || inviterUid == uid) {
            throw FirebaseException("كود الدعوة غير صالح.")
        }
        patchDocument("boost_users", uid, mapOf(
            "invitedBy" to inviterUid, "updatedAt" to System.currentTimeMillis()
        ))
        createDocument("boost_referral_claims", null, mapOf(
            "inviterUid" to inviterUid, "inviteeUid" to uid,
            "claimed" to false, "createdAt" to System.currentTimeMillis()
        ))
        grantCoins(CoinRules.REFERRAL_COINS, "referral", "مكافأة الانضمام بدعوة صديق")
    }

    override fun claimReferralRewards(): Int {
        ensureFreshToken()
        val claims = queryByField("boost_referral_claims", "inviterUid", uid)
            .filter { (_, f) -> !f.optBoolean("claimed", false) }.take(3)
        claims.forEach { (id, _) ->
            patchDocument("boost_referral_claims", id, mapOf("claimed" to true))
        }
        if (claims.isNotEmpty()) {
            grantCoins(
                CoinRules.REFERRAL_COINS * claims.size, "referral",
                "مكافأة دعوة ${claims.size} صديق إلى التطبيق"
            )
        }
        return claims.size
    }

    // ---------- تحويل الحقول ----------

    private fun accountFields(a: SocialAccount): Map<String, Any> = mapOf(
        "ownerId" to a.ownerId, "ownerName" to a.ownerName,
        "ownerPhoto" to a.ownerPhoto, "platform" to a.platform,
        "username" to a.username, "displayName" to a.displayName,
        "category" to a.category, "description" to a.description,
        "url" to a.url, "clicks" to a.clicks, "visits" to a.visits,
        "boostStartedAt" to a.boostStartedAt, "boostUntil" to a.boostUntil,
        "published" to a.published, "banned" to a.banned,
        "reportCount" to a.reportCount,
        "createdAt" to a.createdAt, "updatedAt" to a.updatedAt
    )

    // ---------- Firestore REST ----------

    private fun documentsBase(): String =
        "https://firestore.googleapis.com/v1/projects/${FirebaseConfig.PROJECT_ID}" +
            "/databases/(default)/documents"

    private fun encodeFields(fields: Map<String, Any>): JSONObject {
        val out = JSONObject()
        for ((key, value) in fields) {
            val v = JSONObject()
            when (value) {
                is String -> v.put("stringValue", value)
                is Boolean -> v.put("booleanValue", value)
                is Int -> v.put("integerValue", value.toString())
                is Long -> v.put("integerValue", value.toString())
                is Double -> v.put("doubleValue", value)
                else -> v.put("stringValue", value.toString())
            }
            out.put(key, v)
        }
        return out
    }

    private fun decodeFields(fields: JSONObject): JSONObject {
        val out = JSONObject()
        val keys = fields.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val v = fields.optJSONObject(key) ?: continue
            when {
                v.has("stringValue") -> out.put(key, v.optString("stringValue"))
                v.has("booleanValue") -> out.put(key, v.optBoolean("booleanValue"))
                v.has("integerValue") ->
                    out.put(key, v.optString("integerValue").toLongOrNull() ?: 0L)
                v.has("doubleValue") -> out.put(key, v.optDouble("doubleValue"))
                v.has("timestampValue") -> out.put(key, v.optString("timestampValue"))
                else -> out.put(key, "")
            }
        }
        return out
    }

    private fun docIdFromName(name: String): String = name.substringAfterLast('/')

    private fun createDocument(
        collection: String, documentId: String?, fields: Map<String, Any>
    ): String {
        var url = "${documentsBase()}/$collection"
        if (!documentId.isNullOrBlank()) url += "?documentId=${enc(documentId)}"
        val body = JSONObject().put("fields", encodeFields(fields))
        val response = postJson(url, body, idToken)
        return docIdFromName(response.optString("name"))
    }

    private fun patchDocument(collection: String, id: String, fields: Map<String, Any>) {
        val mask = fields.keys.joinToString("&") { "updateMask.fieldPaths=${enc(it)}" }
        val url = "${documentsBase()}/$collection/${enc(id)}?$mask"
        val body = JSONObject().put("fields", encodeFields(fields))
        val raw = requestRaw("PATCH", url, body.toString(), idToken)
        if (raw.isBlank()) throw FirebaseException("تعذر إتمام العملية، حاول لاحقًا.")
        JSONObject(raw)
    }

    private fun getDocumentOrNull(collection: String, id: String): JSONObject? {
        val url = "${documentsBase()}/$collection/${enc(id)}"
        return try {
            val raw = requestRaw("GET", url, "", idToken)
            val doc = JSONObject(raw)
            decodeFields(doc.optJSONObject("fields") ?: JSONObject())
        } catch (e: FirebaseException) {
            if (e.message?.contains("غير موجود") == true) null else throw e
        }
    }

    private fun listCollection(collection: String): List<Pair<String, JSONObject>> {
        val url = "${documentsBase()}/$collection?pageSize=300"
        val raw = requestRaw("GET", url, "", idToken)
        val docs = JSONObject(raw).optJSONArray("documents") ?: JSONArray()
        return (0 until docs.length()).map { i ->
            val doc = docs.getJSONObject(i)
            docIdFromName(doc.optString("name")) to
                decodeFields(doc.optJSONObject("fields") ?: JSONObject())
        }
    }

    private fun queryByField(
        collection: String, field: String, value: String
    ): List<Pair<String, JSONObject>> {
        val structured = JSONObject()
            .put("from", JSONArray().put(JSONObject().put("collectionId", collection)))
            .put(
                "where", JSONObject().put(
                    "fieldFilter", JSONObject()
                        .put("field", JSONObject().put("fieldPath", field))
                        .put("op", "EQUAL")
                        .put("value", JSONObject().put("stringValue", value))
                )
            )
            .put("limit", 300)
        val body = JSONObject().put("structuredQuery", structured)
        val raw = requestRaw("POST", "${documentsBase()}:runQuery", body.toString(), idToken)
        val rows = JSONArray(raw)
        val result = mutableListOf<Pair<String, JSONObject>>()
        for (i in 0 until rows.length()) {
            val doc = rows.getJSONObject(i).optJSONObject("document") ?: continue
            result.add(
                docIdFromName(doc.optString("name")) to
                    decodeFields(doc.optJSONObject("fields") ?: JSONObject())
            )
        }
        return result
    }

    // ---------- HTTP ----------

    private fun enc(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name())

    private fun postJson(url: String, body: JSONObject, token: String?): JSONObject {
        val raw = requestRaw("POST", url, body.toString(), token)
        return try {
            JSONObject(raw)
        } catch (e: Exception) {
            throw FirebaseException("تعذر إتمام العملية، حاول لاحقًا.")
        }
    }

    private fun requestRaw(
        method: String, url: String, body: String, token: String?
    ): String {
        if (!FirebaseConfig.isEmbedded) {
            throw FirebaseException("الخادم يُجهَّز الآن، حاول بعد قليل.")
        }
        val connection = URL(url).openConnection() as HttpURLConnection
        try {
            connection.requestMethod = method
            connection.connectTimeout = 20_000
            connection.readTimeout = 20_000
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            if (!token.isNullOrBlank()) {
                connection.setRequestProperty("Authorization", "Bearer $token")
            }
            if (body.isNotEmpty()) {
                connection.doOutput = true
                OutputStreamWriter(connection.outputStream, StandardCharsets.UTF_8).use {
                    it.write(body)
                }
            }
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream
            else connection.errorStream
            val text = stream?.let {
                BufferedReader(InputStreamReader(it, StandardCharsets.UTF_8))
                    .use { reader -> reader.readText() }
            } ?: ""
            if (code !in 200..299) throw FirebaseException(friendlyError(code, text))
            return text
        } catch (e: FirebaseException) {
            throw e
        } catch (e: Exception) {
            throw FirebaseException("تعذر الاتصال بالخادم، تحقق من الإنترنت وحاول مرة أخرى.")
        } finally {
            connection.disconnect()
        }
    }

    private fun friendlyError(code: Int, body: String): String {
        val message = try {
            JSONObject(body).optJSONObject("error")?.optString("message") ?: ""
        } catch (e: Exception) {
            ""
        }
        return when {
            message.contains("EMAIL_EXISTS") -> "هذا البريد مسجل من قبل، سجّل الدخول."
            message.contains("INVALID_LOGIN_CREDENTIALS") ||
                message.contains("INVALID_PASSWORD") ||
                message.contains("EMAIL_NOT_FOUND") ->
                "البريد أو كلمة المرور غير صحيحة."
            message.contains("WEAK_PASSWORD") ->
                "كلمة المرور قصيرة، اجعلها 6 أحرف على الأقل."
            message.contains("INVALID_EMAIL") -> "صيغة البريد الإلكتروني غير صحيحة."
            code == 404 -> "المطلوب غير موجود."
            code == 403 -> "رفض الخادم هذه العملية: تحقق أنك مسجل الدخول وأن البيانات مكتملة، ثم حاول مرة أخرى. إن تكرر الرفض سجّل الخروج وادخل من جديد."
            code == 409 -> "هذا العنصر موجود من قبل."
            else -> "تعذر إتمام العملية، حاول لاحقًا."
        }
    }
}
