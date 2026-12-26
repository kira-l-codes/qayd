package lb.kiral.qayd.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckTest {

    @Test
    fun aHigherVersionIsNewer() {
        assertTrue(UpdateCheck.isNewer("1.0.1", "1.0.0"))
        assertTrue(UpdateCheck.isNewer("1.1.0", "1.0.9"))
        assertTrue(UpdateCheck.isNewer("2.0", "1.9.9"))
        assertTrue(UpdateCheck.isNewer("1.0.0.1", "1.0.0"))
    }

    @Test
    fun theSameOrLowerVersionIsNot() {
        assertFalse(UpdateCheck.isNewer("1.0.0", "1.0.0"))
        assertFalse(UpdateCheck.isNewer("1.0.0", "1.0.1"))
        assertFalse(UpdateCheck.isNewer("", "1.0.0"))
        assertFalse(UpdateCheck.isNewer("abc", "1.0.0"))
    }
}
