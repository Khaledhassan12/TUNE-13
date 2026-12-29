package khaled.hassan.tune13

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import com.github.takahirom.roborazzi.captureRoboImage
import java.io.File
import java.util.Locale
import khaled.hassan.tune13.data.model.Song
import khaled.hassan.tune13.data.stats.RankedEntry
import khaled.hassan.tune13.data.stats.RankedSong
import khaled.hassan.tune13.data.stats.ReplayPeriod
import khaled.hassan.tune13.data.stats.ReplaySummary
import khaled.hassan.tune13.data.stats.ReplayYearData
import khaled.hassan.tune13.ui.player.MeshPalette
import khaled.hassan.tune13.ui.replay.year.ReplayYear
import khaled.hassan.tune13.ui.replay.year.YearSlide
import khaled.hassan.tune13.ui.replay.year.YearSlideContent
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The two Replay year cards he photographed, drawn by the story itself in Arabic.
 *
 * The cards need a year of listening behind them, so this builds a small one and
 * hands it to the same composable the story shows. The clock the cards animate
 * against has already run out, so every element is in its resting place.
 */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "ar-rEG-w411dp-h891dp-xxhdpi")
class RtlReplaySlidesRenderTest {

    @get:Rule
    val compose = createComposeRule()

    private val context: Context get() = ApplicationProvider.getApplicationContext()

    private fun song(id: String, title: String) = Song(
        videoId = id,
        title = title,
        artist = "نجم",
        thumbnailUrl = null,
    )

    private val top = song("one", "أغنية أولى")

    /** A year with something on most days, so the grid is a grid and not a blank. */
    private val year: ReplayYear = run {
        val dayMs = buildMap {
            for (month in 1..12) {
                for (day in 1..28 step 3) {
                    val minutes = 20L + ((month * 37 + day * 11) % 90)
                    put(String.format(Locale.ROOT, "2026-%02d-%02d", month, day), minutes * 60_000)
                }
            }
            put("2026-12-19", 296 * 60_000)
        }
        val summary = ReplaySummary(
            period = ReplayPeriod.THIS_YEAR,
            label = "2026",
            totalMs = dayMs.values.sum(),
            totalPlays = 4_120,
            songs = listOf(
                RankedSong(top, 940 * 60_000, 320),
                RankedSong(song("two", "أغنية تانية"), 700 * 60_000, 240),
                RankedSong(song("three", "أغنية تالتة"), 520 * 60_000, 190),
            ),
            artists = listOf(
                RankedEntry("نجم", null, null, null, 940 * 60_000, 320),
                RankedEntry("نجمة", null, null, null, 700 * 60_000, 240),
                RankedEntry("فرقة", null, null, null, 520 * 60_000, 190),
            ),
            albums = listOf(
                RankedEntry("ألبوم", null, null, null, 940 * 60_000, 320),
                RankedEntry("ألبوم تاني", null, null, null, 700 * 60_000, 240),
                RankedEntry("ألبوم تالت", null, null, null, 520 * 60_000, 190),
            ),
            genres = listOf(
                RankedEntry("مزيكا عربية", null, null, null, 940 * 60_000, 320),
                RankedEntry("بوب", null, null, null, 700 * 60_000, 240),
                RankedEntry("روك", null, null, null, 520 * 60_000, 190),
            ),
            hourOfDay = List(24) { 3_600_000L + it * 120_000L },
            busiestDay = "2026-12-19",
            busiestDayMs = 296 * 60_000,
            distinctSongs = 410,
            distinctArtists = 96,
            distinctAlbums = 71,
            since = "2026-01",
        )
        ReplayYear(ReplayYearData(2026, summary, dayMs, emptyList(), top))
    }

    private val palette = MeshPalette(listOf(Color(0xFF7A3FA8), Color(0xFF2E1B47), Color(0xFF1B1023)))

    private fun render(slide: YearSlide, name: String, year: ReplayYear = this.year) {
        Locale.setDefault(Locale.forLanguageTag("ar-EG"))
        compose.mainClock.autoAdvance = false
        compose.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Box(Modifier.fillMaxSize().background(Color(0xFF1B1023))) {
                        YearSlideContent(slide, year, palette)
                    }
                }
            }
        }
        compose.mainClock.advanceTimeBy(6_000)
        val dir = File("build/outputs/rtl-render").apply { mkdirs() }
        compose.onRoot().captureRoboImage(File(dir, name).path)
    }

    @Test
    fun `the biggest day card in Arabic`() {
        render(YearSlide.BUSIEST_DAY, "rtl-year-busiest-day.png")
    }

    @Test
    fun `the year opener card in Arabic`() {
        render(YearSlide.OPENER, "rtl-year-opener.png")
    }

    /**
     * The same card with the value his phone actually holds: a day key written
     * with the phone's own digits, which is what the slide was showing as
     * "١٩-2026-12".
     */
    @Test
    fun `the biggest day card with the day key his phone stored`() {
        val his = ReplayYear(
            year.data.copy(
                summary = year.data.summary.copy(busiestDay = "2026-12-\u0661\u0669"),
            ),
        )
        render(YearSlide.BUSIEST_DAY, "rtl-year-busiest-day-his-key.png", his)
    }
}
