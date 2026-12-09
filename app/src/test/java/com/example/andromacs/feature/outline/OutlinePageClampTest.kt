package com.example.andromacs.feature.outline

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Ревью T-352 D-5 (S-058 FR-3 в проекции): страница клампит point к видимой
 * строке, сохраняя позицию ВНУТРИ slice. Для многострочных slices колонка
 * логической строки буфера прыгала бы на заголовок целевой строки.
 */
class OutlinePageClampTest {

    /** Slice строки: ["* HEAD", "  body1", "  body2"] (6+1+7+1+7 = 22). */
    private val starts = intArrayOf(0, 30, 60)
    private val sliceLengths = intArrayOf(22, 22, 22)

    @Test
    fun clamp_preservesLocalOffsetInsideMultiLineSlice() {
        // point на "  body2" колонка 2 (третья строка slice 0):
        // "* HEAD"\n = 7, "  body1"\n = 8 → строка 2 с local 15; col 2 → 17.
        val point = 17
        val offset = pageClampedOffset(starts, source = 0, target = 1, point, sliceLengths[1])
        // Та же позиция внутри целевого slice: строка slice 2, колонка 2.
        assertEquals(30 + 17, offset)
    }

    @Test
    fun clamp_clampsLocalOffsetToTargetSliceLength() {
        // Длинный source-slice, короткий целевой: local обрезается длиной цели.
        val longStarts = intArrayOf(0, 100)
        val offset = pageClampedOffset(longStarts, source = 0, target = 1, point = 90, targetSliceLength = 24)
        assertEquals(100 + 24, offset)
    }

    @Test
    fun clamp_singleLineSlice_matchesColumnSemantics() {
        // Однострочные slices (повестка): local == колонка строки буфера.
        val flatStarts = intArrayOf(0, 10, 20)
        val offset = pageClampedOffset(flatStarts, source = 0, target = 2, point = 4, targetSliceLength = 9)
        assertEquals(24, offset)
    }
}