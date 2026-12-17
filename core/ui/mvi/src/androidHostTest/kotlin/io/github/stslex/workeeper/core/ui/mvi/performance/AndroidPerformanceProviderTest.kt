// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.core.ui.mvi.performance

import android.app.Activity
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import com.google.firebase.perf.application.FrameMetricsRecorder
import com.google.firebase.perf.metrics.FrameMetricsCalculator
import com.google.firebase.perf.metrics.Trace
import com.google.firebase.perf.util.Constants
import com.google.firebase.perf.util.Optional
import io.github.stslex.workeeper.core.core.logger.Log
import io.github.stslex.workeeper.core.ui.navigation.Screen
import io.mockk.every
import io.mockk.mockk
import io.mockk.verifyOrder
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.annotation.Config
import tech.apter.junit.jupiter.robolectric.RobolectricExtension

/**
 * Android keeps real Firebase. These cases prove it two ways: the platform actual the common
 * façade was built on IS the Firebase backend (not the iOS no-op), and the router and screen
 * adapter really delegate — driven through the public common façade against deterministic fakes,
 * with the production provider left untouched.
 */
@ExtendWith(RobolectricExtension::class)
@Config(sdk = [33])
@OptIn(ExperimentalTestApi::class)
internal class AndroidPerformanceProviderTest {

    private var wasLogging: Boolean = true

    @BeforeEach
    fun setUp() {
        wasLogging = Log.isLogging
        Log.isLogging = false
    }

    @AfterEach
    fun tearDown() {
        Log.isLogging = wasLogging
    }

    @Test
    fun theAndroidPlatformBackendIsTheFirebaseOneAndNotANoOp() {
        assertTrue(
            platformPerformanceBackend is FirebasePerformanceBackend,
            "the Android actual must stay the real Firebase backend; it resolved to " +
                "${platformPerformanceBackend::class.qualifiedName}",
        )
    }

    @Test
    fun theAndroidScreenAdapterKeepsTheFirebaseSinkByDefault() {
        assertSame(
            FirebaseScreenTraceSink,
            FirebaseScreenRenderAdapter(activity = null).sink,
            "the production screen adapter must record through FirebaseScreenRenderRecorder",
        )
    }

    @Test
    fun stoppingRenderingPublishesAvailableCountersBeforeStoppingTheTrace() {
        val screen = "Workout"
        val trace = mockk<Trace>(relaxed = true)
        val recorder = mockk<FrameMetricsRecorder>()
        every { recorder.stop() } returns Optional.of(FrameMetricsCalculator.PerfFrameMetrics(20, 4, 1))
        val backend = FirebaseScreenRenderRecorder
        fun register(fieldName: String, value: Any) {
            val field = backend.javaClass.getDeclaredField(fieldName).apply { isAccessible = true }
            val entries = field.get(backend)
            val put = entries.javaClass.getMethod("put", Any::class.java, Any::class.java)
            put.invoke(entries, screen, value)
        }
        register("traces", trace)
        register("recorders", recorder)
        try {
            FirebaseScreenRenderAdapter(activity = null).stop(screen)
            verifyOrder {
                recorder.stop()
                trace.putMetric(Constants.CounterNames.FRAMES_TOTAL.toString(), 20L)
                trace.putMetric(Constants.CounterNames.FRAMES_SLOW.toString(), 4L)
                trace.putMetric(Constants.CounterNames.FRAMES_FROZEN.toString(), 1L)
                trace.stop()
            }
        } finally {
            backend.clearAllTraces()
        }
    }

    @Test
    fun theScreenAdapterDelegatesStartAndStopAndCarriesTheActivity() {
        val sink = RecordingScreenTraceSink()
        val activity = Activity()

        val adapter = FirebaseScreenRenderAdapter(activity = activity, sink = sink)
        adapter.start("Home")
        adapter.stop("Home")

        assertEquals(listOf("start:Home", "stop:Home"), sink.calls)
        assertSame(
            activity,
            sink.startedWith,
            "the adapter must carry the composition's Activity through to the frame recorder",
        )
    }

    @Test
    fun theComposableAndroidScreenProviderKeepsTheFirebaseAdapter() = runComposeUiTest {
        var recorder: ScreenRenderRecorder? = null
        var compositionActivity: Activity? = null

        setContent {
            val current = rememberScreenRenderRecorder()
            val activity = LocalActivity.current ?: LocalContext.current as? Activity
            SideEffect {
                recorder = current
                compositionActivity = activity
            }
        }
        waitForIdle()

        val adapter = recorder as? FirebaseScreenRenderAdapter
            ?: error("the Android composable provider returned ${recorder?.let { it::class }}")
        val visibleActivity = checkNotNull(compositionActivity) {
            "the host composition did not expose an Activity"
        }
        assertSame(
            FirebaseScreenTraceSink,
            adapter.sink,
            "the actual composable provider must retain the Firebase screen sink",
        )
        val retainedActivity = FirebaseScreenRenderAdapter::class.java
            .getDeclaredField("activity")
            .apply { isAccessible = true }
            .get(adapter)
        assertSame(
            visibleActivity,
            retainedActivity,
            "the actual composable provider must retain the Activity visible to its composition",
        )
    }

    @Test
    fun unrelatedPlacementDoesNotFinishThePendingDestination() {
        val traces = RecordingTraceFactory()
        withFakeTraces(traces) {
            PerformanceMetricsRecorder.process(RecordAction.Navigation.NavTo(Screen.Settings::class))
            PerformanceMetricsRecorder.process(RecordAction.OnScreenPlaced(Screen.BottomBar.Home::class))
            assertTrue(traces.stopped.isEmpty())
            PerformanceMetricsRecorder.process(RecordAction.OnScreenPlaced(Screen.Settings::class))
            assertEquals(listOf("TTID_Settings"), traces.stopped)
        }
    }

    @Test
    fun recreationStartsAnotherActivityTraceWithoutRepeatingAppStartup() {
        val traces = RecordingTraceFactory()
        withFakeTraces(traces) {
            PerformanceMetricsRecorder.process(RecordAction.AppCreated)
            for (cold in listOf(true, false)) {
                PerformanceMetricsRecorder.process(RecordAction.ActivityCreated(coldStart = cold))
                PerformanceMetricsRecorder.process(RecordAction.OnScreenPlaced(Screen.BottomBar.Home::class))
                assertEquals(cold.toString(), traces.attributesOf("ActivityCreate_MainActivity")["coldStart"])
                if (cold) PerformanceMetricsRecorder.process(RecordAction.ClearTraces)
            }
            assertEquals(1, traces.created.count { it == "AppCreate_App" })
            assertEquals(1, traces.stopped.count { it == "AppCreate_App" })
            assertEquals(2, traces.created.count { it == "ActivityCreate_MainActivity" })
            assertEquals(2, traces.stopped.count { it == "ActivityCreate_MainActivity" })
        }
    }

    @Test
    fun theCommonFacadeRoutesEveryActionThroughTheAndroidFirebaseRouter() {
        val traces = RecordingTraceFactory()
        withFakeTraces(traces) {
            PerformanceMetricsRecorder.process(RecordAction.ActivityCreated(coldStart = true))
            PerformanceMetricsRecorder.process(RecordAction.AppCreated)
            PerformanceMetricsRecorder.process(
                RecordAction.Navigation.NavTo(Screen.BottomBar.Home::class),
            )

            assertEquals(
                listOf(
                    "ActivityCreate_MainActivity",
                    "AppCreate_App",
                    "TTID_Home",
                ),
                traces.created,
                "every action must map to its current trace name",
            )
            assertEquals(
                mapOf("coldStart" to "true"),
                traces.attributesOf("ActivityCreate_MainActivity"),
                "ActivityCreated must still carry the coldStart attribute",
            )
            assertEquals(
                mapOf("navType" to "nav_to"),
                traces.attributesOf("TTID_Home"),
                "a NavTo must still carry navType=nav_to",
            )

            PerformanceMetricsRecorder.process(
                RecordAction.OnScreenPlaced(Screen.BottomBar.Home::class),
            )
            assertEquals(
                listOf("TTID_Home", "AppCreate_App", "ActivityCreate_MainActivity"),
                traces.stopped,
                "OnScreenPlaced stops the matching TTID first, then the App and Activity create " +
                    "traces, in that order",
            )
        }
    }

    @Test
    fun supersedingNavigationAbortsOnlyThePendingTrace() {
        val traces = RecordingTraceFactory()
        withFakeTraces(traces) {
            PerformanceMetricsRecorder.process(RecordAction.Navigation.NavTo(Screen.BottomBar.Home::class))
            PerformanceMetricsRecorder.process(RecordAction.Navigation.NavTo(Screen.Settings::class))

            assertEquals(listOf("TTID_Home", "TTID_Settings"), traces.created)
            assertEquals(listOf("TTID_Home"), traces.stopped)
            assertEquals("true", traces.attributesOf("TTID_Home")["aborted"])

            PerformanceMetricsRecorder.process(RecordAction.OnScreenPlaced(Screen.Settings::class))
            assertEquals(listOf("TTID_Home", "TTID_Settings"), traces.stopped)
            assertTrue("aborted" !in traces.attributesOf("TTID_Settings"))
        }
    }

    @Test
    fun replaceToCarriesTheReplaceNavType() {
        val traces = RecordingTraceFactory()
        withFakeTraces(traces) {
            PerformanceMetricsRecorder.process(
                RecordAction.Navigation.ReplaceTo(Screen.BottomBar.Home::class),
            )

            assertEquals(mapOf("navType" to "replace"), traces.attributesOf("TTID_Home"))
        }
    }

    @Test
    fun appCreationStaysSingleShotAndClearTracesResetsIt() {
        val traces = RecordingTraceFactory()
        withFakeTraces(traces) {
            PerformanceMetricsRecorder.process(RecordAction.AppCreated)
            PerformanceMetricsRecorder.process(RecordAction.AppCreated)
            assertEquals(
                listOf("AppCreate_App"),
                traces.created,
                "AppCreate is single-shot: a second AppCreated must not open a second trace",
            )

            PerformanceMetricsRecorder.process(RecordAction.ClearTraces)
            PerformanceMetricsRecorder.process(RecordAction.AppCreated)
            assertEquals(
                listOf("AppCreate_App", "AppCreate_App"),
                traces.created,
                "ClearTraces resets the single-shot latch, as it does today",
            )
        }
    }

    private fun <T> withFakeTraces(
        traces: PerfTraceFactory,
        block: () -> T,
    ): T {
        val backend = platformPerformanceBackend as? FirebasePerformanceBackend
            ?: error("Android platform backend is not Firebase-backed")
        return backend.withTraceFactoryForTest(traces, block)
    }
}

private class RecordingScreenTraceSink : ScreenTraceSink {

    val calls = mutableListOf<String>()
    var startedWith: Activity? = null
        private set

    override fun start(screenName: String, activity: Activity?) {
        startedWith = activity
        calls += "start:$screenName"
    }

    override fun stop(screenName: String) {
        calls += "stop:$screenName"
    }
}

/** Stands in for Firebase `Trace.create`, so no network or Firebase app is involved. */
private class RecordingTraceFactory : PerfTraceFactory {

    val created = mutableListOf<String>()
    val stopped = mutableListOf<String>()
    private val attributes = mutableMapOf<String, MutableMap<String, String>>()

    fun attributesOf(name: String): Map<String, String> = attributes[name].orEmpty()

    override fun create(name: String): PerfTrace {
        created += name
        val attrs = attributes.getOrPut(name) { mutableMapOf() }
        return object : PerfTrace {
            override fun putAttribute(key: String, value: String) {
                attrs[key] = value
            }

            override fun start() = Unit

            override fun stop() {
                stopped += name
            }
        }
    }
}
