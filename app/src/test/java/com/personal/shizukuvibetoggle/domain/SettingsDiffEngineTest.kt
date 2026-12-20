package com.personal.shizukuvibetoggle.domain

import com.personal.shizukuvibetoggle.model.DiffChangeType
import com.personal.shizukuvibetoggle.model.SettingsNamespace
import com.personal.shizukuvibetoggle.model.SettingsSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsDiffEngineTest {

    @Test
    fun parseSettingsList_handlesNormalEmptyEqualsAndMultilineValues() {
        val raw = """
            haptic_feedback_enabled=1
            empty_key=
            complex_key=a=b=c
            multiline_key=line1
            line2 continuation
            VIB_FEEDBACK_MAGNITUDE=5
        """.trimIndent()

        val parsed = SettingsDiffEngine.parseSettingsList(raw)

        assertEquals(5, parsed.size)
        assertEquals("1", parsed["haptic_feedback_enabled"])
        assertEquals("", parsed["empty_key"])
        assertEquals("a=b=c", parsed["complex_key"])
        assertEquals("line1\nline2 continuation", parsed["multiline_key"])
        assertEquals("5", parsed["VIB_FEEDBACK_MAGNITUDE"])
    }

    @Test
    fun parseGetValue_treatsLiteralNullAsAbsent() {
        assertNull(SettingsDiffEngine.parseGetValue("null\n"))
        assertEquals("1", SettingsDiffEngine.parseGetValue("1\n"))
        assertEquals("0", SettingsDiffEngine.parseGetValue("0\r\n"))
    }

    @Test
    fun computeDiff_detectsModifiedAddedAndRemovedAcrossNamespaces() {
        val snap1 = SettingsSnapshot(
            capturedAtEpochMs = 1000L,
            system = mapOf(
                "haptic_feedback_enabled" to "1",
                "VIB_FEEDBACK_MAGNITUDE" to "5",
                "removed_key" to "old",
            ),
            secure = mapOf("unchanged_secure" to "true"),
            global = emptyMap(),
        )
        val snap2 = SettingsSnapshot(
            capturedAtEpochMs = 2000L,
            system = mapOf(
                "haptic_feedback_enabled" to "0",
                "VIB_FEEDBACK_MAGNITUDE" to "5",
            ),
            secure = mapOf(
                "unchanged_secure" to "true",
                "new_touch_key" to "1",
            ),
            global = emptyMap(),
        )

        val diffs = SettingsDiffEngine.computeDiff(snap1, snap2)

        assertEquals(3, diffs.size)

        val modified = diffs.first { it.key == "haptic_feedback_enabled" }
        assertEquals(SettingsNamespace.SYSTEM, modified.namespace)
        assertEquals(DiffChangeType.MODIFIED, modified.changeType)
        assertEquals("1", modified.beforeValue)
        assertEquals("0", modified.afterValue)

        val removed = diffs.first { it.key == "removed_key" }
        assertEquals(DiffChangeType.REMOVED, removed.changeType)
        assertEquals("old", removed.beforeValue)
        assertNull(removed.afterValue)

        val added = diffs.first { it.key == "new_touch_key" }
        assertEquals(SettingsNamespace.SECURE, added.namespace)
        assertEquals(DiffChangeType.ADDED, added.changeType)
        assertNull(added.beforeValue)
        assertEquals("1", added.afterValue)
    }

    @Test
    fun filterDiff_supportsOrPipeAndNamespaceFilter() {
        val snap1 = SettingsSnapshot(
            capturedAtEpochMs = 1L,
            system = mapOf(
                "haptic_feedback_enabled" to "1",
                "screen_brightness" to "120",
                "VIB_FEEDBACK_MAGNITUDE" to "3",
            ),
            secure = mapOf("touch_exploration_enabled" to "0"),
        )
        val snap2 = SettingsSnapshot(
            capturedAtEpochMs = 2L,
            system = mapOf(
                "haptic_feedback_enabled" to "0",
                "screen_brightness" to "150",
                "VIB_FEEDBACK_MAGNITUDE" to "0",
            ),
            secure = mapOf("touch_exploration_enabled" to "1"),
        )
        val allDiffs = SettingsDiffEngine.computeDiff(snap1, snap2)

        val vibCandidates = SettingsDiffEngine.filterDiff(allDiffs, "vib|haptic|touch")
        assertEquals(
            listOf("VIB_FEEDBACK_MAGNITUDE", "haptic_feedback_enabled", "touch_exploration_enabled"),
            vibCandidates.map { it.key },
        )

        val systemOnly = SettingsDiffEngine.filterDiff(
            entries = allDiffs,
            query = "vib|haptic|touch",
            namespaceFilter = SettingsNamespace.SYSTEM,
        )
        assertEquals(
            listOf("VIB_FEEDBACK_MAGNITUDE", "haptic_feedback_enabled"),
            systemOnly.map { it.key },
        )
    }
}
