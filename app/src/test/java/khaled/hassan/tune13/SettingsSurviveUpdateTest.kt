package khaled.hassan.tune13

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * An update must never change a setting the listener made.
 *
 * A setting's key is the address its value is stored at. Rename the key, or drop
 * it, and the value that was there is no longer found: the app reads the default
 * and the listener's choice is gone - silently, with nothing failing and nothing
 * in the release notes. That is the one way an update can change a setting by
 * itself, and this is the check that refuses to let it happen quietly.
 *
 * The list below is every key the app stores in its settings file, written out.
 * When a key is added, add it here. When a key is renamed or removed, this fails
 * until the list is updated - and the update is a deliberate one, which means it
 * also belongs in .github/release-notes.md, saying that the setting starts over.
 *
 * What this does not do: it does not prove the values themselves survive an
 * install-over-install on a phone. Nothing in a JVM test can. It proves the
 * addresses are unchanged, which is the part a code change can break.
 */
class SettingsSurviveUpdateTest {

    @Test
    fun everyStoredSettingKeepsTheKeyItWasStoredUnder() {
        val found = keysDeclaredInSource()
        val gone = STORED_KEYS.filterNot { it in found }
        val added = found.filterNot { it in STORED_KEYS }

        assertTrue(
            "settings keys no longer declared: " + gone +
                " - a renamed or removed key reads as its default, so the listener's own value " +
                "is lost on update. Put the old name back, or add it here deliberately and say " +
                "in .github/release-notes.md that the setting starts over.",
            gone.isEmpty(),
        )
        assertTrue(
            "settings keys added: " + added +
                " - add them to STORED_KEYS in this test so the next rename is caught too.",
            added.isEmpty(),
        )
    }

    /**
     * The other way an update could move a setting: writing a default over it at
     * startup. Reading the file is the whole job of these three, so a write in any
     * of them is a setting the listener did not make.
     */
    @Test
    fun readingTheSettingsFileNeverWritesToIt() {
        val source = appSettingsSource()
        for (name in listOf("init", "reload", "readAll")) {
            val body = functionBody(source, name)
            assertTrue("$name not found in AppSettings.kt", body != null)
            assertTrue(
                "$name writes to the settings file; an update must only read what the listener set",
                !body!!.contains("prefs.edit()"),
            )
        }
    }

    private fun keysDeclaredInSource(): List<String> =
        settingsSources()
            .flatMap { KEY_DECLARATION.findAll(it.readText()).map { m -> m.groupValues[2] }.toList() }
            .distinct()
            .sorted()

    private fun appSettingsSource(): String =
        File(mainSourceRoot(), "khaled/hassan/tune13/data/settings/AppSettings.kt").readText()

    /** The two files that declare keys for the one settings file the app uses. */
    private fun settingsSources(): List<File> = listOf(
        File(mainSourceRoot(), "khaled/hassan/tune13/data/settings/AppSettings.kt"),
        File(mainSourceRoot(), "khaled/hassan/tune13/download/Downloads.kt"),
    ).filter { it.isFile }

    /**
     * The body of the named function, by brace counting from its opening brace.
     * Enough for these three: none of them nests a brace in a string or a comment
     * that would unbalance it.
     */
    private fun functionBody(source: String, name: String): String? {
        val start = Regex("fun " + Regex.escape(name) + "\\s*\\(").find(source) ?: return null
        val open = source.indexOf('{', start.range.last) 
        if (open < 0) return null
        var depth = 0
        var i = open
        while (i < source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> {
                    depth--
                    if (depth == 0) return source.substring(open, i + 1)
                }
            }
            i++
        }
        return null
    }

    /** The app's main source set, found from wherever the test happens to run. */
    private fun mainSourceRoot(): File {
        val direct = listOf("src/main/java", "app/src/main/java").map(::File).firstOrNull { it.isDirectory }
        if (direct != null) return direct
        var dir: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (dir != null) {
            val candidate = File(dir, "app/src/main/java")
            if (candidate.isDirectory) return candidate
            dir = dir.parentFile
        }
        error("app/src/main/java not found from " + System.getProperty("user.dir"))
    }

    private companion object {
        val KEY_DECLARATION = Regex("const val (KEY_[A-Z0-9_]+)\\s*=\\s*\"([^\"]*)\"")

        /** Every key the app stores in its settings file, as it is written there. */
        val STORED_KEYS = listOf(
        "animated_canvas",
        "app_font",
        "audio_cache_limit_bytes",
        "audio_quality",
        "audio_quality_cellular",
        "audio_quality_download",
        "audio_quality_wifi",
        "auto_play_on_bluetooth_connection",
        "automix_art_transition",
        "automix_mini_art_transition",
        "automix_performance_mode",
        "automix_same_album",
        "autoplay",
        "bit_perfect_mode",
        "canvas_over_cellular",
        "convert_for_limited_dac",
        "crash_reports",
        "crossfade_seconds",
        "detail_song_sorts",
        "direct_source_stream",
        "disable_artist_video",
        "disable_blend_effects",
        "disable_spotify_canvas",
        "discord_activity_name",
        "discord_activity_type",
        "discord_advanced_mode",
        "discord_avatar",
        "discord_button_1_text",
        "discord_button_1_visible",
        "discord_button_2_text",
        "discord_button_2_visible",
        "discord_info_dismissed",
        "discord_name",
        "discord_rpc_enabled",
        "discord_show_audio_quality",
        "discord_status",
        "discord_use_details",
        "discord_username",
        "dolby_atmos",
        "dont_repeat_suggestions",
        "download_liked_songs",
        "downloaded_collections",
        "downloaded_music_sort",
        "downloaded_music_view_type",
        "downloaded_tracks",
        "downloaded_tracks_metadata",
        "eight_d_intensity",
        "eight_d_rotation_seconds",
        "equalizer_balance",
        "equalizer_bands",
        "equalizer_enabled",
        "equalizer_focused",
        "equalizer_mode",
        "equalizer_tone_x",
        "equalizer_tone_y",
        "export_downloads",
        "filter_non_music_audio",
        "full_bleed_artwork",
        "full_bleed_detail_artwork",
        "glass_blur",
        "glass_performance",
        "glass_saturation",
        "glass_transparency",
        "haptic_feedback_enabled",
        "hidden_bottom_tabs",
        "hidden_tab_reminder_",
        "hide_home_chips",
        "hide_home_moods",
        "hide_home_videos",
        "hide_lyrics_preview",
        "hide_player_handle",
        "hide_recents",
        "hide_song_status",
        "hide_status_bar_in_player",
        "hide_top_picks",
        "hide_volume_bar",
        "high_performance_mode",
        "holiday_effects",
        "home_layout",
        "home_speed_dial",
        "install_id",
        "karaoke_bass_level",
        "karaoke_drums_level",
        "karaoke_feature",
        "karaoke_other_level",
        "karaoke_vocal_level_v2",
        "keep_screen_on",
        "last_player_screen",
        "last_song_on_open",
        "last_version_code",
        "lastfm_api_key",
        "lastfm_enabled",
        "lastfm_endpoint",
        "lastfm_now_playing",
        "lastfm_primary_artist_only",
        "lastfm_scrobble_enabled",
        "lastfm_secret",
        "lastfm_session_key",
        "lastfm_username",
        "legacy_mesh_gradient",
        "library_sort",
        "liquid_glass",
        "listenbrainz_enabled",
        "listenbrainz_primary_artist_only",
        "listenbrainz_token",
        "live_background",
        "local_music_folder_uri",
        "local_music_sort",
        "local_music_view_type",
        "lock_screen_animated_artwork",
        "lock_screen_keep_awake",
        "lock_screen_large_clock",
        "lock_screen_player",
        "lock_screen_quick_actions",
        "lock_screen_tall_artwork",
        "lock_screen_when_paused",
        "loudness_normalization",
        "loudness_off_on_speaker",
        "lyrics_blur",
        "lyrics_card_logo",
        "lyrics_offset_ms",
        "lyrics_source_order",
        "lyrics_sources",
        "lyrics_sources_seen",
        "motion_chosen",
        "onboarding_complete",
        "output_pcm_mode",
        "pending_download_jobs_v1",
        "performance_refresh_rate",
        "pinned_playlists",
        "playback_speed",
        "player_theme",
        "portrait_cover_art",
        "prefer_music_only",
        "prefer_usb_dac",
        "prioritize_spotify_canvas",
        "prioritize_syllable_sync",
        "progressive_blur",
        "proxy_enabled",
        "proxy_host",
        "proxy_password",
        "proxy_port",
        "proxy_protocol",
        "proxy_username",
        "record_install_id",
        "reduce_animation",
        "reduce_dynamic_blur",
        "repeat_mode",
        "replay_chapters_",
        "replay_genres",
        "resonance_api_key",
        "resonance_enabled",
        "resonance_primary_artist_only",
        "resonance_server",
        "resonance_threshold_percent",
        "resonance_username",
        "resume_on_open",
        "scrobble_delay_percent",
        "scrobble_delay_seconds",
        "scrobble_min_duration",
        "show_best_part",
        "show_cache_folder",
        "show_listen_together_button",
        "show_nerd_stats",
        "show_queue_history",
        "show_total_duration",
        "shuffle_enabled",
        "signature_api_enabled",
        "signature_api_url",
        "skip_silence",
        "sleep_timer_fade_out",
        "smart_fade_enabled",
        "smart_version_alignment",
        "smb_base_path",
        "smb_host",
        "smb_share",
        "smb_username",
        "spatial_audio",
        "spatial_mode",
        "sponsor_block",
        "spotify_canvas_auto_hide",
        "spotify_spdc_token",
        "square_video_thumbnails",
        "stop_on_task_removed",
        "swipe_to_play_next",
        "sync_downloaded_playlists",
        "synced_lyrics",
        "theme_mode",
        "translation_language",
        "update_snooze_version",
        "update_snoozed_at",
        "upgrade_length_slack_seconds",
        "usb_allow_fixed_volume",
        "webdav_url",
        "webdav_username",
        "wifi_only_downloads",
        "youtube_premium_audio",
        )
    }
}
