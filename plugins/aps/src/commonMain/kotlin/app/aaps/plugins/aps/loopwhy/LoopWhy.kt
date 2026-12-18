package app.aaps.plugins.aps.loopwhy

import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.round

/**
 * Loop Why (personal build): turns the latest loop decision into one plain-language sentence.
 *
 * Display only. It reads the result the loop already produced and returns text. It never changes the
 * result, the pump or any setting. It is fixed rules with no AI and no network, so it works the same
 * offline. Deleting this package and the "Why" section in OpenAPSViewModel gives stock AAPS.
 *
 * Numbers are mg/dL, as RT carries them. Values missing from [LoopWhyInput] are filled from the
 * reason text the algorithm wrote, which follows the oref1 wording in DetermineBasalSMB.
 */
data class LoopWhyInput(
    val reason: String,
    val bg: Double? = null,
    val delta: Double? = null,
    val iob: Double? = null,
    val cob: Double? = null,
    val eventualBG: Double? = null,
    val target: Double? = null,
    val smb: Double? = null,
    val rate: Double? = null,
    val duration: Int? = null,
    val scheduledBasal: Double? = null,
    val sensitivityRatio: Double? = null,
    val insulinReq: Double? = null,
    /** Minutes since the last manual (non-SMB) bolus, when the loop knows it. */
    val minutesSinceBolus: Int? = null
)

data class LoopWhyResult(
    val kind: Kind,
    val text: String,
    /** False when the numbers alone don't fully explain the move and the text says "most likely". */
    val sure: Boolean
) {

    enum class Kind { SMB, ZERO, LOW, HIGH, BASAL, TEMP, CANCEL, NONE, NOT_RUN }
}

/** The parts of an oref1 reason string that the wording uses. Unknown text is ignored. */
data class ParsedReason(
    val cob: Double? = null,
    val target: Double? = null,
    val minPredBG: Double? = null,
    val minGuardBG: Double? = null,
    val eventualBG: Double? = null,
    val insulinReq: Double? = null,
    val smb: Double? = null,
    val guardBelow: Pair<Double, Double>? = null,
    val bgBelow: Pair<Double, Double>? = null,
    val risingFasterThanExpected: Boolean = false,
    val fallingFasterThanExpected: Boolean = false,
    val inRange: Boolean = false,
    val keepTemp: Boolean = false,
    val setTempMinutes: Int? = null,
    val setTempZero: Boolean = false,
    val setTempRate: Double? = null,
    val setsScheduledBasal: Boolean = false,
    val waitingToSmb: Boolean = false,
    val hitMaxIob: Boolean = false,
    val smbCapped: Boolean = false,
    val smbDisabled: Boolean = false,
    val notRun: String? = null
)

object LoopWhy {

    private const val NUM = """(-?\d+(?:\.\d+)?)"""

    fun parse(reason: String): ParsedReason {
        val r = reason
        fun grab(re: String): Double? = Regex(re, RegexOption.IGNORE_CASE).find(r)?.groupValues?.get(1)?.toDoubleOrNull()

        val guard = Regex("""minGuardBG\s*$NUM\s*<\s*$NUM""", RegexOption.IGNORE_CASE).find(r)
        val bgBelow = Regex("""\bBG\s*$NUM\s*<\s*$NUM""").findAll(r).firstOrNull { m ->
            val before = r.substring(maxOf(0, m.range.first - 12), m.range.first)
            !Regex("minGuard|Eventual|naive", RegexOption.IGNORE_CASE).containsMatchIn(before)
        }
        val setTemp = Regex("""setting\s*(\d+)\s*m(?:in)?\s*(zero|low|high)?\s*temp(?:\s*of\s*$NUM\s*U/h)?""", RegexOption.IGNORE_CASE).find(r)
        val notRun = Regex("""(Aborting run[^.]*|CGM is calibrating[^.]*|BG data is too old[^.]*|CGM data is unchanged[^.]*)""", RegexOption.IGNORE_CASE)
            .find(r)?.value?.trim()

        return ParsedReason(
            cob = grab("""COB:\s*$NUM"""),
            target = grab("""Target:\s*$NUM"""),
            minPredBG = grab("""minPredBG:?\s*$NUM"""),
            minGuardBG = grab("""minGuardBG:?\s*$NUM"""),
            eventualBG = grab("""Eventual BG:?\s*$NUM"""),
            insulinReq = grab("""insulinReq:?\s*$NUM"""),
            smb = grab("""Microbolusing\s*$NUM\s*U"""),
            guardBelow = guard?.let { it.groupValues[1].toDouble() to it.groupValues[2].toDouble() },
            bgBelow = bgBelow?.let { it.groupValues[1].toDouble() to it.groupValues[2].toDouble() },
            risingFasterThanExpected = Regex("""Delta\s*-?[\d.]+\s*>\s*(Exp\.?\s*Delta|expectedDelta)""", RegexOption.IGNORE_CASE).containsMatchIn(r),
            fallingFasterThanExpected = Regex("""Min\.?\s*Delta\s*-?[\d.]+\s*<\s*Exp""", RegexOption.IGNORE_CASE).containsMatchIn(r),
            inRange = Regex("in range", RegexOption.IGNORE_CASE).containsMatchIn(r),
            keepTemp = Regex("""temp\s*-?[\d.]+\s*(>~|<~|~<|~)\s*req""", RegexOption.IGNORE_CASE).containsMatchIn(r) ||
                Regex("no temp required", RegexOption.IGNORE_CASE).containsMatchIn(r),
            setTempMinutes = setTemp?.groupValues?.get(1)?.toIntOrNull(),
            setTempZero = setTemp?.groupValues?.get(2).equals("zero", ignoreCase = true),
            setTempRate = setTemp?.groupValues?.get(3)?.toDoubleOrNull(),
            setsScheduledBasal = Regex("setting current basal|neutral temp", RegexOption.IGNORE_CASE).containsMatchIn(r),
            waitingToSmb = Regex("Waiting.*to microbolus", RegexOption.IGNORE_CASE).containsMatchIn(r),
            hitMaxIob = Regex("""IOB\s*-?[\d.]+\s*>\s*max_?iob|max_?iob\s*reached""", RegexOption.IGNORE_CASE).containsMatchIn(r),
            smbCapped = Regex("maxBolus|max SMB|maxSMBBasalMinutes|maxUAMSMBBasalMinutes", RegexOption.IGNORE_CASE).containsMatchIn(r),
            smbDisabled = Regex("SMB disabled|disabling SMB", RegexOption.IGNORE_CASE).containsMatchIn(r),
            notRun = notRun
        )
    }

    fun explain(input: LoopWhyInput): LoopWhyResult {
        val p = parse(input.reason)
        val cob = input.cob ?: p.cob
        val eventual = input.eventualBG ?: p.eventualBG
        val target = input.target ?: p.target
        val insulinReq = input.insulinReq ?: p.insulinReq
        val smb = input.smb ?: p.smb
        var rate = input.rate
        var duration = input.duration
        if (rate == null && p.setTempMinutes != null) {
            rate = if (p.setTempZero) 0.0 else p.setTempRate
            duration = p.setTempMinutes
        }
        val d = input.copy(cob = cob, eventualBG = eventual, target = target, insulinReq = insulinReq, smb = smb, rate = rate, duration = duration)

        if (p.notRun != null && smb == null && rate == null)
            return LoopWhyResult(LoopWhyResult.Kind.NOT_RUN, "The loop didn't make a normal decision this time: ${p.notRun}.", true)

        val kind = kindOf(d)
        val tgt = if (target != null) "your ${fmt(target)} target" else "target"
        val lowest = p.minGuardBG ?: p.minPredBG
        val forMin = if (duration != null && duration > 0) " for $duration min" else ""
        val hasReason = input.reason.isNotBlank()
        var sure = true
        val text = StringBuilder()

        val guard = p.guardBelow
        val bgLow = p.bgBelow
        when {
            guard != null || bgLow != null -> {
                text.append("Stopped basal$forMin and paused microboluses: ")
                if (bgLow != null) text.append("glucose ${fmt(bgLow.first)} is under the safety floor of ${fmt(bgLow.second)}.")
                else text.append("its lowest prediction (${fmt(guard!!.first)}) is under the safety floor of ${fmt(guard.second)}.")
            }

            kind == LoopWhyResult.Kind.SMB -> {
                text.append("Gave ${fmt(smb, 2)} U: ${now(d)}")
                if (eventual != null && (cob ?: 0.0) >= 20 && eventual >= 250)
                    text.append(", and its end-point estimate is about ${fmt(eventual)} because it counts the ${fmt(cob)} g of carbs still to absorb")
                else if (eventual != null)
                    text.append(", ${end(eventual)}" + if (eventual > (target ?: 0.0)) ", above $tgt" else " vs $tgt")
                text.append(".")
                if (insulinReq != null && insulinReq > 0) text.append(" It worked out about ${fmt(insulinReq, 2)} U was needed and gave part of it now.")
                if (rate == 0.0) text.append(" Basal is paused alongside it.")
            }

            kind == LoopWhyResult.Kind.ZERO || kind == LoopWhyResult.Kind.LOW -> {
                val act = (if (kind == LoopWhyResult.Kind.ZERO) "Stopped basal" else "Cut basal to ${fmt(rate, 2)} U/h") + forMin
                when {
                    d.bg != null && d.bg < 80 ->
                        text.append("$act: glucose is low (${fmt(d.bg)}" + (d.delta?.let { ", ${signed(it)} in 5 min" } ?: "") + ").")

                    eventual != null && target != null && eventual < target -> {
                        text.append("$act: ${now(d)}, but ${end(eventual)}, under $tgt.")
                        val sinceBolus = d.minutesSinceBolus
                        if (eventual < 40 && sinceBolus != null && sinceBolus <= 30 && (cob ?: 0.0) < 10)
                            text.append(" You bolused $sinceBolus min ago and no carbs are entered yet, so it sees that insulin with nothing to cover it. This is the normal pre-bolus pause.")
                        else if (eventual < 40 && (d.delta ?: 0.0) > 3)
                            text.append(" The insulin already on board outweighs the rise it can see so far.")
                    }

                    d.delta != null && d.delta <= -6 -> text.append("$act: ${now(d)}.")
                    p.fallingFasterThanExpected -> text.append("$act: ${now(d)}, faster than your insulin explains.")
                    lowest != null && target != null && lowest < target ->
                        text.append("$act: its lowest prediction is ${fmt(lowest)}, under $tgt (${now(d)}).")

                    else -> {
                        sure = hasReason
                        text.append("$act: ${now(d)}" + (eventual?.let { ", ${end(it)}" } ?: "") + ".")
                        if (!hasReason) text.append(" That end point is still above $tgt, so the cut most likely offsets recent microboluses or a lower dip in its prediction curve.")
                    }
                }
            }

            kind == LoopWhyResult.Kind.HIGH -> {
                text.append("Raised basal to ${fmt(rate, 2)} U/h" + (d.scheduledBasal?.let { " (normally ${fmt(it, 2)})" } ?: "") + forMin + ": ${now(d)}")
                if (eventual != null) {
                    if ((cob ?: 0.0) >= 20 && eventual >= 250)
                        text.append(", and its end-point estimate is about ${fmt(eventual)} because it counts the ${fmt(cob)} g of carbs still to absorb")
                    else text.append(", ${end(eventual)}, above $tgt")
                }
                text.append(".")
            }

            kind == LoopWhyResult.Kind.BASAL || p.inRange || p.setsScheduledBasal -> {
                if (d.bg != null && d.bg < 80 && (d.delta ?: -1.0) >= 0)
                    text.append("Went back to about your normal basal: glucose is recovering from ${fmt(d.bg)}" + (eventual?.let { " and ${end(it)}" } ?: "") + ".")
                else {
                    text.append("Kept you near your normal basal: ${now(d)}" + (eventual?.let { ", ${end(it)}" } ?: "") + ", close enough to $tgt.")
                    if (p.fallingFasterThanExpected) text.append(" Glucose is dropping a little faster than expected, so it held off on extra insulin.")
                    if (p.risingFasterThanExpected) text.append(" Glucose is rising faster than expected, so it is watching before adding more.")
                }
            }

            kind == LoopWhyResult.Kind.TEMP ->
                text.append("Set a temp basal of ${fmt(rate, 2)} U/h$forMin: ${now(d)}" + (eventual?.let { ", ${end(it)} vs $tgt" } ?: "") + ".")

            kind == LoopWhyResult.Kind.CANCEL -> text.append("Ended the temp basal and went back to your normal rate.")
            p.keepTemp -> text.append("Left the current temp basal running; it already matches what is needed.")
            p.waitingToSmb -> text.append("Waited before the next microbolus; AAPS spaces them a few minutes apart.")
            else -> text.append("No change: ${now(d)}" + (eventual?.let { ", ${end(it)}" } ?: "") + ".")
        }

        val extras = buildList {
            d.iob?.let { add("IOB ${fmt(it, 1)} U") }
            if (cob != null && cob > 0) add("COB ${fmt(cob)} g")
            d.sensitivityRatio?.let {
                if (abs(it - 1) >= 0.05) add("autosens ${fmt(it, 2)}, treating you as " + if (it < 1) "more sensitive" else "more resistant")
            }
            if (p.hitMaxIob) add("max IOB limit reached")
            if (p.smbCapped) add("microbolus size limit applied")
            if (p.smbDisabled) add("microboluses off")
        }
        if (extras.isNotEmpty()) text.append(" [").append(extras.joinToString("; ")).append("]")
        return LoopWhyResult(kind, text.toString(), sure)
    }

    private fun kindOf(d: LoopWhyInput): LoopWhyResult.Kind {
        val rate = d.rate
        val basal = d.scheduledBasal
        return when {
            (d.smb ?: 0.0) > 0                 -> LoopWhyResult.Kind.SMB
            rate == null                       -> LoopWhyResult.Kind.NONE
            d.duration == 0                    -> LoopWhyResult.Kind.CANCEL
            rate == 0.0                        -> LoopWhyResult.Kind.ZERO
            basal == null || basal <= 0        -> LoopWhyResult.Kind.TEMP
            rate >= basal * 1.15               -> LoopWhyResult.Kind.HIGH
            rate <= basal * 0.85               -> LoopWhyResult.Kind.LOW
            else                               -> LoopWhyResult.Kind.BASAL
        }
    }

    private fun trend(delta: Double): String = when {
        delta >= 8  -> "rising fast"
        delta >= 3  -> "rising"
        delta > -3  -> "steady"
        delta > -8  -> "falling"
        else        -> "falling fast"
    }

    private fun now(d: LoopWhyInput): String {
        val s = StringBuilder("glucose ${fmt(d.bg)}")
        d.delta?.let { s.append(" and ${trend(it)} (${signed(it)} in 5 min)") }
        return s.toString()
    }

    private fun end(ev: Double): String =
        if (ev < 40) "heading well below 40 if nothing changed" else "heading toward about ${fmt(ev)}"

    private fun signed(v: Double): String = (if (v >= 0) "+" else "") + fmt(v)

    /** Rounds to [places] decimals and drops trailing zeros, without platform string formatting. */
    internal fun fmt(v: Double?, places: Int = 0): String {
        if (v == null || v.isNaN()) return "?"
        val f = 10.0.pow(places)
        val scaled = round(v * f).toLong()
        val neg = scaled < 0
        val a = abs(scaled)
        val whole = a / f.toLong()
        var frac = (a % f.toLong()).toString().padStart(places, '0').trimEnd('0')
        if (places == 0) frac = ""
        val body = if (frac.isEmpty()) whole.toString() else "$whole.$frac"
        return if (neg && body != "0") "-$body" else body
    }
}
