package app.couch.alhasapa.display

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the lean canvas tells the report. The drawing itself is compared with the browser's own in tools/lean_check.cjs. */
class LeanCanvasTest {
    @Test
    fun theNumbersOfAPageAreReadAndAnythingElseIsNothing() {
        assertEquals(LeanCanvas.Sample(20_011, 431, 9_120), LeanCanvas.parse("\"20011,431,9120\""))
        for (bad in listOf(null, "", "\"\"", "null", "\"1,2\"", "\"20011,x,3\"", "\"0,1,1\"", "\"100,-1,1\"", "\"1,2,3,4\"")) assertNull(bad, LeanCanvas.parse(bad))
    }

    @Test
    fun aGameIsWrittenDownOnceWhileItPlaysAndOnceWhenItCloses() {
        val w = LeanCanvas.Watch("wonderhop.io")
        assertNull("too early to say", w.onSample(LeanCanvas.Sample(10_000, 200, 4_000)))
        assertEquals(
            "drawing on wonderhop.io, made lighter for the TV: 22 pictures a second so far (30 s), 18 ms of work each",
            w.onSample(LeanCanvas.Sample(20_000, 460, 7_880)),
        )
        assertNull("the same again is no news", w.onSample(LeanCanvas.Sample(20_000, 440, 8_000)))
        val last = w.closing()
        assertNotNull(last); assertTrue(last!!, last.contains("22 pictures a second in all (50 s)"))
        assertNull("and only once", w.closing())
    }

    @Test
    fun aPageThatDrawsNothingIsNotWorthALine() {
        val w = LeanCanvas.Watch("wonderhop.io")
        assertNull(w.onSample(LeanCanvas.Sample(20_000, 0, 0)))
        assertNull(w.closing())
        assertNull("closed before there was anything to say", LeanCanvas.Watch("x").closing())
    }

    @Test
    fun thePageIsToldOfTheDotsItIsGiven() {
        assertTrue(LeanCanvas.ratio(0.75).contains("var R=0.75;"))
        assertFalse(LeanCanvas.ratio(0.75).contains("$"))
    }
}
