// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper

import io.github.stslex.workeeper.core.core.logger.FirebaseAnalyticsHolder
import io.github.stslex.workeeper.core.core.logger.FirebaseCrashlyticsHolder
import io.github.stslex.workeeper.core.core.logger.FirebaseEvent
import io.github.stslex.workeeper.core.core.logger.telemetryDedupeKey
import kotlin.test.Test
import kotlin.test.assertEquals

class IosTelemetryTest {

    @Test
    fun loggingWithoutASinkLeavesPayloadsUnread() {
        var reads = 0
        val params = object : AbstractMap<String, String>() {
            override val entries: Set<Map.Entry<String, String>>
                get() {
                    reads++
                    return mapOf("field" to "value").entries
                }
        }
        val exception = object : Exception() {
            override val message: String
                get() {
                    reads++
                    return "test"
                }
        }

        FirebaseAnalyticsHolder.log(FirebaseEvent.Common("test", params))
        FirebaseCrashlyticsHolder.initialize()
        FirebaseCrashlyticsHolder.log("test")
        FirebaseCrashlyticsHolder.log("test", telemetryDedupeKey("key"))
        FirebaseCrashlyticsHolder.recordException(exception, "test")

        assertEquals(0, reads)
    }
}
