package com.example.andromacs.ui.navigation

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * Кастомный правый drawer (S-039 FR-C1, T-219): в Material3 нет правого
 * `ModalNavigationDrawer`, поэтому панель — overlay-[Box] поверх содержимого.
 *
 * T-228 (S-038 FR-G3 ред.): перенесён из `feature/agenda` в `ui/navigation` —
 * общий для панели фильтров повестки и быстрой панели-меню outline; теги
 * параметризованы, дефолты сохраняют agenda-теги (AgendaScreenTest не правится).
 *
 * - ширина листа `min(320.dp, screenWidthDp − 48.dp)`;
 * - slide-анимация offset (~250 мс) одним [Animatable]: чтение его значения
 *   происходит только внутри этого composable, список под scrim не
 *   рекомпонует (S-039 §6/§10);
 * - scrim затемняет содержимое и закрывает панель тапом (FR-C4);
 * - swipe от правого края НЕ делается: там системный жест «Назад» Android
 *   (OQ-S039-1).
 *
 * Состояние открытости hoisted вызывающим (AppRoot, FR-C5); «Назад»
 * обрабатывает единственный диспетчер корня ([BackOutcome.CloseFilterPanel] /
 * [BackOutcome.CloseQuickPanel]). Закрытая панель не компонует ничего; во
 * время анимации закрытия лист остаётся в композиции до её конца.
 */
@Composable
fun RightDrawerHost(
    open: Boolean,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
    /** Тег scrim; дефолт — панель фильтров повестки (S-039). */
    scrimTag: String = "agenda-filter-panel-scrim",
    /** Тег листа панели; дефолт — панель фильтров повестки (S-039). */
    panelTag: String = "agenda-filter-panel",
    content: @Composable () -> Unit,
) {
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val sheetWidth = minOf(320.dp, (screenWidthDp - 48).coerceAtLeast(0).dp)
    // Лист остаётся в композиции на время анимации закрытия.
    var visible by remember { mutableStateOf(open) }
    val progress = remember { Animatable(if (open) 1f else 0f) }
    LaunchedEffect(open) {
        if (open) visible = true
        progress.animateTo(
            targetValue = if (open) 1f else 0f,
            animationSpec = tween(durationMillis = SLIDE_DURATION_MS),
        )
        if (!open) visible = false
    }
    if (!visible) return

    // T-219 (круг 2): overlay не залезает под системные бары — scrim и лист
    // начинаются ниже статус-бара; fillMaxHeight листа остаётся внутри insets.
    Box(modifier = modifier.fillMaxSize().systemBarsPadding()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = SCRIM_ALPHA * progress.value))
                .testTag(scrimTag)
                .clickable(onClick = onClose),
        )
        Surface(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .fillMaxHeight()
                .width(sheetWidth)
                .offset(x = sheetWidth * (1f - progress.value))
                .testTag(panelTag),
            color = MaterialTheme.colorScheme.surface,
            shadowElevation = 8.dp,
        ) {
            content()
        }
    }
}

/** Длительность slide-анимации панели (S-039 FR-C1: ~250 мс). */
private const val SLIDE_DURATION_MS = 250

/** Максимальная прозрачность scrim (как у ModalNavigationDrawer). */
private const val SCRIM_ALPHA = 0.32f