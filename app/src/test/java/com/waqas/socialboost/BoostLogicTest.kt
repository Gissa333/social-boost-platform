package com.waqas.socialboost

import com.waqas.socialboost.data.AccountEvent
import com.waqas.socialboost.data.AvatarLogic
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// © 2026 وقاص عباس جاويش التوم — جميع الحقوق محفوظة.

class BoostLogicTest {

    @Test
    fun usernameCleaningAndUrls() {
        assertEquals("waqas", UsernameRules.clean("@waqas"))
        assertEquals("waqas", UsernameRules.clean("https://www.tiktok.com/@waqas?lang=ar"))
        assertEquals("waqas", UsernameRules.clean("instagram.com/waqas/"))
        assertEquals(
            "https://www.tiktok.com/@waqas",
            UsernameRules.profileUrl(Platform.TIKTOK, "@waqas")
        )
        assertEquals(
            "https://www.instagram.com/waqas/",
            UsernameRules.profileUrl(Platform.INSTAGRAM, "waqas")
        )
        assertEquals(
            "https://www.facebook.com/waqas.page",
            UsernameRules.profileUrl(Platform.FACEBOOK, "waqas.page")
        )
    }

    @Test
    fun usernameValidationPerPlatform() {
        assertTrue(UsernameRules.isValid(Platform.TIKTOK, "waqas_7"))
        assertFalse(UsernameRules.isValid(Platform.TIKTOK, "w"))
        assertFalse(UsernameRules.isValid(Platform.TIKTOK, "waqas name"))
        assertTrue(UsernameRules.isValid(Platform.INSTAGRAM, "waqas.7"))
        assertFalse(UsernameRules.isValid(Platform.INSTAGRAM, ".waqas"))
        assertFalse(UsernameRules.isValid(Platform.INSTAGRAM, "waqas..7"))
        assertTrue(UsernameRules.isValid(Platform.FACEBOOK, "waqas.page"))
        assertFalse(UsernameRules.isValid(Platform.FACEBOOK, "waqas_page"))
        assertFalse(UsernameRules.isValid(Platform.FACEBOOK, "waq"))
    }

    @Test
    fun boostPackagesAndExtension() {
        val now = 1_700_000_000_000L
        val day = 86400000L
        assertEquals(now + day, CoinRules.boostEnd(0, 1, now))
        // الإبراز الفعال يمتد من نهايته لا من الآن.
        assertEquals(now + 8 * day, CoinRules.boostEnd(now + day, 7, now))
        assertTrue(CoinRules.canAfford(100, 50))
        assertFalse(CoinRules.canAfford(40, 50))
        assertEquals(4, CoinRules.PACKAGES.size)
        assertTrue(CoinRules.PACKAGES.all { it.coins > 0 && it.days > 0 })
    }

    @Test
    fun dailyClaimOncePerDay() {
        val now = System.currentTimeMillis()
        assertTrue(CoinRules.dailyClaimAvailable(0, now))
        assertFalse(CoinRules.dailyClaimAvailable(now, now))
        assertTrue(CoinRules.dailyClaimAvailable(now - 2 * 86400000L, now))
    }

    @Test
    fun discoveryBoostedFirstAndFilters() {
        val now = 1_700_000_000_000L
        val old = SocialAccount(
            id = "1", platform = "tiktok", username = "old",
            category = "تقنية", createdAt = now - 1000
        )
        val boosted = SocialAccount(
            id = "2", platform = "instagram", username = "star",
            category = "ترفيه", createdAt = now - 999999,
            boostUntil = now + 86400000L
        )
        val banned = SocialAccount(
            id = "3", platform = "tiktok", username = "bad",
            category = "ترفيه", createdAt = now, banned = true,
            boostUntil = now + 86400000L
        )
        val sorted = DiscoveryLogic.sortForDiscovery(listOf(old, boosted, banned), now)
        assertEquals(listOf("2", "1"), sorted.map { it.id })
        assertEquals(
            listOf("1"),
            DiscoveryLogic.filter(sorted, "tiktok", null, "").map { it.id }
        )
        assertEquals(
            listOf("2"),
            DiscoveryLogic.filter(sorted, null, "ترفيه", "star").map { it.id }
        )
        assertTrue(DiscoveryLogic.filter(sorted, null, null, "غير موجود").isEmpty())
    }

    @Test
    fun periodReportAggregates() {
        val now = System.currentTimeMillis()
        val events = listOf(
            AccountEvent(type = "click", createdAt = now),
            AccountEvent(type = "visit", createdAt = now),
            AccountEvent(type = "click", createdAt = now - 40L * 86400000L)
        )
        val txs = listOf(
            CoinTransaction(type = "boost", amount = -50, createdAt = now),
            CoinTransaction(type = "daily", amount = 20, createdAt = now),
            CoinTransaction(type = "welcome", amount = 100, createdAt = now - 40L * 86400000L)
        )
        val daily = ReportLogic.report(events, txs, now, monthly = false)
        assertEquals(1L, daily.clicks)
        assertEquals(1L, daily.visits)
        assertEquals(50L, daily.coinsSpent)
        assertEquals(20L, daily.coinsEarned)
        assertEquals(1L, daily.boosts)
    }

    @Test
    fun profileDraftNeverLeaksBetweenAccounts() {
        val first = ProfileDraftLogic.bind(
            ProfileDraft(), "uid-1", "الاسم الأول", "photo-1"
        )
        assertEquals("الاسم الأول", first.name)
        // خروج ودخول بحساب آخر: يظهر اسم وصورة الثاني فقط.
        val second = ProfileDraftLogic.bind(
            first, "uid-2", "الاسم الثاني", "photo-2"
        )
        assertEquals("uid-2", second.ownerUid)
        assertEquals("الاسم الثاني", second.name)
        assertEquals("photo-2", second.photo)
        // حساب بلا صورة محفوظة لا يرث صورة الأول.
        val bare = ProfileDraftLogic.bind(first, "uid-3", "ثالث", "")
        assertEquals("", bare.photo)
        // الحساب نفسه: تعديل غير محفوظ لا يُمسح عند إعادة التحميل.
        val editing = first.copy(name = "تعديل جارٍ")
        val rebound = ProfileDraftLogic.bind(
            editing, "uid-1", "الاسم الأول", "photo-1"
        )
        assertEquals("تعديل جارٍ", rebound.name)
        assertEquals(ProfileDraft(), ProfileDraftLogic.clear())
    }

    @Test
    fun coinCelebrationOnlyOnRealEarning() {
        val now = 1_700_000_000_000L
        // ترحيبية لحساب جديد لم يُحتفل به بعد.
        assertTrue(CoinCelebrationLogic.welcomeDue(now - 60_000, now, false))
        // لا تكرار عند إعادة فتح الشاشة.
        assertFalse(CoinCelebrationLogic.welcomeDue(now - 60_000, now, true))
        // حساب قديم لا احتفال ترحيبيًا له.
        assertFalse(CoinCelebrationLogic.welcomeDue(now - 86_400_000, now, false))
        // مكافأة إكمال الملف عند أول استلام فقط.
        assertTrue(CoinCelebrationLogic.profileRewardEarned(false, true))
        assertFalse(CoinCelebrationLogic.profileRewardEarned(true, true))
        assertFalse(CoinCelebrationLogic.profileRewardEarned(false, false))
    }

    @Test
    fun liveBalanceGiftCelebratedOnce() {
        // هدية أدمن أثناء فتح التطبيق: الزيادة كلها احتفال.
        assertEquals(250L, LiveBalanceLogic.externalGain(40, 290, 0))
        // الجلب التالي بالرصيد نفسه لا يكرر الاحتفال.
        assertEquals(0L, LiveBalanceLogic.externalGain(290, 290, 0))
        // أول جلب بعد الدخول أو تبديل الحساب لا احتفال فيه.
        assertEquals(0L, LiveBalanceLogic.externalGain(null, 290, 0))
        // نقصان الرصيد بإبراز لا احتفال فيه.
        assertEquals(0L, LiveBalanceLogic.externalGain(290, 240, 0))
        // كسب محلي معلّق يُخصم حتى لا يُحتفل به مرتين.
        assertEquals(0L, LiveBalanceLogic.externalGain(40, 60, 20))
        assertEquals(250L, LiveBalanceLogic.externalGain(40, 310, 20))
        // إيقاع الجلب قصير دون إفراط.
        assertTrue(LiveBalanceLogic.POLL_INTERVAL_MS in 3_000L..10_000L)
    }

    @Test
    fun avatarInitialsAndSquareCropKeepsFace() {
        assertEquals("TS", AvatarLogic.initials("Tasnim Soma"))
        assertEquals("و", AvatarLogic.initials("وقاص"))
        assertEquals("✦", AvatarLogic.initials("  "))
        // صورة طولية: القصّ مربع من قرب الأعلى حفظًا للرأس والوجه.
        val portrait = AvatarLogic.squareCrop(400, 800)
        assertEquals(0, portrait[0])
        assertEquals(72, portrait[1])
        assertEquals(400, portrait[2])
        // صورة عريضة: القصّ من المنتصف أفقيًا دون تمدد.
        val landscape = AvatarLogic.squareCrop(800, 400)
        assertEquals(200, landscape[0])
        assertEquals(0, landscape[1])
        assertEquals(400, landscape[2])
        // صورة مربعة تبقى كما هي.
        val square = AvatarLogic.squareCrop(400, 400)
        assertEquals(0, square[0])
        assertEquals(0, square[1])
        assertEquals(400, square[2])
    }

    @Test
    fun noRewardForFollowingInRules() {
        // العملات من مصادر مشروعة داخل التطبيق فقط.
        val sources = listOf(
            CoinRules.WELCOME_COINS, CoinRules.PROFILE_COMPLETE_COINS,
            CoinRules.DAILY_COINS, CoinRules.REFERRAL_COINS
        )
        assertTrue(sources.all { it in 1..100 })
    }
}
