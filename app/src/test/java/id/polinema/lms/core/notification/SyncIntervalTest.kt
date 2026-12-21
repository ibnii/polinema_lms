package id.polinema.lms.core.notification

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncIntervalTest {

    @Test
    fun defaultIsFifteenMinutesAndUnknownValuesFallBackToIt() {
        assertEquals(15, SyncInterval.DEFAULT_MINUTES)
        assertEquals(15, SyncInterval.normalize(5))
        assertEquals(15, SyncInterval.normalize(45))
        assertEquals(60, SyncInterval.normalize(60))
    }

    @Test
    fun labelsUseHoursForWholeHours() {
        assertEquals("15 menit", SyncInterval.label(15))
        assertEquals("30 menit", SyncInterval.label(30))
        assertEquals("1 jam", SyncInterval.label(60))
        assertEquals("12 jam", SyncInterval.label(720))
    }
}
