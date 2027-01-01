package khaled.hassan.tune13

import khaled.hassan.tune13.data.crash.CrashReporter
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The wiring, not the field: that what the app records on the way through
 * actually reaches the JSON that leaves the phone.
 *
 * `CrashReportTest` proves the payload carries a breadcrumb it was handed.
 * This one proves the reporter hands it one - the gap that let `screen` and
 * `breadcrumbs` ship empty on every report, because nothing in the app ever
 * called `CrashReporter.screen` or `CrashReporter.breadcrumb`.
 */
class CrashBreadcrumbTest {

    private fun strings(array: JSONArray): List<String> =
        (0 until array.length()).map { array.getString(it) }

    @Test
    fun `a breadcrumb and the screen reach the payload that leaves the phone`() {
        CrashReporter.breadcrumb("playback started")
        CrashReporter.screen("route:Settings")

        val payload = CrashReporter.report(
            context = null,
            stack = "java.lang.IllegalStateException: boom\n\tat khaled.hassan.tune13.Probe.run(Probe.kt:1)",
        ).toJson()

        assertTrue(
            "the breadcrumb never reached the payload",
            strings(payload.getJSONArray("breadcrumbs")).contains("playback started"),
        )
        assertEquals("route:Settings", payload.getString("screen"))
        assertTrue(
            "the report is the allowed fields and nothing else",
            payload.keys().asSequence().toList().sorted() ==
                listOf(
                    "appVersion", "breadcrumbs", "device", "deviceClass",
                    "exitImportance", "exitPssMb", "exitRssMb",
                    "foreground", "freeMemoryMb", "heapUsedMb", "kind", "locale",
                    "memoryClassMb", "occurredAt", "osVersion", "screen",
                    "sessionAgeMs", "stack", "versionCode",
                ),
        )
    }
}
