package io.github.stslex.workeeper

import java.util.UUID

/** Pure parser and validator for two-process `IosInstallEpoch` simulator relaunch receipts. */
object IosInstallEpochReceipts {

    const val IDENTITY =
        "io.github.stslex.workeeper.app.ios.IosInstallEpochSourceTest.publicSourceUsesExcludedInstallationDirectory"
    const val RECEIPT_PREFIX = "WORKEEPER_INSTALL_EPOCH_RECEIPT "

    private val runLineRegex = Regex("""^\[ RUN\s+\] (\S+)\s*$""", RegexOption.MULTILINE)
    private val okLineRegex = Regex("""^\[\s+OK\s+\] (\S+)(?:\s+.*)?$""", RegexOption.MULTILINE)
    private val failedLineRegex = Regex("""^\[\s*FAILED\s*\]""", RegexOption.MULTILINE)
    private val sha256HexRegex = Regex("""^[0-9a-f]{64}$""")

    /** Captured output and timing for one sequential `xcrun simctl spawn` execution. */
    data class LaunchEvidence(
        val launchId: String,
        val startedNs: Long,
        val endedNs: Long,
        val exitCode: Int,
        val binarySha256: String,
        val logText: String,
    )

    /** Parses the exact single KTest case log and extracts its structured storage receipt JSON. */
    fun parseSingleCaseReceipt(logText: String): Map<String, Any?> {
        val started = runLineRegex.findAll(logText).map { it.groupValues[1] }.toList()
        val passed = okLineRegex.findAll(logText).map { it.groupValues[1] }.toList()
        require(started == listOf(IDENTITY) && passed == listOf(IDENTITY)) {
            "installation epoch relaunch: expected exactly one started and passing case (started=$started, passed=$passed)"
        }
        require(!failedLineRegex.containsMatchIn(logText)) {
            "installation epoch relaunch: a Native case failed"
        }
        val receiptLines = logText.lineSequence()
            .filter { it.startsWith(RECEIPT_PREFIX) }
            .map { it.substring(RECEIPT_PREFIX.length) }
            .toList()
        require(receiptLines.size == 1) {
            "installation epoch relaunch: expected exactly one storage receipt, found ${receiptLines.size}"
        }
        val parsed = StrictJson.parse(receiptLines.single()) as? Map<*, *>
            ?: throw IllegalArgumentException("installation epoch relaunch: receipt is not a JSON object")
        return parsed.entries.associate { (key, value) ->
            (key as? String ?: throw IllegalArgumentException("installation epoch relaunch: non-string key")) to value
        }
    }

    /** Validates two sequential process launches on the same owned simulator and returns a summary line. */
    fun validateRelaunch(
        simulator: String,
        nonce: String,
        expectedBinarySha256: String,
        launches: List<LaunchEvidence>,
    ): String {
        require(launches.size == 2) {
            "installation epoch relaunch: expected 2 launches, got ${launches.size}"
        }
        var previousEndNs = 0L
        val parsedStorages = launches.mapIndexed { index, launch ->
            val label = "launch ${index + 1}"
            require(launch.exitCode == 0) {
                "installation epoch relaunch: $label failed with exit ${launch.exitCode}"
            }
            require(launch.startedNs >= previousEndNs && launch.endedNs >= launch.startedNs) {
                "installation epoch relaunch: $label has overlapping or invalid timestamps"
            }
            require(launch.binarySha256 == expectedBinarySha256) {
                "installation epoch relaunch: $label used a different executable"
            }
            val storage = parseSingleCaseReceipt(launch.logText)
            validateSingleStorage(label, simulator, nonce, launch.launchId, storage)
            previousEndNs = launch.endedNs
            storage
        }

        val first = parsedStorages[0]
        val second = parsedStorages[1]
        require(launches[0].launchId != launches[1].launchId) {
            "installation epoch relaunch: reused launch ID"
        }
        require(first["pid"] != second["pid"]) {
            "installation epoch relaunch: reused process ID"
        }
        for (key in listOf("nonce", "expected_udid", "actual_udid", "path", "sha256")) {
            require(first[key] == second[key]) {
                "installation epoch relaunch: relaunch changed $key (${first[key]} vs ${second[key]})"
            }
        }
        return "two exited Native processes, two exact passing cases, matching owned path and digest"
    }

    private fun validateSingleStorage(
        label: String,
        simulator: String,
        nonce: String,
        launchId: String,
        storage: Map<String, Any?>,
    ) {
        require(storage["nonce"] == nonce) {
            "installation epoch relaunch: $label reused a different run nonce"
        }
        val parsedUuid = runCatching { UUID.fromString(launchId).toString() }.getOrNull()
        require(storage["launch"] == launchId && parsedUuid.equals(launchId, ignoreCase = true)) {
            "installation epoch relaunch: $label has incorrect launch ID"
        }
        require(storage["expected_udid"] == simulator && storage["actual_udid"] == simulator) {
            "installation epoch relaunch: $label simulator UUID mismatch"
        }
        val pid = (storage["pid"] as? Number)?.toLong() ?: -1L
        require(pid > 0L) {
            "installation epoch relaunch: $label has invalid process ID ${storage["pid"]}"
        }
        require(storage["io_main"] == false) {
            "installation epoch relaunch: $label did not prove off-Main I/O"
        }
        val location = storage["path"] as? String ?: ""
        require("/Devices/$simulator/data/" in location) {
            "installation epoch relaunch: $label path '$location' is outside the owned simulator sandbox"
        }
        require(location.endsWith("/Library/Application Support/WorkeeperInstallation/install_epoch")) {
            "installation epoch relaunch: $label has unexpected canonical path '$location'"
        }
        val fileHash = storage["sha256"] as? String ?: ""
        require(sha256HexRegex.matches(fileHash)) {
            "installation epoch relaunch: $label has invalid file digest '$fileHash'"
        }
    }
}
