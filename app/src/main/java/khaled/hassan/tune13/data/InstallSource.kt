package khaled.hassan.tune13.data

import android.content.Context
import android.os.Build

/**
 * Which store, if any, installed this copy of the app.
 *
 * Two decisions in the app are not the same decision on Play as they are on a
 * sideloaded build: Android's battery-optimisation question (Play restricts the
 * direct request to a short list of app types, and a music player is not on it)
 * and the in-app updater (Play forbids an app distributed through it from
 * updating itself by any other route). Both of them need the same answer, so it
 * is asked in one place.
 *
 * Read through the package manager rather than guessed from a build flag: the
 * same APK can be installed from either place, and the build that ships to
 * GitHub is the build that would be uploaded to Play.
 */
object InstallSource {

    private const val PLAY_STORE = "com.android.vending"

    /** True when Play installed this copy, false for a sideload, an OEM store or an unknown source. */
    fun fromPlay(context: Context): Boolean = installerPackage(context) == PLAY_STORE

    private fun installerPackage(context: Context): String? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            context.packageManager.getInstallSourceInfo(context.packageName).installingPackageName
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getInstallerPackageName(context.packageName)
        }
    }.getOrNull()
}
