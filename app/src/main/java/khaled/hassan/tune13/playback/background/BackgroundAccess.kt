package khaled.hassan.tune13.playback.background

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import khaled.hassan.tune13.data.InstallSource

/**
 * What the phone's own battery settings let Tune 13 do once the screen is off,
 * and the pages where only the listener can change it.
 *
 * The failure this exists for is the quietest one the app has: a few minutes
 * after the screen goes dark the system freezes the process or refuses its
 * wakelocks, the decoder runs out of what it had buffered, and the music stops
 * with the notification still saying it plays. Nothing inside the app can
 * prevent that — the limit belongs to the phone, not to the app, and on most
 * makers' phones there is a second one of theirs stacked on top of Android's —
 * so the most it can do is say plainly what is in the way and open the page
 * that lifts it.
 *
 * Asking, never switching: an app may not grant itself any of this, and one
 * that could would be doing it without the listener knowing.
 *
 * [LockScreenAccess][khaled.hassan.tune13.ui.lockscreen.LockScreenAccess] asks
 * the neighbouring question — whether the player may stand over the keyguard —
 * and the two share a maker's list only by coincidence: MIUI's autostart list
 * and its lock-screen app-ops are separate switches on the same page.
 */
internal object BackgroundAccess {

    /** What the listener can do next, in the order [read] decides it. */
    enum class Step {
        /** Background use is restricted outright: only the app's own page lifts that. */
        APP_SETTINGS,

        /** Android's battery optimisation is on: it has a question of its own for that. */
        ALLOW,

        /** Android sets no limit. The maker may still have one — see [hasPhonePage]. */
        NONE,
    }

    /**
     * The step [read] would take, from the two facts it reads. Split out so the
     * order can be tested without a phone: a restricted app is told about that
     * first even while optimisation is also on, because lifting optimisation
     * alone leaves the restriction in place and the row would then look done
     * while the music still stopped.
     */
    fun nextStep(restricted: Boolean, exempt: Boolean): Step = when {
        restricted -> Step.APP_SETTINGS
        !exempt -> Step.ALLOW
        else -> Step.NONE
    }

    /** The step this phone is on now. Never throws: a hidden setting reads as no limit. */
    fun read(context: Context): Step = runCatching {
        val restricted = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
            context.getSystemService(ActivityManager::class.java).isBackgroundRestricted
        val exempt = context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName)
        nextStep(restricted, exempt)
    }.getOrDefault(Step.NONE)

    /** A car has no such pages for the driver to open while it drives. */
    fun isOffered(context: Context): Boolean =
        !context.packageManager.hasSystemFeature(PackageManager.FEATURE_AUTOMOTIVE)

    /**
     * The maker's own pages for background use, likeliest first.
     *
     * None of these are documented by the makers and they move between ROM
     * versions, which is why [openPhonePage] tries them in turn and falls back
     * to the app's own page rather than trusting one name. Only the makers
     * whose ROMs are known to stop music in the background are listed: on a
     * phone that keeps playing, a page that leads nowhere is worse than none.
     */
    fun phonePages(manufacturer: String): List<Pair<String, String>> =
        when (manufacturer.trim().lowercase()) {
            "vivo", "iqoo" -> listOf(
                "com.vivo.permissionmanager" to "com.vivo.permissionmanager.activity.BgStartUpManagerActivity",
                "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity",
                "com.iqoo.secure" to "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager",
            )
            "xiaomi", "redmi", "poco" -> listOf(
                "com.miui.securitycenter" to "com.miui.permcenter.autostart.AutoStartManagementActivity",
            )
            "oppo", "realme" -> OPPO_PAGES
            "oneplus" -> listOf(
                "com.oneplus.security" to "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity",
            ) + OPPO_PAGES
            "huawei", "honor" -> listOf(
                "com.huawei.systemmanager" to "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity",
                "com.huawei.systemmanager" to "com.huawei.systemmanager.optimize.process.ProtectActivity",
            )
            else -> emptyList()
        }

    private val OPPO_PAGES = listOf(
        "com.coloros.safecenter" to "com.coloros.safecenter.permission.startup.StartupAppListActivity",
        "com.oppo.safe" to "com.oppo.safe.permission.startup.StartupAppListActivity",
        "com.coloros.safecenter" to "com.coloros.safecenter.startupapp.StartupAppListActivity",
    )

    /** Whether this phone has a page of its own besides the app's in Android's settings. */
    fun hasPhonePage(): Boolean = phonePages(Build.MANUFACTURER.orEmpty()).isNotEmpty()

    /**
     * Opens the page for the step this phone is on now, so each tap moves the
     * listener one step along instead of to a list they then have to search.
     */
    fun openNextMissing(context: Context) {
        when (read(context)) {
            Step.APP_SETTINGS -> openPhonePage(context)
            Step.ALLOW -> ask(context)
            // Android sets no limit; what is left is the maker's list, if there is one.
            Step.NONE -> openPhonePage(context)
        }
    }

    /**
     * Android's own question: "let it run in the background?".
     *
     * A sideloaded build asks it directly, which is the one tap this switch
     * deserves. Play restricts that direct request to a short list of app types
     * and a music player is not on it, so a copy that came from Play opens the
     * system's own list of apps instead and the listener finds Tune 13 there.
     * The switch is the same switch; only the page it is on differs.
     */
    @SuppressLint("BatteryLife") // Playing music with the screen off is the app's whole purpose.
    fun ask(context: Context) {
        val question = if (InstallSource.fromPlay(context)) {
            Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
        } else {
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, packageUri(context))
        }
        if (!open(context, question)) openAppSettings(context)
    }

    /** The maker's list, tried in turn; the app's own page when none of them is there. */
    fun openPhonePage(context: Context) {
        val opened = phonePages(Build.MANUFACTURER.orEmpty()).any { (owner, page) ->
            open(context, Intent().setComponent(ComponentName(owner, page)))
        }
        if (!opened) openAppSettings(context)
    }

    fun openAppSettings(context: Context) {
        if (!open(context, Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, packageUri(context)))) {
            open(context, Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun packageUri(context: Context) = Uri.fromParts("package", context.packageName, null)

    /**
     * Tried, not looked up first: Android hides other apps' pages from a lookup,
     * so a maker's page that exists reads as missing until it is asked to open.
     */
    private fun open(context: Context, intent: Intent): Boolean = try {
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (_: ActivityNotFoundException) {
        false
    } catch (_: SecurityException) {
        false
    }
}
