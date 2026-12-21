package id.polinema.lms.core.security

import id.polinema.lms.core.model.ReminderRule
import id.polinema.lms.core.model.ReminderRules
import id.polinema.lms.core.model.ThemeMode
import id.polinema.lms.core.model.UserProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class SecureSessionStoreTest {

    @Test
    fun serializedCredentialsNeverContainPasswordField() {
        val creds = SessionCredentials(
            user = UserProfile(
                nim = "244107020001",
                email = "244107020001@polinema.ac.id",
                name = "BUDI SANTOSO",
                prodi = "D-IV Teknik Informatika",
                classCode = "TI 2G",
            ),
            spadaCookie = "POLIMASPADA=abc",
            moodleSession = "MoodleSession=def",
            lastAuthEpochMs = 1_700_000_000_000L,
        )
        val encoded = SessionCodec.encode(creds)
        assertFalse(encoded.contains("password", ignoreCase = true))
        val decoded = SessionCodec.decode(encoded)
        assertEquals(creds, decoded)
    }

    @Test
    fun inMemoryStoreRoundTripsAndClearsCleanly() {
        val store = InMemorySessionStore()
        assertNull(store.load())
        val creds = SessionCredentials(
            user = UserProfile("2441", "a@b.c", "A", "TI", "TI 2G"),
            spadaCookie = "S=1",
            moodleSession = "M=2",
            lastAuthEpochMs = 100L,
        )
        store.save(creds)
        assertEquals(creds, store.load())
        store.setThemeMode(ThemeMode.DARK)
        assertEquals(ThemeMode.DARK, store.getThemeMode())
        store.clear()
        assertNull(store.load())
    }

    @Test
    fun defaultsAreLightThemeAndOnly24HourReminderChecked() {
        val store = InMemorySessionStore()
        assertEquals(ThemeMode.LIGHT, store.getThemeMode())
        assertEquals(setOf(24 * 60), store.getReminderOffsetsMinutes())
    }

    @Test
    fun reminderRulesRoundTripAndNormalize() {
        val rules = listOf(
            ReminderRule(30, enabled = true),
            ReminderRule(2 * 24 * 60, enabled = false),
            ReminderRule(30, enabled = false), // duplikat dibuang
            ReminderRule(0, enabled = true), // tidak valid
        )
        val normalized = ReminderRules.normalize(rules)
        assertEquals(listOf(ReminderRule(2880, false), ReminderRule(30, true)), normalized)
        assertEquals(normalized, ReminderRules.decode(ReminderRules.encode(normalized)))
        val tooMany = (1..15).map { ReminderRule(it * 10, enabled = true) }
        assertEquals(ReminderRules.MAX_COUNT, ReminderRules.normalize(tooMany).size)
    }

    @Test
    fun legacyHourSelectionIsMigratedWithoutChangingChoices() {
        val migrated = ReminderRules.fromLegacyHours(setOf(6, 3))
        assertEquals(setOf(360, 180), ReminderRules.enabledOffsets(migrated))
        assertEquals(listOf(1440, 360, 180, 60), migrated.map { it.offsetMinutes })
    }

    @Test
    fun durationLabelsReadNaturally() {
        assertEquals("24 jam", ReminderRules.durationLabel(1440))
        assertEquals("2 hari", ReminderRules.durationLabel(2880))
        assertEquals("2 hari 3 jam", ReminderRules.durationLabel(2880 + 180))
        assertEquals("6 jam", ReminderRules.durationLabel(360))
        assertEquals("1 jam 30 menit", ReminderRules.durationLabel(90))
        assertEquals("15 menit", ReminderRules.durationLabel(15))
    }

    @Test
    fun logoutKeepsSavedCredentialMarkerButDropsPresensiCache() {
        val store = InMemorySessionStore()
        store.setPresensiCache("{}")
        store.setCredentialSavedNim("244107020001")
        store.clear()
        assertNull(store.getPresensiCache())
        assertEquals("244107020001", store.getCredentialSavedNim())
    }

    @Test
    fun siakadCookieRoundTripsWithoutPassword() {
        val creds = SessionCredentials(
            user = UserProfile("2441", "a@b.c", "A", "TI", "TI 2G"),
            spadaCookie = "S=1",
            moodleSession = "M=2",
            lastAuthEpochMs = 100L,
            siakadCookie = "ci_session=xyz",
        )
        val encoded = SessionCodec.encode(creds)
        assertFalse(encoded.contains("password", ignoreCase = true))
        assertEquals("ci_session=xyz", SessionCodec.decode(encoded)?.siakadCookie)
    }
}
