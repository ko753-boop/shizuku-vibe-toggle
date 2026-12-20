package com.personal.shizukuvibetoggle.domain

import com.personal.shizukuvibetoggle.model.DiffChangeType
import com.personal.shizukuvibetoggle.model.SettingDiffEntry
import com.personal.shizukuvibetoggle.model.SettingsNamespace
import com.personal.shizukuvibetoggle.model.SettingsSnapshot
import com.personal.shizukuvibetoggle.model.SnapshotSettingEntry

object SettingsDiffEngine {

    val DEFAULT_FILTER_CHIPS: List<Pair<String, String>> = listOf(
        "vib|haptic|touch" to "バイブ候補",
        "vib" to "vib",
        "haptic" to "haptic",
        "touch" to "touch",
        "intensity" to "intensity",
        "feedback" to "feedback",
    )

    private val KEY_REGEX = Regex("^[A-Za-z0-9_.:-]+$")

    /**
     * Parses raw output of `settings list <namespace>`.
     * Handles empty values (`foo=`), values containing `=`, and multi-line values.
     */
    fun parseSettingsList(rawOutput: String): Map<String, String> {
        if (rawOutput.isBlank()) return emptyMap()
        val result = linkedMapOf<String, String>()
        var lastKey: String? = null

        rawOutput.lineSequence().forEach { rawLine ->
            val line = rawLine.trimEnd('\r')
            val eqIndex = line.indexOf('=')
            if (eqIndex > 0) {
                val candidateKey = line.substring(0, eqIndex)
                if (KEY_REGEX.matches(candidateKey)) {
                    val value = line.substring(eqIndex + 1)
                    result[candidateKey] = value
                    lastKey = candidateKey
                    return@forEach
                }
            }
            if (lastKey != null && line.isNotEmpty()) {
                result[lastKey!!] = result.getValue(lastKey!!) + "\n" + line
            }
        }
        return result
    }

    /**
     * Parses raw output of `settings get <namespace> <key>`.
     * Android prints literal "null" when a key does not exist.
     */
    fun parseGetValue(rawOutput: String): String? {
        val normalized = rawOutput.trimEnd('\r', '\n')
        return if (normalized == "null") null else normalized
    }

    /**
     * Computes all added, modified, and removed keys across system, secure, and global.
     */
    fun computeDiff(
        first: SettingsSnapshot,
        second: SettingsSnapshot,
    ): List<SettingDiffEntry> {
        val diffs = mutableListOf<SettingDiffEntry>()
        for (namespace in SettingsNamespace.entries) {
            val map1 = first.entriesFor(namespace)
            val map2 = second.entriesFor(namespace)
            val allKeys = (map1.keys + map2.keys).sorted()
            for (key in allKeys) {
                val has1 = map1.containsKey(key)
                val has2 = map2.containsKey(key)
                val val1 = map1[key]
                val val2 = map2[key]
                when {
                    !has1 && has2 -> diffs += SettingDiffEntry(
                        namespace = namespace,
                        key = key,
                        beforeValue = null,
                        afterValue = val2,
                        changeType = DiffChangeType.ADDED,
                    )
                    has1 && !has2 -> diffs += SettingDiffEntry(
                        namespace = namespace,
                        key = key,
                        beforeValue = val1,
                        afterValue = null,
                        changeType = DiffChangeType.REMOVED,
                    )
                    val1 != val2 -> diffs += SettingDiffEntry(
                        namespace = namespace,
                        key = key,
                        beforeValue = val1,
                        afterValue = val2,
                        changeType = DiffChangeType.MODIFIED,
                    )
                }
            }
        }
        return diffs
    }

    /**
     * Filters diff entries by optional namespace and search query.
     * Supports `|` as OR separator (e.g. `vib|haptic|touch`) and whitespace as AND separator.
     */
    fun filterDiff(
        entries: List<SettingDiffEntry>,
        query: String,
        namespaceFilter: SettingsNamespace? = null,
    ): List<SettingDiffEntry> {
        val nsFiltered = if (namespaceFilter == null) {
            entries
        } else {
            entries.filter { it.namespace == namespaceFilter }
        }
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return nsFiltered

        return nsFiltered.filter { entry ->
            matchesQuery(
                query = trimmed,
                haystacks = listOfNotNull(
                    entry.key,
                    entry.beforeValue,
                    entry.afterValue,
                    entry.namespace.cliName,
                ),
            )
        }
    }

    /**
     * Filters entries from a single snapshot by optional namespace and search query.
     */
    fun filterSnapshot(
        snapshot: SettingsSnapshot,
        query: String,
        namespaceFilter: SettingsNamespace? = null,
    ): List<SnapshotSettingEntry> {
        val namespaces = if (namespaceFilter == null) {
            SettingsNamespace.entries
        } else {
            listOf(namespaceFilter)
        }
        val trimmed = query.trim()
        val results = mutableListOf<SnapshotSettingEntry>()
        for (ns in namespaces) {
            val map = snapshot.entriesFor(ns)
            for (key in map.keys.sorted()) {
                val value = map.getValue(key)
                if (trimmed.isEmpty() || matchesQuery(trimmed, listOf(key, value, ns.cliName))) {
                    results += SnapshotSettingEntry(ns, key, value)
                }
            }
        }
        return results
    }

    private fun matchesQuery(query: String, haystacks: List<String>): Boolean {
        val orGroups = query.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        if (orGroups.isEmpty()) return true
        return orGroups.any { group ->
            val andTokens = group.split(Regex("\\s+")).filter { it.isNotEmpty() }
            andTokens.all { token ->
                haystacks.any { text -> text.contains(token, ignoreCase = true) }
            }
        }
    }
}
