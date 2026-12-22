package app.couch.alhasapa.scoring

import java.io.File
import java.time.LocalDate
import kotlin.random.Random
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The evening's points and the record (2.3). The cases are the hub's too (tools/hub_points_check.cjs), so the phone's home and the TV's
 * never disagree about a record; and every evening's points counted at once are held to [Scoring.dayPts] itself.
 */
class StandingTest {
    private val cases = JSONObject(File("src/test/resources/standing_cases.json").readText()).getJSONArray("cases")

    @Test
    fun everyCaseStandsAsTheHubSaysItDoes() {
        assertTrue(cases.length() >= 14)
        val kinds = HashSet<Standing.Kind>()
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val want = c.getJSONObject("want")
            val s = Standing.of(JSONObject().put("log", c.getJSONObject("log")).put("levels", c.optJSONObject("levels")), c.getString("day"))
            val name = c.getString("name")
            assertEquals(name, want.getInt("points"), s.points)
            assertEquals(name, want.getInt("best"), s.best)
            assertEquals(name, if (want.isNull("bestDay")) null else want.getString("bestDay"), s.bestDay)
            assertEquals(name, want.getString("kind"), s.kind.name.lowercase())
            if (want.has("to")) assertEquals(name, want.getInt("to"), s.toRecord)
            kinds += s.kind
        }
        assertEquals("every way an evening can stand is among them", Standing.Kind.entries.toSet(), kinds)
    }

    @Test
    fun everyEveningsPointsAtOnceAreWhatEachEveningCountsByItself() {
        val rnd = Random(7)
        val ids = listOf("mini", "noillirk", "wordle", "strands", "queens", "connections")
        val today = LocalDate.of(2026, 12, 22)
        repeat(40) { round ->
            val log = JSONObject()
            repeat(25) {
                val day = today.minusDays(rnd.nextLong(60)).toString()
                val games = log.optJSONObject(day) ?: JSONObject().also { log.put(day, it) }
                repeat(6) {
                    val v = 1 + rnd.nextInt(12)
                    fun r(value: Int, kind: String, max: Int? = null, fail: Boolean = false) =
                        JSONObject().put("w", "").put("r", JSONObject().put("v", value).put("fail", fail).put("kind", kind).apply { if (max != null) put("max", max) })
                    games.put(ids[rnd.nextInt(ids.size)], when (rnd.nextInt(7)) {
                        0 -> JSONObject().put("w", "")
                        1 -> JSONObject().put("d", JSONObject().put("a", JSONObject().put("v", v)))
                        2, 3 -> r(v * 10, "time", fail = rnd.nextInt(6) == 0)
                        4 -> r(v * 500, "score")
                        5 -> r(minOf(v, 6), "guesses", 6)
                        else -> r(minOf(v, 10), "score", 10)
                    })
                }
            }
            val levels = JSONObject()
                .put("mini", JSONArray().put(JSONArray().put(today.minusDays(30).toString()).put(2)))
                .put("noillirk", JSONArray().put(JSONArray().put(today.minusDays(20).toString()).put(3)))
            val all = Scoring.evenings(log, levels)
            assertEquals(log.keys().asSequence().toSet(), all.keys)
            for (day in log.keys()) assertEquals("round $round, $day", Scoring.dayPts(log, day, levels), all[day])
        }
        assertTrue("nothing played, nothing counted", Scoring.evenings(JSONObject()).isEmpty())
    }

    @Test
    fun aRecordIsAnnouncedOnceWhenItIsBroken() {
        fun at(kind: Standing.Kind) = Standing(20, 18, "2026-12-19", kind)
        assertTrue(at(Standing.Kind.RECORD).brokeSince(at(Standing.Kind.TIE)))
        assertTrue(at(Standing.Kind.RECORD).brokeSince(at(Standing.Kind.WAIT)))
        assertFalse("it was broken already", at(Standing.Kind.RECORD).brokeSince(at(Standing.Kind.RECORD)))
        assertFalse(at(Standing.Kind.MONTH).brokeSince(at(Standing.Kind.CHASE)))
        assertFalse("the first evening ever sets a record, and breaks none", at(Standing.Kind.FIRST).brokeSince(at(Standing.Kind.NONE)))
    }
}
