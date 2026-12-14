package app.aaps.plugins.aps.loopwhy

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** Reason strings follow the wording DetermineBasalSMB writes; numbers are made up for the tests. */
class LoopWhyTest {

    private val smbReason = "COB: 25, Dev: 34, BGI: -3.2, ISF: 50, CR: 10, Target: 93, minPredBG 128, minGuardBG 121, IOBpredBG 140, " +
        "COBpredBG 190, UAMpredBG 152; Eventual BG 190 >= 93,  insulinReq 1.21; setting 30m low temp of 0.1U/h. Microbolusing 0.6U. "

    @Test
    fun `microbolus explains glucose, end point and insulin required`() {
        val r = LoopWhy.explain(
            LoopWhyInput(reason = smbReason, bg = 165.0, delta = 6.0, iob = 1.2, cob = 25.0, eventualBG = 190.0, target = 93.0, smb = 0.6,
                         rate = 0.1, duration = 30, scheduledBasal = 0.6, sensitivityRatio = 0.82, insulinReq = 1.21)
        )
        assertEquals(LoopWhyResult.Kind.SMB, r.kind)
        assertEquals(
            "Gave 0.6 U: glucose 165 and rising (+6 in 5 min), heading toward about 190, above your 93 target. " +
                "It worked out about 1.21 U was needed and gave part of it now. [IOB 1.2 U; COB 25 g; autosens 0.82, treating you as more sensitive]",
            r.text
        )
    }

    @Test
    fun `values missing from the input come from the reason text`() {
        val r = LoopWhy.explain(LoopWhyInput(reason = smbReason, bg = 165.0, delta = 6.0))
        assertEquals(LoopWhyResult.Kind.SMB, r.kind)
        assertTrue(r.text.startsWith("Gave 0.6 U: glucose 165"))
        assertTrue(r.text.contains("about 1.21 U"))
    }

    @Test
    fun `safety floor stop names the lowest prediction`() {
        val reason = "COB: 0, Dev: -20, BGI: -5, ISF: 45, CR: 10, Target: 93, minPredBG 52, minGuardBG 52, IOBpredBG 60; minGuardBG 52<67, setting 120m zero temp. "
        val r = LoopWhy.explain(LoopWhyInput(reason = reason, bg = 112.0, delta = -4.0, iob = 2.4, rate = 0.0, duration = 120, scheduledBasal = 0.6))
        assertEquals("Stopped basal for 120 min and paused microboluses: its lowest prediction (52) is under the safety floor of 67. [IOB 2.4 U]", r.text)
    }

    @Test
    fun `low glucose stop is explained as low`() {
        val r = LoopWhy.explain(
            LoopWhyInput(reason = "COB: 15, Target: 93; Eventual BG 75 < 93, setting 30m zero temp. ", bg = 57.0, delta = -4.0, iob = 0.6, cob = 15.0,
                         rate = 0.0, duration = 30, scheduledBasal = 0.6)
        )
        assertEquals(LoopWhyResult.Kind.ZERO, r.kind)
        assertEquals("Stopped basal for 30 min: glucose is low (57, -4 in 5 min). [IOB 0.6 U; COB 15 g]", r.text)
    }

    @Test
    fun `pre-bolus pause is called out`() {
        val r = LoopWhy.explain(
            LoopWhyInput(reason = "COB: 0, Target: 93; Eventual BG -23 < 93, naive_eventualBG < 40. , setting 60m zero temp. ", bg = 115.0, delta = 8.0,
                         iob = 3.0, cob = 0.0, eventualBG = -23.0, target = 93.0, rate = 0.0, duration = 63, scheduledBasal = 0.8, minutesSinceBolus = 2)
        )
        assertEquals(
            "Stopped basal for 63 min: glucose 115 and rising fast (+8 in 5 min), but heading well below 40 if nothing changed, under your 93 target. " +
                "You bolused 2 min ago and no carbs are entered yet, so it sees that insulin with nothing to cover it. This is the normal pre-bolus pause. [IOB 3 U]",
            r.text
        )
    }

    @Test
    fun `high temp shows the normal rate`() {
        val r = LoopWhy.explain(
            LoopWhyInput(reason = "COB: 0, Target: 93; Eventual BG 166 >= 93, insulinReq 0.3; temp 0.6 < 2.15U/hr. ", bg = 121.0, delta = 6.0, iob = 0.2,
                         eventualBG = 166.0, target = 93.0, rate = 2.15, duration = 10, scheduledBasal = 0.6)
        )
        assertEquals(LoopWhyResult.Kind.HIGH, r.kind)
        assertEquals(
            "Raised basal to 2.15 U/h (normally 0.6) for 10 min: glucose 121 and rising (+6 in 5 min), heading toward about 166, above your 93 target. [IOB 0.2 U]",
            r.text
        )
    }

    @Test
    fun `large carb estimate is explained by carbs still to absorb`() {
        val r = LoopWhy.explain(
            LoopWhyInput(reason = "COB: 64, Target: 93; Eventual BG 313 >= 93, insulinReq 1.1. Microbolusing 0.55U. ", bg = 100.0, delta = 7.0, iob = 2.9,
                         cob = 64.0, eventualBG = 313.0, target = 93.0, smb = 0.55)
        )
        assertTrue(r.text.contains("its end-point estimate is about 313 because it counts the 64 g of carbs still to absorb"))
    }

    @Test
    fun `near normal basal mentions a faster than expected drop`() {
        val reason = "COB: 0, Target: 93; Eventual BG 96 > 93 but Min. Delta -2.10 < Exp. Delta -1; setting current basal of 0.6 as temp. "
        val r = LoopWhy.explain(LoopWhyInput(reason = reason, bg = 101.0, delta = -1.0, iob = 0.3, eventualBG = 96.0, target = 93.0, rate = 0.6,
                                             duration = 30, scheduledBasal = 0.6))
        assertEquals(LoopWhyResult.Kind.BASAL, r.kind)
        assertTrue(r.text.startsWith("Kept you near your normal basal: glucose 101 and steady (-1 in 5 min), heading toward about 96, close enough to your 93 target."))
        assertTrue(r.text.contains("dropping a little faster than expected"))
    }

    @Test
    fun `no new command reads as leaving the temp running or waiting`() {
        assertEquals(
            "Left the current temp basal running; it already matches what is needed.",
            LoopWhy.explain(LoopWhyInput(reason = "Eventual BG 150 >= 93, temp 1.20 >~ req 1.2U/hr. ")).text
        )
        assertTrue(LoopWhy.explain(LoopWhyInput(reason = "insulinReq 0.4. Waiting 2m 30s to microbolus again.")).text.startsWith("Waited before the next microbolus"))
    }

    @Test
    fun `a skipped run says so`() {
        val r = LoopWhy.explain(LoopWhyInput(reason = "Error: CGM data is unchanged for the past ~45m"))
        assertEquals(LoopWhyResult.Kind.NOT_RUN, r.kind)
        assertTrue(r.text.contains("CGM data is unchanged"))
    }

    @Test
    fun `max IOB and disabled microboluses show as notes`() {
        val r = LoopWhy.explain(LoopWhyInput(reason = "maxDelta 25 > 20% of BG 120: SMB disabled; Eventual BG 200 >= 93, IOB 3.1 > max_iob 3, temp 0.5 ~ req 0.5U/hr. "))
        assertTrue(r.text.contains("max IOB limit reached"))
        assertTrue(r.text.contains("microboluses off"))
        assertFalse(LoopWhy.parse("max_iob 3, insulinReq 0.2").hitMaxIob)
    }

    @Test
    fun `numbers are rounded without trailing zeros`() {
        assertEquals("0.65", LoopWhy.fmt(0.65, 2))
        assertEquals("1", LoopWhy.fmt(1.0, 2))
        assertEquals("-0.2", LoopWhy.fmt(-0.2, 1))
        assertEquals("0", LoopWhy.fmt(-0.04, 1))
        assertEquals("313", LoopWhy.fmt(312.6))
        assertEquals("?", LoopWhy.fmt(null))
    }
}
