package khaled.hassan.tune13.playback.karaoke

import khaled.hassan.tune13.ui.player.KaraokeMix
import khaled.hassan.tune13.ui.player.KaraokeStem
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Where the singer sits when Karaoke is switched on. 0.2 made him a strain to hear on a real
 * phone, which is a default being wrong rather than the separation being wrong; 1 is the vocal
 * at unity, so the mix there is the track as recorded.
 */
class KaraokeMixDefaultTest {

    @Test
    fun `the singer is audible from the first song without touching the slider`() {
        assertEquals(0.5f, KaraokeMix().vocals, 0f)
    }

    @Test
    fun `a full slider leaves the vocal untouched and nothing else is moved`() {
        val mix = KaraokeMix()
        assertEquals(1f, mix.with(KaraokeStem.Vocals, 1f).vocals, 0f)
        assertEquals(1f, mix.drums, 0f)
        assertEquals(1f, mix.bass, 0f)
        assertEquals(1f, mix.other, 0f)
    }
}
