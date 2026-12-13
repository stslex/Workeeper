// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.core.data.backup.scheduling

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import dev.zacsweers.metro.ContributesBinding
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import io.github.stslex.workeeper.core.core.di.AppScope
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreRecoveryFiles
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreStateRepository
import io.github.stslex.workeeper.core.data.dataStore.core.DataStoreProviderFactory
import io.github.stslex.workeeper.core.data.dataStore.restore.PreferencesRestoreJournal
import io.github.stslex.workeeper.core.data.dataStore.restore.RESTORE_STATE_PREFERENCES

@ContributesBinding(AppScope::class)
@SingleIn(AppScope::class)
class RestoreStateRepositoryImpl internal constructor(
    dataStore: DataStore<Preferences>,
    recoveryFiles: RestoreRecoveryFiles,
) : RestoreStateRepository by PreferencesRestoreJournal(dataStore, recoveryFiles) {

    @Inject
    constructor(
        storeFactory: DataStoreProviderFactory,
        recoveryFiles: RestoreRecoveryFiles,
    ) : this(storeFactory.create(RESTORE_STATE_PREFERENCES).dataStore, recoveryFiles)
}
