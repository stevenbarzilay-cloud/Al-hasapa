package app.couch.alhasapa.player

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import android.os.PowerManager
import app.couch.alhasapa.display.LeanCanvas
import java.io.File

/**
 * A long game minute by minute, for the report (2.3.1). Wonderhop on the box "started well, and after five minutes it was back at the
 * same lag": one number for the whole evening cannot show that, nor why. So, for a site that is drawn lean or whose sound is made the
 * lighter way, each minute gets its own: pictures a second and what each cost, gaps in the sound, and how the box itself was doing (a
 * small box that gets warm lowers its own speed, or switches off part of its processor; and one that runs out of memory crawls).
 *
 * One line for the first minute, one for every five after that, and one for the rest when the game closes. Numbers only.
 */
class ByTheMinute(private val host: String, private val startedAt: Long) {
    /**
     * How the box is doing: the share of its full speed it allows itself (percent), the parts of its processor that are on, Android's word
     * for its heat (0: none), and the memory that is free (MB). -1: it does not say.
     */
    data class Box(val speed: Int, val cores: Int, val heat: Int, val freeMb: Int)

    private class Minute {
        var windowMs = 0L; var pictures = 0; var costMs = 0L
        var sound = false; var gaps = 0; var silenceMs = 0
        var box: Box? = null
        var phone = false
    }

    private val minutes = ArrayList<Minute>()
    private var said = 0
    private var last: SoundProbe.Reading? = null

    private fun at(now: Long): Minute {
        val i = ((now - startedAt).coerceAtLeast(0) / 60_000).toInt().coerceAtMost(MAX_MINUTES - 1)
        while (minutes.size <= i) minutes += Minute()
        return minutes[i]
    }

    fun onPictures(s: LeanCanvas.Sample, now: Long) = at(now - s.windowMs / 2).run { windowMs += s.windowMs; pictures += s.pictures; costMs += s.costMs }

    /** Its counts are of everything since the page began, so what is added is the difference; a new page starts again from nothing. */
    fun onSound(r: SoundProbe.Reading, now: Long) {
        if (!r.hasSound) return
        val l = last?.takeIf { r.seconds + 1.0 >= it.seconds }
        last = r
        if (!r.counted) return
        at(now).run { sound = true; gaps += (r.dropouts - (l?.dropouts ?: 0)).coerceAtLeast(0); silenceMs += (r.dropoutMs - (l?.dropoutMs ?: 0)).coerceAtLeast(0) }
    }

    /** The worst of a minute stays. */
    fun onBox(b: Box, now: Long) = at(now).run {
        val o = box
        box = if (o == null) b else Box(minOf(o.speed, b.speed), minOf(o.cores, b.cores), maxOf(o.heat, b.heat), minOf(o.freeMb, b.freeMb))
    }

    /** A phone shows the game in touch mode, so the box pictures its screen for it again and again. */
    fun onPhone(now: Long) { at(now).phone = true }

    /** A line when the first minute, or five more, are over (and what was counted in the last of them has come in). */
    fun due(now: Long): String? {
        val over = ((now - SETTLE_MS - startedAt) / 60_000).toInt()
        return if ((said == 0 && over >= 1) || over - said >= EVERY) line(over) else null
    }

    /** What has not been said yet. */
    fun closing(): String? = line(minutes.size)

    private fun line(until: Int): String? {
        val from = said
        val part = minutes.subList(from.coerceAtMost(minutes.size), until.coerceIn(from, minutes.size).coerceAtMost(minutes.size)).toList()
        if (part.isEmpty()) return null
        said = from + part.size
        fun row(of: (Minute) -> String?): String? = part.map(of).takeIf { l -> l.any { it != null } }?.joinToString(" ") { it ?: "-" }
        val parts = listOfNotNull(
            row { m -> if (m.pictures > 0) "${Math.round(m.pictures * 1000.0 / m.windowMs)}" else null }?.let { "pictures a second $it" },
            row { m -> if (m.pictures > 0) "${Math.round(m.costMs.toDouble() / m.pictures)}" else null }?.let { "ms of work each $it" },
            row { m -> if (m.sound) "${m.gaps}" else null }?.let { "gaps in the sound $it" },
            part.sumOf { it.silenceMs }.takeIf { it > 0 }?.let { "$it ms of silence" },
            boxWords(part.map { it.box }),
            row { m -> m.box?.freeMb?.takeIf { it >= 0 }?.toString() }?.let { "free memory $it MB" },
            row { m -> if (m.phone) "yes" else null }?.let { "pictured for a phone in touch mode $it" },
        )
        if (parts.isEmpty()) return null
        return "$host by the minute, ${from + 1}${if (part.size > 1) "-${from + part.size}" else ""}: " + parts.joinToString("; ")
    }

    private fun boxWords(l: List<Box?>): String? {
        val known = l.filterNotNull()
        if (known.isEmpty()) return null
        val most = known.maxOf { it.cores }
        if (known.all { (it.speed == 100 || it.speed < 0) && it.heat <= 0 && it.cores == most }) return if (known.any { it.speed == 100 }) "the box at full speed" else null
        fun row(of: (Box) -> Int) = l.joinToString(" ") { b -> b?.let(of)?.takeIf { it >= 0 }?.toString() ?: "-" }
        return "the box's own limit ${row { it.speed }}% of its speed, ${row { it.cores }} cores on, heat ${row { it.heat }}"
    }

    companion object {
        const val EVERY = 5
        private const val SETTLE_MS = 25_000L
        const val MAX_MINUTES = 240

        private fun number(f: File): Long? = runCatching { f.readText().trim().toLong() }.getOrNull()

        /** "0-3" or "0,2-3" → how many. */
        fun count(online: String?): Int = runCatching {
            online!!.trim().split(',').sumOf { p -> p.split('-').map { it.trim().toInt() }.let { if (it.size == 2) it[1] - it[0] + 1 else 1 } }
        }.getOrDefault(-1)

        /** What the box says about itself: its processor's own files, which every app may read, and Android's heat level. Not on the main thread. */
        fun box(context: Context, cpu: File = File("/sys/devices/system/cpu")): Box {
            val speeds = (0 until 8).mapNotNull { i ->
                val dir = File(cpu, "cpu$i/cpufreq")
                val full = number(File(dir, "cpuinfo_max_freq")) ?: return@mapNotNull null
                val now = number(File(dir, "scaling_max_freq")) ?: return@mapNotNull null
                if (full <= 0) null else Math.round(now * 100.0 / full).toInt().coerceIn(0, 100)
            }
            val memory = runCatching { ActivityManager.MemoryInfo().also { context.getSystemService(ActivityManager::class.java).getMemoryInfo(it) }.availMem / 1_048_576 }.getOrNull()
            val heat = if (Build.VERSION.SDK_INT >= 29) runCatching { context.getSystemService(PowerManager::class.java).currentThermalStatus }.getOrDefault(-1) else -1
            return Box(speeds.minOrNull() ?: -1, count(runCatching { File(cpu, "online").readText() }.getOrNull()), heat, memory?.toInt() ?: -1)
        }
    }
}
