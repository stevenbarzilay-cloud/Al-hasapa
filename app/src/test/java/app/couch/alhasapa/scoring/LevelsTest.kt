package app.couch.alhasapa.scoring

import app.couch.alhasapa.catalog.Catalog
import app.couch.alhasapa.results.ResultDraft
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Difficulty (2.1): a game's points times 1, 1.5 or 2, from the evening the level was set on; evenings played before keep the points
 * they had. Set in the game's settings ("הגיונית" harder than Wordle).
 */
class LevelsTest {
    private val catalog = Catalog.parse(File("src/main/assets/games.json").readText())

    private fun levels(vararg pairs: Pair<String, List<Pair<String, Int>>>) = JSONObject().apply {
        for ((id, list) in pairs) put(id, JSONArray().apply { list.forEach { (day, lv) -> put(JSONArray().put(day).put(lv)) } })
    }

    private fun entry(v: Int, max: Int, kind: String = "guesses") =
        JSONObject().put("w", "").put("r", JSONObject().put("v", v).put("max", max).put("fail", false).put("kind", kind)).put("t", 1L)

    @Test
    fun aLevelHoldsFromTheEveningItWasSetOnAndNotBefore() {
        val l = levels("hzlogic" to listOf("2026-11-30" to 3), "wordle" to listOf("2026-11-01" to 2, "2026-11-20" to 1))
        assertEquals("before it was set: easy, as it always was", 1, Scoring.levelOn(l, "hzlogic", "2026-11-29"))
        assertEquals(3, Scoring.levelOn(l, "hzlogic", "2026-11-30"))
        assertEquals(3, Scoring.levelOn(l, "hzlogic", "2026-12-24"))
        assertEquals("the level now", 3, Scoring.levelOn(l, "hzlogic", null))
        assertEquals(2, Scoring.levelOn(l, "wordle", "2026-11-10"))
        assertEquals("set back to easy later", 1, Scoring.levelOn(l, "wordle", "2026-11-25"))
        assertEquals("a game never set", 1, Scoring.levelOn(l, "strands", "2026-11-30"))
        assertEquals("no levels at all", 1, Scoring.levelOn(null, "hzlogic", "2026-11-30"))
        // Out of order, or with nonsense in it, it still reads right.
        val odd = JSONObject().put("x", JSONArray().put(JSONArray().put("2026-11-20").put(2)).put(JSONArray().put("2026-11-01").put(3)).put("junk").put(JSONArray().put("").put(3)).put(JSONArray().put("2026-11-25").put(9)))
        assertEquals(3, Scoring.levelOn(odd, "x", "2026-11-10"))
        assertEquals(2, Scoring.levelOn(odd, "x", "2026-11-21"))
        assertEquals("a level beyond the highest is the highest", 3, Scoring.levelOn(odd, "x", "2026-11-26"))
    }

    @Test
    fun theWeightsAreOneOneAndAHalfAndTwoRoundedAsTheHubRounds() {
        assertEquals(12, Scoring.weighed(12, 1))
        assertEquals(18, Scoring.weighed(12, 2))
        assertEquals(24, Scoring.weighed(12, 3))
        assertEquals("7 × 1.5 = 10.5, rounded up as Math.round does", 11, Scoring.weighed(7, 2))
        assertEquals(0, Scoring.weighed(0, 3))
    }

    @Test
    fun anEveningsPointsAreEachGamesTimesItsLevelOnThatEvening() {
        val log = JSONObject()
            .put("2026-11-29", JSONObject().put("hzlogic", JSONObject().put("w", "").put("t", 1L)).put("wordle", entry(3, 6)))
            .put("2026-11-30", JSONObject().put("hzlogic", JSONObject().put("w", "").put("t", 2L)).put("wordle", entry(3, 6)))
        val l = levels("hzlogic" to listOf("2026-11-30" to 3))
        // Wordle 3/6: 2 for playing + 7; הגיונית played without a result: 2.
        assertEquals("the evening before the level was set: as it was", 9 + 2, Scoring.dayPts(log, "2026-11-29", l))
        assertEquals("from that evening: הגיונית counts twice", 9 + 4, Scoring.dayPts(log, "2026-11-30", l))
        assertEquals("without levels: the prototype's count", 9 + 2, Scoring.dayPts(log, "2026-11-30"))
        // A head-to-head game has its own scoreboard: nothing, whatever its level.
        val duel = JSONObject().put("w", "").put("d", JSONObject().put("a", JSONObject().put("v", 80)))
        assertEquals(0, Scoring.entryPts(log, "queens", duel, "2026-11-30", levels("queens" to listOf("2026-11-01" to 3))))
    }

    @Test
    fun theResultSheetSaysWhatTheResultIsWorthAtTheGamesLevel() {
        val g = catalog.game("hzlogic")!!
        val day = "2026-11-30"
        val plain = ResultDraft.evaluate(catalog.game("wordle")!!, "Wordle 1,620 3/6", "", false, JSONObject(), day)
        assertEquals(9, plain.points)
        val hard = ResultDraft.evaluate(catalog.game("wordle")!!, "Wordle 1,620 3/6", "", false, JSONObject(), day, levels("wordle" to listOf(day to 3)))
        assertEquals("twice as much", 18, hard.points)
        val medium = ResultDraft.evaluate(catalog.game("wordle")!!, "Wordle 1,620 3/6", "", false, JSONObject(), day, levels("wordle" to listOf(day to 2)))
        assertEquals("one and a half, rounded", 14, medium.points)
        assertEquals("a level of another game changes nothing here", 9, ResultDraft.evaluate(catalog.game("wordle")!!, "Wordle 1,620 3/6", "", false, JSONObject(), day, levels(g.id to listOf(day to 3))).points)
    }

    /** 2.1: a built-in game's kind of result, set by us when the catalogue has it wrong; kept apart from the catalogue's own. */
    @Test
    fun aKindOfResultWeSetIsTheGamesFromThenOnAndTheCataloguesOwnIsKept() {
        val tuned = catalog.withMetrics(JSONObject().put("noillirk", "time").put("wordle", "nonsense").put("no-such-game", "time"))
        val n = tuned.game("noillirk")!!
        assertEquals("time", n.metric)
        assertEquals("score", n.metric0)
        assertEquals("time", ResultDraft.kindOf(n))
        assertEquals("an unknown kind is left out", "guesses", tuned.game("wordle")!!.metric)
        assertEquals("the same kind as the catalogue's is no change", null, catalog.withMetrics(JSONObject().put("noillirk", "score")).game("noillirk")!!.metric0)
        // The hub is handed the catalogue's own kind, and applies ours itself (state.metrics), so taking ours away brings it back.
        val hub = JSONObject(tuned.toHubJson(null)).getJSONArray("games")
        val o = (0 until hub.length()).map { hub.getJSONObject(it) }.first { it.getString("id") == "noillirk" }
        assertEquals("score", o.getString("metric"))
        assertFalse("nothing set, nothing changed", catalog.withMetrics(null) !== catalog)
    }
}
