// SPDX-License-Identifier: GPL-3.0-only
import kotlin.test.Test
import kotlin.test.assertFailsWith

class PlatformContractsTest {
    private val applicationId = "io.github.stslex.workeeper.dev"
    private val watch = """<uses-feature a:name="android.hardware.type.watch"/>"""
    private val camera = """<uses-feature a:name="android.hardware.camera" a:required="false"/>"""

    private fun manifest(features: String, expectedWatch: Boolean, id: String = applicationId) {
        checkManifest(
            """<manifest xmlns:a="http://schemas.android.com/apk/res/android" package="$id">$features</manifest>""",
            applicationId,
            expectedWatch,
        )
    }

    @Test
    fun rejectsMismatchedApplicationAndSwappedRoles() {
        manifest(camera, false)
        manifest(watch, true)
        assertFailsWith<IllegalStateException> { manifest(camera, true) }
        assertFailsWith<IllegalStateException> { manifest(watch, false) }
        assertFailsWith<IllegalStateException> { manifest(watch.replace("/>", """ a:required="false"/>"""), true) }
        assertFailsWith<IllegalStateException> { manifest(watch, true, applicationId.removeSuffix(".dev")) }
    }

    @Test
    fun rejectsForeignManifestAndFeatureNamespaces() {
        assertFailsWith<IllegalStateException> {
            manifest(watch.replace("<uses-feature", """<uses-feature xmlns="urn:other""""), true)
        }
        assertFailsWith<IllegalStateException> {
            val xml = """
                <manifest xmlns="urn:other" xmlns:a="http://schemas.android.com/apk/res/android" package="$applicationId">
                    <uses-feature xmlns="" a:name="android.hardware.type.watch"/>
                </manifest>
            """.trimIndent()
            checkManifest(xml, applicationId, true)
        }
    }

    @Test
    fun requiresAnExplicitOptOutAndRejectsRequiredCameraFeatures() {
        listOf(
            "",
            camera.replace("false", "true"),
            camera.replace(""" a:required="false"""", ""),
            camera + """<uses-feature a:name="android.hardware.camera.front"/>""",
        ).forEach { features -> assertFailsWith<IllegalStateException> { manifest(features, false) } }
    }

    @Test
    fun rejectsExecutableTelemetrySinks() {
        val source = """
            package io.github.stslex.workeeper.core.core.logger
            actual object Probe { actual fun record(name: String) = Unit }
        """.trimIndent()
        verifyNoIosSink("Probe", source)
        assertFailsWith<IllegalStateException> { verifyNoIosSink("Probe", source.replace("Unit", "forward(name)")) }
        assertFailsWith<IllegalStateException> { verifyNoIosSink("Probe", source.replace("}", "init { publish() } }")) }
    }
}
