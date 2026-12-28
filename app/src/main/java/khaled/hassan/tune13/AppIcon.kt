package khaled.hassan.tune13

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager

/**
 * The home-screen icon choices. Each is an `<activity-alias>` in the manifest
 * carrying the launcher intent filter; exactly one is enabled at a time.
 *
 * Every entry is the same two-blade TUNE 13 mark, drawn from the vector in
 * `res/drawable/ic_*_foreground.xml` on its own field: solid, gradient, glow or
 * light. [previewRes] is the same icon with the tile already cut to a circle, so
 * the picker shows each variant the way the launcher will rather than through the
 * device's own mask. The launcher still applies its shape on the home screen;
 * the mark is sized to sit inside a circular mask (50 of the 108 dp canvas), so a
 * Pixel draws it as a circle and a Samsung as its squircle without clipping.
 */
enum class AppIcon(
    val alias: String,
    val iconRes: Int,
    val labelRes: Int,
    val previewRes: Int,
) {
    Violet("LauncherDefault", R.mipmap.ic_launcher, R.string.app_icon_violet, R.drawable.ic_violet_preview),
    Classic("LauncherClassic", R.mipmap.ic_classic, R.string.app_icon_classic, R.drawable.ic_classic_preview),
    Teal("LauncherTeal", R.mipmap.ic_teal, R.string.app_icon_teal, R.drawable.ic_teal_preview),
    Sunset("LauncherSunset", R.mipmap.ic_sunset, R.string.app_icon_sunset, R.drawable.ic_sunset_preview),
    GoldEmerald("LauncherGoldEmerald", R.mipmap.ic_goldemerald, R.string.app_icon_gold_emerald, R.drawable.ic_goldemerald_preview),
    Crimson("LauncherCrimson", R.mipmap.ic_crimson, R.string.app_icon_crimson, R.drawable.ic_crimson_preview),
    VioletLight("LauncherVioletLight", R.mipmap.ic_violet_light, R.string.app_icon_violet_light, R.drawable.ic_violet_light_preview),
    TealLight("LauncherTealLight", R.mipmap.ic_teal_light, R.string.app_icon_teal_light, R.drawable.ic_teal_light_preview),
    EmeraldGlow("LauncherEmeraldGlow", R.mipmap.ic_emerald_glow, R.string.app_icon_emerald_glow, R.drawable.ic_emerald_glow_preview),
    Gold("LauncherGold", R.mipmap.ic_gold, R.string.app_icon_gold, R.drawable.ic_gold_preview),
    White("LauncherWhite", R.mipmap.ic_white, R.string.app_icon_white, R.drawable.ic_white_preview),
    Mono("LauncherMono", R.mipmap.ic_mono, R.string.app_icon_mono, R.drawable.ic_mono_preview);

    private fun component(context: Context) = ComponentName(context.packageName, className(alias))

    companion object {
        /**
         * The package the alias classes live in: the namespace, which is also the
         * applicationId of the release build and is not the applicationId of a
         * suffixed one.
         *
         * A component name has two halves and they are not the same string. The
         * first, the package, has to be the applicationId so the package manager
         * can find the app; the second, the class, is where the class was
         * compiled, which is the namespace for every flavour and build type.
         * Writing the class as the applicationId plus the alias is what made the
         * dev build (applicationId khaled.hassan.tune13.dev) ask for
         * khaled.hassan.tune13.dev.LauncherMonochrome, a class that has never
         * existed: state() swallowed the failure and answered DEFAULT, then
         * apply() tried to disable a legacy alias that could not resolve and took
         * the process down in Application.onCreate.
         */
        private const val NAMESPACE = "khaled.hassan.tune13"

        /** The one place an alias's class name is built. */
        internal fun className(alias: String): String = "$NAMESPACE.$alias"

        /** The retired aliases, exposed so a test can hold them to the manifest. */
        internal val legacyAliases: List<String> get() = LEGACY_ALIASES

        /**
         * The BitChord-era aliases. Their artwork is gone and the picker never
         * offers them, but they stay declared in the manifest: a user who chose one
         * still has it enabled in the package manager, and deleting the alias would
         * take their launcher entry away at install time — before any code of ours
         * could run — leaving the app with no way in. [migrateLegacy] retires them.
         */
        private val LEGACY_ALIASES = listOf(
            "LauncherMonochrome",
            "LauncherGlassLight", "LauncherGlassDark", "LauncherGlassClear", "LauncherGlassClearDark",
            "LauncherSamsungGlass", "LauncherSamsungGlassDark", "LauncherSamsungGlassClear",
            "LauncherSamsungGlassClearDark",
            "LauncherPixelGlass", "LauncherPixelGlassDark", "LauncherPixelGlassClear",
            "LauncherPixelGlassClearDark",
            "LauncherNeonSilver", "LauncherNeonCyan", "LauncherNeonViolet",
            "LauncherSamsungNeonSilver", "LauncherSamsungNeonCyan", "LauncherSamsungNeonViolet",
            "LauncherPixelNeonSilver", "LauncherPixelNeonCyan", "LauncherPixelNeonViolet",
        )

        private fun state(context: Context, alias: String): Int =
            context.packageManager.getComponentEnabledSetting(
                ComponentName(context.packageName, className(alias)),
            )

        fun current(context: Context): AppIcon =
            entries.firstOrNull {
                state(context, it.alias) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } ?: Violet

        /** Enables [icon] before disabling the rest so there is never a moment with no launcher entry. */
        fun apply(context: Context, icon: AppIcon) {
            val pm = context.packageManager
            pm.setComponentEnabledSetting(
                icon.component(context),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
            entries.filter { it != icon }.forEach {
                pm.setComponentEnabledSetting(
                    it.component(context),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
            LEGACY_ALIASES.forEach {
                pm.setComponentEnabledSetting(
                    ComponentName(context.packageName, className(it)),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }

        /**
         * Moves a user who is still on a retired alias onto [Violet], and repairs a
         * state with no launcher entry at all.
         *
         * Runs from `Application.onCreate`, before any UI reads [current]. Order is
         * the same as [apply]: enable first, disable second, never the other way
         * round. Idempotent — once no legacy alias is enabled it does nothing, and a
         * user already on a current alias is left exactly as they are.
         */
        fun migrateLegacy(context: Context) {
            val pm = context.packageManager
            val pkg = context.packageName
            val legacy = LEGACY_ALIASES.firstOrNull {
                state(context, it) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            }
            val enabled = entries.firstOrNull {
                state(context, it.alias) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            }
            when {
                legacy != null -> apply(context, Violet)
                enabled == null -> apply(context, Violet)
            }
            // Belt and braces: a second enabled legacy alias would leave the user
            // with two launcher entries, which only apply() would otherwise miss.
            if (legacy != null) {
                LEGACY_ALIASES.forEach {
                    pm.setComponentEnabledSetting(
                        ComponentName(pkg, className(it)),
                        PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                        PackageManager.DONT_KILL_APP,
                    )
                }
            }
        }
    }
}
