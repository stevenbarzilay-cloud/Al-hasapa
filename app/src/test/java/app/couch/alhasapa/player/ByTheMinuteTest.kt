package app.couch.alhasapa.player

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.couch.alhasapa.display.LeanCanvas
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** What the report says of a long game: each minute its own numbers, and whether the box itself slowed down. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class ByTheMinuteTest {
    @get:Rule val folder = TemporaryFolder()

    private val full = ByTheMinute.Box(100, 4, 0, -1)

    private fun sound(seconds: Int, gaps: Int, silence: Int, counted: Boolean = true) =
        SoundProbe.parse("\"long,1,1,24000,203,300,${if (counted) 1 else 0},${seconds * 10},$gaps,$silence,300,400,0,0,0,0,0,0,0,0,0\"")!!

    /** Plays [from] until [to] minutes, a look every twenty seconds; every line said on the way. */
    private fun ByTheMinute.play(from: Int, to: Int, pictures: (Int) -> Int, cost: (Int) -> Int, box: (Int) -> ByTheMinute.Box = { full }): List<String> {
        val said = ArrayList<String>()
        for (look in from * 3 until to * 3) {
            val now = START + (look + 1) * 20_000L - 1
            val minute = look / 3
            onBox(box(minute), now)
            onPictures(LeanCanvas.Sample(20_000, pictures(minute) * 20, (pictures(minute) * 20L * cost(minute))), now)
            due(now)?.let { said += it }
        }
        return said
    }

    @Test
    fun theFirstMinuteIsSaidThenEveryFive() {
        val m = ByTheMinute("wonderhop.io", START)
        val said = m.play(0, 7, { listOf(28, 27, 26, 12, 11, 12, 30)[it] }, { listOf(15, 16, 17, 60, 58, 60, 9)[it] })
        assertEquals(listOf(
            "wonderhop.io by the minute, 1: pictures a second 28; ms of work each 15; the box at full speed",
            "wonderhop.io by the minute, 2-6: pictures a second 27 26 12 11 12; ms of work each 16 17 60 58 60; the box at full speed",
        ), said)
        assertEquals("wonderhop.io by the minute, 7: pictures a second 30; ms of work each 9; the box at full speed", m.closing())
        assertNull("and nothing twice", m.closing())
    }

    @Test
    fun gapsAreThoseOfThatMinuteAndANewPageStartsItsCountAgain() {
        val m = ByTheMinute("x", START)
        m.onSound(sound(50, 2, 40), START + 50_000)
        m.onSound(sound(110, 2, 40), START + 110_000)
        m.onSound(sound(170, 7, 1_040), START + 170_000)
        m.onSound(sound(10, 1, 20), START + 190_000)
        assertEquals("x by the minute, 1-4: gaps in the sound 2 0 5 1; 1060 ms of silence", m.closing())
        val none = ByTheMinute("x", START)
        none.onSound(sound(50, -1, -1, counted = false), START + 50_000)
        assertNull("a browser that does not count gaps says nothing of them", none.closing())
    }

    @Test
    fun aBoxThatSlowsItselfDownIsSaidMinuteByMinute() {
        val m = ByTheMinute("x", START)
        val warm = ByTheMinute.Box(67, 2, 2, -1)
        m.play(0, 3, { 20 }, { 30 }, { if (it < 2) full else warm })
        assertEquals("x by the minute, 2-3: pictures a second 20 20; ms of work each 30 30; the box's own limit 100 67% of its speed, 4 2 cores on, heat 0 2", m.closing())
        val silent = ByTheMinute("x", START)
        silent.onBox(ByTheMinute.Box(-1, -1, -1, -1), START + 1_000)
        assertNull("a box that says nothing of itself is not worth a line", silent.closing())
    }

    @Test
    fun memoryThatRunsOutIsSeen() {
        val m = ByTheMinute("x", START)
        for ((i, free) in listOf(410, 380, 395, 120, 88, 90).withIndex()) m.onBox(ByTheMinute.Box(100, 4, 0, free), START + 1_000 + i * 20_000L)
        assertEquals("the least of each minute", "x by the minute, 1-2: the box at full speed; free memory 380 88 MB", m.closing())
    }

    @Test
    fun theMinutesAPhoneWasShownTheGameAreMarked() {
        val m = ByTheMinute("x", START)
        for (i in 0..8) { m.onBox(ByTheMinute.Box(100, 4, 0, -1), START + 1_000 + i * 20_000L); if (i in 3..5) m.onPhone(START + 1_000 + i * 20_000L) }
        assertEquals("x by the minute, 1-3: the box at full speed; pictured for a phone in touch mode - yes -", m.closing())
    }

    @Test
    fun aGameLeftAloneForAWhileHasMinutesWithoutNumbers() {
        val m = ByTheMinute("x", START)
        assertEquals("the first minute is not over for sure yet", emptyList<String>(), m.play(0, 1, { 25 }, { 12 }))
        assertEquals(listOf("x by the minute, 1-2: pictures a second 25 -; ms of work each 12 -; the box at full speed"), m.play(3, 4, { 24 }, { 13 }))
        assertEquals("x by the minute, 3-4: pictures a second - 24; ms of work each - 13; the box at full speed", m.closing())
        assertNull("nothing at all happened", ByTheMinute("x", START).closing())
    }

    @Test
    fun theBoxIsReadFromItsOwnFilesAndMissingOnesAreNoAnswer() {
        val cpu = folder.newFolder("cpu")
        fun put(path: String, text: String) = File(cpu, path).apply { parentFile!!.mkdirs(); writeText(text) }
        put("online", "0,2-3\n")
        for (i in 0..3) { put("cpu$i/cpufreq/cpuinfo_max_freq", "1500000\n"); put("cpu$i/cpufreq/scaling_max_freq", if (i == 2) "1000000\n" else "1500000\n") }
        val b = ByTheMinute.box(ApplicationProvider.getApplicationContext(), cpu)
        assertEquals(67, b.speed); assertEquals(3, b.cores); assertTrue("${b.freeMb}", b.freeMb >= 0)
        val nothing = ByTheMinute.box(ApplicationProvider.getApplicationContext(), File(cpu, "none"))
        assertEquals(-1, nothing.speed); assertEquals(-1, nothing.cores)
        assertEquals(4, ByTheMinute.count("0-3")); assertEquals(1, ByTheMinute.count("0")); assertEquals(-1, ByTheMinute.count("x")); assertEquals(-1, ByTheMinute.count(null))
    }

    private companion object { const val START = 1_000_000L }
}
