package khaled.hassan.tune13

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.webkit.CookieManager
import android.webkit.WebView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import khaled.hassan.tune13.auth.BrowserSession
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * The invariant the sign-in screen exists for: a Google session lives in the
 * encrypted store, and nowhere else.
 *
 * The in-app browser is a WebView, and a WebView keeps cookies in a plain SQLite
 * file (`app_webview/.../Cookies`). Signing in therefore used to leave two
 * copies of the same session on the phone — one encrypted, one not — and the
 * unencrypted one outlived the screen that needed it. `BrowserSession` installs
 * an account's cookies for a channel switch and `MainActivity.closeBrowser` /
 * `MainViewModel.commitWebSession` take them back out when the overlay closes.
 *
 * This runs on a device because a cookie jar is a device thing: there is no
 * WebView provider in a JVM test, and the at-rest half can only be read from
 * the app's own data directory. No account and no network are needed — the
 * cookies below are made up, and what is asserted is where they end up.
 */
@RunWith(AndroidJUnit4::class)
// Test names are camel case rather than backticked sentences on purpose: this
// app's minSdk is 26, and D8 refuses a class file whose SimpleName contains
// spaces below DEX version 040 ("Space characters in SimpleName ... are not
// allowed prior to DEX version 040"), so a backticked name does not build.
class SignInCookieJarTest {

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var cookies: CookieManager

    /** A value nothing else would contain, so finding it anywhere is this test's doing. */
    private val secret = "tune13-cookie-check-7f3a"

    private val installed = "SID=abc123; SAPISID=$secret; HSID=def456"

    @Before
    fun openTheJar() {
        // A jar needs the WebView provider loaded, and loading it needs a
        // WebView: one built and thrown away on the main thread is the cheapest
        // way to be sure the manager below is the real one and not a stub.
        runCatching {
            InstrumentationRegistry.getInstrumentation().runOnMainSync { WebView(context).destroy() }
        }
        val manager = runCatching { CookieManager.getInstance() }.getOrNull()
        assumeTrue("this device has no WebView provider to keep cookies in", manager != null)
        cookies = manager!!
        cookies.setAcceptCookie(true)
        // A jar left behind by an earlier test would make the assertions lie.
        BrowserSession.clearGoogleCookies()
    }

    @After
    fun leaveNothingBehind() {
        if (this::cookies.isInitialized) BrowserSession.clearGoogleCookies()
    }

    @Test
    // The jar holds the session while the sign-in screen is open.
    fun jarHoldsTheSessionWhileTheSignInScreenIsOpen() {
        // The other half of the assertion below: without this, "nothing is left"
        // would also pass if nothing had ever been installed.
        BrowserSession.installGoogleCookies(installed)

        assertTrue("the install never reached the jar", header("https://music.youtube.com").contains(secret))
    }

    @Test
    // Closing the sign-in screen leaves nothing the browser would still send.
    fun closingTheSignInScreenLeavesNothingTheBrowserWouldStillSend() {
        BrowserSession.installGoogleCookies(installed)
        BrowserSession.clearGoogleCookies()

        GOOGLE_ORIGINS.forEach { origin ->
            val jar = header(origin)
            assertFalse("$origin still sends $jar", jar.contains(secret))
            assertFalse("$origin still sends $jar", jar.contains("SAPISID=") || jar.contains("HSID=") || jar.contains("SID="))
        }
    }

    @Test
    // Nothing Google-shaped is left with a value in the cookie database.
    fun nothingGoogleShapedIsLeftWithAValueInTheCookieDatabase() {
        BrowserSession.installGoogleCookies(installed)
        BrowserSession.clearGoogleCookies()

        val store = snapshotOfCookieStore()
        assumeTrue("this device's WebView keeps no cookie file to read", store != null)

        val live = SQLiteDatabase.openDatabase(store!!.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery(
                "select host_key, name from cookies " +
                    "where value <> '' and (host_key like '%google.com' or host_key like '%youtube.com')",
                null,
            ).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) add("${cursor.getString(0)} ${cursor.getString(1)}")
                }
            }
        }

        assertTrue("the plain cookie store still holds a live Google session: $live", live.isEmpty())
    }

    private fun header(origin: String): String = cookies.getCookie(origin).orEmpty()

    /**
     * A copy of the WebView's cookie database, with its write-ahead log.
     *
     * Copied rather than opened in place: the WebView keeps the file open for
     * the life of the process, and a reader on the original can be refused.
     * Null when the device keeps no such file, which is a different fact from
     * an empty one and is reported by the caller as a skip.
     */
    private fun snapshotOfCookieStore(): File? {
        val source = listOf("app_webview/Default/Cookies", "app_webview/Cookies")
            .map { File(context.dataDir, it) }
            .firstOrNull { it.isFile }
            ?: return null
        val folder = File(context.cacheDir, "cookie-check").apply {
            deleteRecursively()
            mkdirs()
        }
        val copy = File(folder, "Cookies")
        source.copyTo(copy, overwrite = true)
        listOf("-wal", "-shm").forEach { suffix ->
            File(source.path + suffix).takeIf { it.isFile }?.copyTo(File(copy.path + suffix), overwrite = true)
        }
        return copy
    }

    private companion object {
        /** Every origin `BrowserSession` writes an account's cookies to, and clears. */
        val GOOGLE_ORIGINS = listOf(
            "https://music.youtube.com",
            "https://www.youtube.com",
            "https://youtube.com",
            "https://accounts.google.com",
            "https://www.google.com",
            "https://google.com",
        )
    }
}
