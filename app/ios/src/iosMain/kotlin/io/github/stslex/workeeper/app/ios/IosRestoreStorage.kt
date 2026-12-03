// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.app.ios

import io.github.stslex.workeeper.core.data.backup.api.restore.InstallEpochSource
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreStateRepository
import io.github.stslex.workeeper.core.data.dataStore.core.IosDataStorePathResolver
import io.github.stslex.workeeper.core.data.dataStore.restore.PreferencesRestoreJournal

internal class IosRestoreStorage(
    val epochs: InstallEpochSource = buildIosInstallEpochSource(),
    val journal: PreferencesRestoreJournal = PreferencesRestoreJournal(IosDataStorePathResolver(), epochs),
    val protocol: RestoreStateRepository = journal,
    val files: IosRestoreFiles = IosRestoreFiles { checkNotNull(installEpochApplicationSupport().path) },
)
