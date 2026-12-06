package com.example.andromacs.ui.keys

import androidx.compose.ui.input.key.Key
import com.example.andromacs.ui.keys.MetaPrefix.Take
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Префикс `M-s` (S-058 AC-1, T-313): переходы None ↔ MetaS, вторая клавиша,
 * поглощение чужого символа и таймаут 2 с.
 */
class MetaPrefixTest {

    private val t0 = 100_000L

    @Test
    fun metaS_isAltS_onBothKeyPaths() {
        assertTrue(MetaPrefix.isMetaS(Key.S, null, ctrl = false, alt = true))
        assertTrue(MetaPrefix.isMetaS(null, 's', ctrl = false, alt = true))
        assertTrue(MetaPrefix.isMetaS(null, 'S', ctrl = false, alt = true))
        // Не префикс: без Alt, с Ctrl, другая клавиша Meta.
        assertFalse(MetaPrefix.isMetaS(Key.S, null, ctrl = false, alt = false))
        assertFalse(MetaPrefix.isMetaS(Key.S, 's', ctrl = true, alt = true))
        assertFalse(MetaPrefix.isMetaS(Key.X, 'x', ctrl = false, alt = true))
    }

    @Test
    fun withoutPrefix_everyKeyIsOrdinary() {
        val prefix = MetaPrefix()
        assertFalse(prefix.isArmed)
        assertEquals(Take.PASS, prefix.take('o', t0))
        assertEquals(Take.PASS, prefix.take(null, t0))
    }

    @Test
    fun metaS_thenO_isOccur_andThePrefixIsConsumed() {
        val prefix = MetaPrefix()
        prefix.arm(t0)
        assertTrue(prefix.isArmed)
        assertEquals(Take.OCCUR, prefix.take('o', t0 + 100))
        assertFalse("префикс одноразовый", prefix.isArmed)
        // Вторая `o` — уже обычный символ.
        assertEquals(Take.PASS, prefix.take('o', t0 + 200))
    }

    @Test
    fun metaS_thenAnyOtherChar_isAbsorbed() {
        for (other in listOf('x', 'a', 'O', ' ', '\n')) {
            val prefix = MetaPrefix()
            prefix.arm(t0)
            assertEquals("M-s + '$other' поглощается", Take.ABSORBED, prefix.take(other, t0 + 50))
            assertFalse(prefix.isArmed)
        }
        // Служебная клавиша без символа — тоже «undefined key».
        val prefix = MetaPrefix()
        prefix.arm(t0)
        assertEquals(Take.ABSORBED, prefix.take(null, t0 + 50))
    }

    @Test
    fun expiredPrefix_passesTheLateKey_throughAsOrdinary() {
        val prefix = MetaPrefix()
        prefix.arm(t0)
        // Ровно на границе таймаута префикс ещё действует.
        assertEquals(Take.OCCUR, prefix.take('o', t0 + MetaPrefix.TIMEOUT_MS))
        prefix.arm(t0)
        assertEquals("опоздавший символ обычный", Take.PASS, prefix.take('o', t0 + MetaPrefix.TIMEOUT_MS + 1))
        assertEquals(Take.PASS, MetaPrefix().apply { arm(t0) }.take('x', t0 + 10_000))
    }

    @Test
    fun reset_disarmsThePrefix() {
        val prefix = MetaPrefix()
        prefix.arm(t0)
        prefix.reset()
        assertFalse(prefix.isArmed)
        assertEquals(Take.PASS, prefix.take('o', t0 + 10))
    }

    @Test
    fun rearm_restartsTheTimeoutWindow() {
        val prefix = MetaPrefix()
        prefix.arm(t0)
        prefix.arm(t0 + 1_500)
        assertEquals(Take.OCCUR, prefix.take('o', t0 + 1_500 + 1_900))
    }
}
