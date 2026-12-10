package ua.deyesolar.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdaterTest {
    @Test
    fun `versions compare numerically`() {
        assertTrue(Updater.isNewer("1.2", "1.1"))
        assertTrue(Updater.isNewer("1.10", "1.9"))
        assertTrue(Updater.isNewer("2.0", "1.99"))
        assertTrue(Updater.isNewer("1.1", "1.0"))
        assertFalse(Updater.isNewer("1.1", "1.1"))
        assertFalse(Updater.isNewer("1.0", "1.1"))
        assertFalse(Updater.isNewer("1.1.0", "1.1"))
        assertFalse(Updater.isNewer("", "1.1"))
        assertFalse(Updater.isNewer("beta", "1.1"))
    }
}
