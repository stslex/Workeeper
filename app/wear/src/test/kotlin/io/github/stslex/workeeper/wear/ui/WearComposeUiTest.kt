package io.github.stslex.workeeper.wear.ui

import android.content.pm.ActivityInfo
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalTestApi::class)
internal fun runWearComposeUiTest(block: suspend ComposeUiTest.() -> Unit) {
    val app = RuntimeEnvironment.getApplication()
    val host = ActivityInfo().apply {
        name = ComponentActivity::class.java.name
        packageName = app.packageName
        applicationInfo = app.applicationInfo
        exported = true
        theme = android.R.style.Theme_Material_Light_NoActionBar
    }
    shadowOf(app.packageManager).addOrUpdateActivity(host)
    runComposeUiTest(block = block)
}
