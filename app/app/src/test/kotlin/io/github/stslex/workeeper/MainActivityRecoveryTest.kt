// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import io.github.stslex.workeeper.di.AppGraph
import io.github.stslex.workeeper.di.AppGraphOwner
import io.github.stslex.workeeper.feature.recovery.RecoveryActivity
import io.github.stslex.workeeper.feature.recovery.RecoveryScenario
import io.github.stslex.workeeper.feature.recovery.domain.RestoreRecoveryCoordinator.PreflightOutcome
import io.github.stslex.workeeper.feature.recovery.domain.StartupCheck
import io.github.stslex.workeeper.feature.recovery.domain.StartupMigrationFailureReason
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.ExtendWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tech.apter.junit.jupiter.robolectric.RobolectricExtension

@ExtendWith(RobolectricExtension::class)
@Config(application = MainActivityRecoveryTest.Host::class, sdk = [33])
internal class MainActivityRecoveryTest {

    class Host : Application(), AppGraphOwner {
        override lateinit var appGraph: AppGraph
    }

    @Test
    fun interruptedRestoreWinsWhenMigrationAlsoRequiresRecovery() {
        val host = ApplicationProvider.getApplicationContext<Host>()
        val graph = mockk<AppGraph>(relaxed = true)
        every { graph.restoreRecoveryCoordinator.recoverySurfaceRequired } returns true
        every { graph.restoreRecoveryCoordinator.lastPreflightOutcome } returns PreflightOutcome.InterruptedRestore
        every { graph.startupMigrationCoordinator.lastDecision } returns
            StartupCheck.RouteToRecovery(StartupMigrationFailureReason.APP_DOWNGRADE)
        host.appGraph = graph

        Robolectric.buildActivity(MainActivity::class.java).use { controller ->
            val activity = controller.create().get()
            val intent = shadowOf(activity).nextStartedActivity
            assertEquals(RecoveryActivity::class.java.name, intent.component?.className)
            assertEquals(RecoveryScenario.InterruptedRestore, RecoveryScenario.fromIntent(intent))
            assertTrue(RecoveryScenario.allowsContinue(intent))
            assertTrue(activity.isFinishing)
        }
    }
}
