// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.core.data.database.di

import dev.zacsweers.metro.BindingContainer
import dev.zacsweers.metro.ContributesTo
import dev.zacsweers.metro.Provides
import io.github.stslex.workeeper.core.core.di.AppScope
import io.github.stslex.workeeper.core.data.database.common.DatabaseAdmission

@BindingContainer
@ContributesTo(AppScope::class)
object AndroidDatabaseAdmissionBindings {
    @Provides
    fun provideDatabaseAdmission(): DatabaseAdmission = DatabaseAdmission.Unrestricted
}
