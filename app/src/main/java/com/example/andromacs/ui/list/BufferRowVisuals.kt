package com.example.andromacs.ui.list

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString

/**
 * Shared character-span helpers of the buffer list surfaces (S-061 FR-4/FR-5,
 * T-352). Extracted from `AgendaScreen` so the outline paints point/region and
 * resolves taps with the very same arithmetic (the agenda is the reference
 * implementation that passed R-INSTR 136/136).
 *
 * Both helpers work in DISPLAY coordinates of one row's [AnnotatedString]: the
 * outline shifts its slice offsets by the folded-subtree `…` before calling
 * them (the buffer text itself never carries the ellipsis).
 */

/**
 * Point caret + region spans over a row's annotated text (S-061 FR-5/§7):
 * region — полупрозрачный `primaryContainer` фрагмента, point — каретка-спан
 * `primaryContainer` поверх региона. На keystroke пересобирается только эта
 * строка (не список). Пустая строка с point — без спана (каретке нечего крыть).
 */
internal fun withPointRegionSpans(
    text: AnnotatedString,
    pointCol: Int?,
    regionCols: IntRange?,
    pointColor: Color,
    regionColor: Color,
): AnnotatedString {
    if (pointCol == null && regionCols == null) return text
    return buildAnnotatedString {
        append(text)
        regionCols?.let {
            if (!it.isEmpty()) addStyle(SpanStyle(background = regionColor), it.first, it.last + 1)
        }
        pointCol?.let { col ->
            if (text.length > 0) {
                val c = col.coerceIn(0, text.length - 1)
                addStyle(SpanStyle(background = pointColor), c, c + 1)
            }
        }
    }
}

/**
 * Resolves the tapped character column of a row (S-061 FR-4): the passive tap
 * position ([tapPos], shell-local) is lifted to window coordinates and mapped
 * through the main text's [layout]. A tap left of the text clamps to 0, right
 * of it to [lineLength]. For a multi-line row [lineLength] is the whole display
 * text length and the returned offset spans the lines (Compose layout maps the
 * position to the exact character).
 */
internal fun tapColumn(
    tapPos: Offset,
    shellOrigin: Offset,
    textBounds: Rect,
    layout: TextLayoutResult?,
    lineLength: Int,
): Int {
    if (layout == null) return 0
    val tapWindow = shellOrigin + tapPos
    return if (textBounds.contains(tapWindow)) {
        layout.getOffsetForPosition(tapWindow - textBounds.topLeft).coerceIn(0, lineLength)
    } else if (tapWindow.x < textBounds.left) {
        0
    } else {
        lineLength
    }
}
