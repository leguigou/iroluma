package com.iroluma.app

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.iroluma.core.data.*
import com.iroluma.core.data.ReferralResult.*
import kotlinx.coroutines.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.IOException
import kotlin.test.*

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class SiteReferralTest {
    private val app = ApplicationProvider.getApplicationContext<Context>()
    private val phone = "ab".repeat(16)
    private var time = 1_800_000_000_000L
    private var installed = time - 86_400_000
    private var answer: Pair<Int, String>? = null
    private val sent = mutableListOf<Pair<String, String>>()
    private val job = Job()
    private lateinit var unlock: SiteUnlockManager
    private fun manager(): SiteReferralManager {
        unlock = SiteUnlockManager(app, CoroutineScope(Dispatchers.Default + job), Dispatchers.Unconfined, { time }) { sent += "/apk/redeem" to it; answer ?: throw IOException("hors ligne") }
        return SiteReferralManager(app, unlock, phone, installed, Dispatchers.Unconfined, { time }) { p, j -> sent += p to j; answer ?: throw IOException("hors ligne") }
    }
    private fun counter(guests: Int = 0, months: Int = 0, until: Long = 0, blocked: Boolean = false) =
        200 to """{"invite":"Ab3_-Ab3_-xy","guests":$guests,"pending":1,"tiers":[[5,1],[10,6],[15,12]],"guestDays":7,"months":$months,"until":${until / 1000},"blocked":$blocked}"""
    @AfterTest fun stop() = job.cancel()

    @Test fun nothingLeavesThePhoneWithoutTakingPart() = runBlocking {
        val m = manager(); assertEquals(OK, m.sync()); m.confirm(); assertFalse(m.giftJustEnded()); assertTrue(sent.isEmpty())
        answer = 409 to ""; unlock.redeem("A".repeat(27)); assertFalse("phone" in sent.single().second)
    }

    @Test fun sponsorCountsAndIsRewarded() = runBlocking<Unit> {
        val m = manager()
        for ((a, r) in listOf(null to OFFLINE, (403 to "") to CLOSED, (429 to "") to LIMIT, (503 to "") to OFFLINE, (200 to "<html>") to OFFLINE)) { answer = a; assertEquals(r, m.start(), "$a"); assertNull(m.state.value.sponsor) }
        answer = counter(3); assertEquals(OK, m.start())
        val s = assertNotNull(m.state.value.sponsor); assertEquals(3, s.guests); assertEquals(ReferralTier(5, 1), s.next); assertEquals("Ab3_-Ab3_-xy", InviteCode.parse(s.link)); assertEquals(s.key, SponsorKey.parse(s.rescue))
        assertNull(unlock.until.value)
        val end = time + 30 * 86_400_000L
        answer = counter(5, 1, end); assertEquals(REWARD, m.sync()); assertEquals(end, unlock.until.value); assertEquals(OK, m.sync())
        // Hors ligne ou application relancée : le compteur et Premium restent là.
        answer = null; assertEquals(OFFLINE, m.sync())
        manager().let { assertEquals(5, it.state.value.sponsor?.guests); assertEquals(end, unlock.until.value) }
        assertTrue(sent.all { (p, j) -> p == "/apk/referral/open" && phone in j })
        // Le QR Code du site connaît désormais le téléphone, pour mettre les durées bout à bout.
        unlock.redeem("A".repeat(27)); assertTrue(phone in sent.last().second)
    }

    @Test fun blockedOrMovedLosesOnlyWhatReferralGave() = runBlocking<Unit> {
        val m = manager(); val code = time + 5 * 86_400_000L; val end = time + 30 * 86_400_000L
        answer = 200 to """{"until": ${code / 1000}}"""; unlock.redeem("A".repeat(27))
        answer = counter(5, 1, end); assertEquals(REWARD, m.start()); assertEquals(end, unlock.until.value); assertTrue("install" in sent.last().second)
        answer = counter(5, 1, 0, true); m.sync(); assertTrue(m.state.value.sponsor!!.blocked); assertEquals(code, unlock.until.value)
        answer = counter(5, 1, end); m.sync(); assertEquals(end, unlock.until.value)
        answer = 409 to ""; assertEquals(MOVED, m.sync()); assertNull(m.state.value.sponsor); assertEquals(code, unlock.until.value)
        sent.clear(); assertEquals(OK, m.sync()); assertTrue(sent.isEmpty())
    }

    @Test fun guestGetsTheGiftAtTheFifthTake() = runBlocking<Unit> {
        val m = manager(); val end = time + 7 * 86_400_000L
        for ((a, r) in listOf(null to OFFLINE, (404 to "") to UNKNOWN, (409 to "") to USED, (410 to "") to NOT_NEW, (429 to "") to LIMIT, (200 to "[]") to OFFLINE)) { answer = a; assertEquals(r, m.join("Ab3_-Ab3_-xy"), "$a"); assertFalse(m.state.value.joined) }
        m.take(); assertEquals(0, m.state.value.takes, "seules comptent les prises d'après l'invitation")
        answer = 200 to """{"until": 0, "valid": false}"""; assertEquals(OK, m.join("Ab3_-Ab3_-xy")); assertNull(unlock.until.value); assertFalse(m.giftJustEnded())
        sent.clear(); repeat(4) { m.take(); assertEquals(OK, m.confirm()) }; assertTrue(sent.isEmpty(), "le site n'apprend rien avant la cinquième")
        // Le compte survit à une fermeture de l'application.
        val n = manager(); assertEquals(4, n.state.value.takes); n.take()
        answer = null; assertEquals(OFFLINE, n.confirm()); answer = 200 to "<html>"; assertEquals(OFFLINE, n.confirm()); assertFalse(n.state.value.confirmed); n.take(); assertEquals(5, n.state.value.takes)
        answer = 200 to """{"until": ${end / 1000}, "valid": true}"""; assertEquals(REWARD, n.confirm()); assertTrue(n.state.value.confirmed); assertEquals(end, unlock.until.value)
        val s = sent.size; assertEquals(OK, n.confirm()); assertEquals(s, sent.size)
        assertFalse(n.giftJustEnded()); time = end + 1; unlock.refresh(); assertNull(unlock.until.value)
        assertTrue(n.giftJustEnded()); assertFalse(n.giftJustEnded()); assertFalse(manager().giftJustEnded())
    }

    @Test fun reinstalledGuestKeepsTheSameGift() = runBlocking<Unit> {
        val m = manager(); val end = time + 3 * 86_400_000L
        answer = 200 to """{"until": ${end / 1000}, "valid": true}"""; assertEquals(OK, m.join("Ab3_-Ab3_-xy")); assertTrue(m.state.value.confirmed); assertEquals(end, unlock.until.value)
    }

    @Test fun sponsorCannotJoin() = runBlocking<Unit> {
        val m = manager(); answer = counter(0, 0, 0); assertEquals(OK, m.start()); sent.clear()
        assertEquals(SPONSOR, m.join("Ab3_-Ab3_-xy")); assertTrue(sent.isEmpty()); assertFalse(m.state.value.joined)
    }

    @Test fun samePhoneFindsItsReferrals() = runBlocking<Unit> {
        val m = manager()
        for ((a, r) in listOf(null to OFFLINE, (404 to "") to NONE, (503 to "") to OFFLINE)) { answer = a; assertEquals(r, m.find()); assertNull(m.state.value.sponsor) }
        answer = counter(6, 1, time + 86_400_000); assertEquals(OK, m.find()); assertEquals(6, m.state.value.sponsor?.guests); assertEquals("/apk/referral/find", sent.last().first)
        answer = counter(7, 1, time + 86_400_000); assertEquals(FRIEND, m.sync()); assertEquals(OK, m.sync())
    }

    /** Même valeur que dans server/test_app.py : l'application et le site font le même calcul. */
    @Test fun followUpLinkIsNotTheRescueKey() {
        assertEquals("L6RzLrlgjRiSiL_WhI5_xzJAo1w", viewOf("K".repeat(27)))
        val s = Sponsorship("K".repeat(27), "Ab3_-Ab3_-xy", view = viewOf("K".repeat(27)))
        assertNull(SponsorKey.parse(s.page)); assertFalse(s.key in s.page); assertEquals(s.key, SponsorKey.parse(s.rescue))
    }

    @Test fun oldInstallationIsNotAGuest() = runBlocking {
        installed = time - 31 * 86_400_000L; answer = 200 to """{"until": 1900000000, "valid": false}"""
        assertEquals(NOT_NEW, manager().join("Ab3_-Ab3_-xy")); assertTrue(sent.isEmpty())
    }

    @Test fun rescueCodeBringsItBack() = runBlocking<Unit> {
        val m = manager(); val key = "Z".repeat(27)
        for ((a, r) in listOf(null to OFFLINE, (404 to "") to UNKNOWN, (409 to "") to BUSY, (429 to "") to TOO_SOON)) { answer = a; assertEquals(r, m.restore(key)) }
        answer = counter(6, 1, time + 86_400_000); assertEquals(OK, m.restore(key)); assertEquals(key, m.state.value.sponsor?.key); assertNotNull(unlock.until.value)
    }

    @Test fun codesAreNotMixedUp() {
        val all = listOf(UnlockCode.LINK + "A".repeat(27), InviteCode.LINK + "A".repeat(12), SponsorKey.LINK + "A".repeat(27), "iroluma://invite?" + "A".repeat(12), "iroluma://sponsor?" + "A".repeat(27))
        assertEquals(listOf(true, false, false, false, false), all.map { UnlockCode.parse(it) != null })
        assertEquals(listOf(false, true, false, true, false), all.map { InviteCode.parse(it) != null })
        assertEquals(listOf(false, false, true, false, true), all.map { SponsorKey.parse(it) != null })
        for (t in listOf("", InviteCode.LINK, InviteCode.LINK + "A".repeat(13), "https://example.com/i/#" + "A".repeat(12))) assertNull(InviteCode.parse(t))
    }
}
