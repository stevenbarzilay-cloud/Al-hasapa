package app.couch.alhasapa.scoring

import java.time.LocalDate
import org.json.JSONObject

/**
 * How an evening's couch points stand against the evenings before it (2.3): what is said beside the number on the TV's home, and when a
 * result is celebrated. The hub counts the same (`standing` in its page); one list of cases holds both to it
 * (src/test/resources/standing_cases.json).
 *
 * "Ever" goes as far back as the log does: 400 days (see CouchState.prune).
 */
data class Standing(
    val points: Int,
    /** The most points of any evening before this one (0: none had any), and the last evening that had as many. */
    val best: Int,
    val bestDay: String?,
    val kind: Kind,
) {
    enum class Kind {
        /** No points yet, ever. */
        NONE,

        /** None yet this evening, and there is a record to go after. */
        WAIT,

        /** The first evening with points at all. */
        FIRST,

        /** On the way to the record. */
        CHASE,

        /** More than any evening of the last 30 days (of three at least), with the record still ahead. */
        MONTH,

        /** As many as the record. */
        TIE,

        /** More than ever. */
        RECORD,
    }

    /** How many more points it takes to break the record. */
    val toRecord: Int get() = best + 1 - points

    /** Whether the record was broken by what happened since [before], the same evening: it is announced once, when it happens. */
    fun brokeSince(before: Standing): Boolean = kind == Kind.RECORD && before.kind != Kind.RECORD

    companion object {
        private const val MONTH_DAYS = 30L
        private const val MONTH_EVENINGS = 3

        fun of(state: JSONObject, day: String): Standing = of(state.optJSONObject("log") ?: JSONObject(), day, state.optJSONObject("levels"))

        fun of(log: JSONObject, day: String, levels: JSONObject?): Standing {
            val all = Scoring.evenings(log, levels)
            val points = all[day] ?: 0
            val from = runCatching { LocalDate.parse(day).minusDays(MONTH_DAYS).toString() }.getOrDefault(day)
            var best = 0
            var bestDay = ""
            var month = 0
            var evenings = 0
            for ((k, p) in all) {
                if (k >= day || p == 0) continue
                if (p > best || (p == best && k > bestDay)) { best = p; bestDay = k }
                if (k >= from) { evenings++; month = maxOf(month, p) }
            }
            val kind = when {
                points == 0 -> if (best > 0) Kind.WAIT else Kind.NONE
                best == 0 -> Kind.FIRST
                points > best -> Kind.RECORD
                points == best -> Kind.TIE
                evenings >= MONTH_EVENINGS && points > month -> Kind.MONTH
                else -> Kind.CHASE
            }
            return Standing(points, best, bestDay.ifEmpty { null }, kind)
        }
    }
}
