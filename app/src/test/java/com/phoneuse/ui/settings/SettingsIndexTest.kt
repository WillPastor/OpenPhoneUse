package com.phoneuse.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsIndexTest {
    @Test fun findsBothLanguagesWhateverTheAppShows() {
        assertTrue(SettingsIndex.search("theme").any { it.id == "display.theme" })
        assertTrue(SettingsIndex.search("테마").any { it.id == "display.theme" })
    }

    @Test fun spacesAndCaseDoNotCount() {
        assertTrue(SettingsIndex.search("다크모드").any { it.id == "display.theme" })
        assertTrue(SettingsIndex.search("  API KEY ").any { it.id == "accounts" })
    }

    @Test fun theAppLogIsTheFirstThingFoundForLog() {
        assertEquals("advanced.log", SettingsIndex.search("app log").first().id)
        assertTrue(SettingsIndex.search("로그").any { it.id == "advanced.log" })
        assertTrue(SettingsIndex.search("report a problem").any { it.id == "advanced.log" })
    }

    @Test fun namesThatStartWithTheQueryComeFirst() {
        assertEquals("memory.manage", SettingsIndex.search("기억 관리").first().id)
        assertEquals("perm.MICROPHONE", SettingsIndex.search("마이크").first().id)
    }

    @Test fun anEmptyQueryFindsNothing() {
        assertEquals(emptyList<SettingEntry>(), SettingsIndex.search("   "))
    }

    @Test fun idsAreUniqueAndTheScreenContentSettingIsGone() {
        val ids = SettingsIndex.entries.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(SettingsIndex.search("화면 내용").none { it.dest == SettingsDest.PRIVACY })
    }

    @Test fun everyPermissionHasAnEntry() {
        val ids = SettingsIndex.entries.map { it.id }.toSet()
        for (key in PermissionKey.entries) assertTrue(key.name, "perm.${key.name}" in ids)
    }

    @Test fun subPagesGoBackToTheirParent() {
        assertEquals(SettingsDest.MODELS, parentOf(SettingsDest.PROVIDER))
        assertEquals(SettingsDest.PRIVACY, parentOf(SettingsDest.EXPORT))
        assertEquals(SettingsDest.ADVANCED, parentOf(SettingsDest.LOG))
        assertEquals(SettingsDest.ABOUT, parentOf(SettingsDest.LICENSES))
        assertEquals(SettingsDest.MAIN, parentOf(SettingsDest.PERMISSIONS))
    }

    @Test fun keysAreMaskedToTheirStartAndLastFour() {
        assertEquals("sk-…wxyz", maskKey("sk-ant-api03-abcdefghijklmnopqrstuvwxyz"))
        assertEquals("…7890", maskKey("AIzaSyA1234567890"))
        assertTrue(!maskKey("short").contains("short"))
    }
}
