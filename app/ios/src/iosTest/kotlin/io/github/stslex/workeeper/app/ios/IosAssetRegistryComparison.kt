// SPDX-License-Identifier: GPL-3.0-only
package io.github.stslex.workeeper.app.ios

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringSetPreferencesKey
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreOwnerId
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreProtocolRead
import io.github.stslex.workeeper.core.data.backup.api.restore.RestoreSourceRef
import io.github.stslex.workeeper.core.data.backup.api.restore.UndoRef
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import okio.ByteString
import okio.FileSystem
import okio.Path.Companion.toPath
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val ownerRegistry = stringSetPreferencesKey("restore_protocol_local_asset_owners")
private const val INVALID_OWNER = "not-a-restore-owner"

internal suspend fun compareRegistryCleanup(runtime: (IosRestoreTestSandbox) -> IosRuntime) {
    val sandbox = IosRestoreTestSandbox()
    try {
        sandbox.create()
        withContext(Dispatchers.IO) {
            val database = sandbox.open(true)
            try {
                sandbox.seed(database, "Local training")
            } finally {
                database.close()
            }
        }
        val owners = listOf(newRestoreOwner(), newRestoreOwner())
        owners.forEach { sandbox.journal.registerAssets(it) }
        val registered = sandbox.store.data.first()
        val snapshot = sandbox.snapshot("Unrelated source")
        val verified = sandbox.files.staged(RestoreSourceRef(owners.first()))
        val other = sandbox.files.staged(RestoreSourceRef(owners.last()))
        val inputs = RegistryInputs(owners, registered, snapshot)
        val valid = owners.map { it.value }.toSet()
        val mixed = setOf(owners.first().value, INVALID_OWNER)
        val filesBefore = sandbox.prepareRegistry(inputs, valid)
        assertNotNull(filesBefore[verified])
        assertNotNull(filesBefore[other])
        for (registry in listOf(valid, mixed)) {
            val expectedFiles = if (registry == valid) filesBefore - verified - other else filesBefore - verified
            val expectedPrefs = (registered.asMap() - ownerRegistry).toMutableMap()
            if (registry == mixed) expectedPrefs[ownerRegistry] = setOf(INVALID_OWNER)
            val observations = sandbox.observeCleanup(inputs, registry, filesBefore, runtime(sandbox))
            val verifiedOwners = owners.filter { it.value in registry }.toSet()
            for (sample in observations) {
                sample.assertCleanup(verified, expectedFiles, expectedPrefs, verifiedOwners)
            }
        }
    } finally {
        sandbox.close()
    }
}

private fun CleanupObservation.assertCleanup(
    verified: String,
    expectedFiles: Map<String, ByteString>,
    expectedPrefs: Map<Preferences.Key<*>, Any>,
    verifiedOwners: Set<RestoreOwnerId>,
) {
    assertFalse(
        verified in images,
        "Malformed cleanup owner prevented reclaiming a separate verified orphan. $this",
    )
    assertEquals(expectedFiles, images, phase.name)
    assertEquals(expectedPrefs, prefs.asMap(), phase.name)
    assertNull(sweepFailure, phase.name)
    if (phase == RegistryPhase.Sweep) {
        assertEquals(verifiedOwners, removed.toSet())
    }
}

private data class RegistryInputs(val owners: List<RestoreOwnerId>, val registered: Preferences, val snapshot: String)

private enum class RegistryPhase { Startup, Retry, Sweep }

private data class CleanupObservation(
    val phase: RegistryPhase,
    val generation: Int,
    val training: String?,
    val prefs: Preferences,
    val images: Map<String, ByteString>,
    val sweepFailure: String?,
    val removed: List<RestoreOwnerId>,
)

private suspend fun IosRestoreTestSandbox.prepareRegistry(
    inputs: RegistryInputs,
    raw: Set<String>,
): Map<String, ByteString> {
    val installed = store.edit { it[ownerRegistry] = raw }
    assertEquals(inputs.registered.asMap() + kotlin.Pair(ownerRegistry, raw), installed.asMap())
    withContext(Dispatchers.IO) {
        for (owner in inputs.owners) {
            val ref = RestoreSourceRef(owner)
            if (!files.existingAsset(files.staged(ref))) files.stage(inputs.snapshot, ref)
        }
    }
    return assetImages()
}

private suspend fun IosRestoreTestSandbox.assetImages(): Map<String, ByteString> = withContext(Dispatchers.IO) {
    val fs = FileSystem.SYSTEM
    fs.list(files.assets.toPath()).associate { path -> path.name to fs.read(path) { readByteString().sha256() } }
}

internal suspend fun IosRestoreTestSandbox.verifyRejectedStaging(
    prior: UndoRef,
    incoming: String,
    reject: suspend () -> RestoreOwnerId,
) {
    val filesBefore = assetImages()
    assertNotNull(filesBefore[incoming])
    assertTrue(filesBefore.keys.none { it.startsWith("staged_restore_") })
    val prefsBefore = store.data.first()
    assertEquals(setOf(prior.owner.value), prefsBefore[ownerRegistry])
    repeat(2) {
        val rejected = reject()
        assertEquals(filesBefore, assetImages(), "Unreclaimed files after rejecting $rejected")
        assertEquals(prefsBefore, store.data.first())
    }

    val unregistered = RestoreSourceRef(newRestoreOwner())
    withContext(Dispatchers.IO) { files.stage(incoming, unregistered) }
    val withUnregistered = filesBefore + (files.staged(unregistered) to filesBefore.getValue(incoming))
    val unsafeLock = files.assets.toPath() / "validation_${prior.owner}.db.lck"
    withContext(Dispatchers.IO) { FileSystem.SYSTEM.createDirectory(unsafeLock) }
    try {
        val outstanding = reject()
        assertTrue(outstanding.value in store.data.first()[ownerRegistry].orEmpty())
        assertTrue(withContext(Dispatchers.IO) { FileSystem.SYSTEM.metadata(unsafeLock).isDirectory })
    } finally {
        withContext(Dispatchers.IO) { FileSystem.SYSTEM.delete(unsafeLock) }
    }
    reject()
    assertEquals(withUnregistered, assetImages())
    assertEquals(prefsBefore, store.data.first())
}

private suspend fun IosRestoreTestSandbox.observeCleanup(
    inputs: RegistryInputs,
    registry: Set<String>,
    filesBefore: Map<String, ByteString>,
    runtime: IosRuntime,
): List<CleanupObservation> {
    val observations = mutableListOf<CleanupObservation>()
    try {
        for (phase in RegistryPhase.entries) {
            assertEquals(filesBefore, prepareRegistry(inputs, registry))
            val removals = mutableListOf<RestoreOwnerId>()
            val failure = when (phase) {
                RegistryPhase.Startup -> {
                    runtime.start().join()
                    null
                }
                RegistryPhase.Retry -> {
                    runtime.openRecovery(assertNotNull(runtime.currentId()))
                    assertNull(runtime.currentId())
                    runtime.retry().join()
                    null
                }
                RegistryPhase.Sweep -> withContext(Dispatchers.IO) {
                    runCatching {
                        journal.sweepUnusedAssets { owner, keepUndo ->
                            removals += owner
                            files.removeUnused(owner, keepUndo)
                        }
                    }.exceptionOrNull()
                }
            }
            val id = assertNotNull(runtime.currentId(), phase.name)
            assertNull(runtime.problem.value, phase.name)
            val grant = assertNotNull(runtime.admitUiGeneration(id), phase.name)
            try {
                runtime.resolve()
            } finally {
                runtime.releaseUiGeneration(grant)
            }
            val training = runtime.withDatabase { it.trainingDao.getById(row)?.name }
            assertEquals("Local training", training, phase.name)
            val protocol = assertIs<RestoreProtocolRead.Current>(journal.readProtocol()).state
            assertNull(protocol.attempt)
            assertNull(protocol.activeUndo)
            assertNull(protocol.terminalOutbox)
            val observation = CleanupObservation(
                phase,
                id,
                training,
                store.data.first(),
                assetImages(),
                failure?.toString(),
                removals,
            )
            println("Registry $registry: $observation")
            observations += observation
        }
        return observations
    } finally {
        runtime.dispose().join()
    }
}
