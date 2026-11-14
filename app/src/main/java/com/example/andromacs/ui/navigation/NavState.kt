package com.example.andromacs.ui.navigation

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver

/**
 * Стек навигации `:app` (S-026 FR-2, ADR-0019).
 *
 * Неизменяемое значение: операции [push]/[pop]/[replace] возвращают новый
 * стек. Владелец один (activity-scoped); `MainActivity` держит его в
 * `rememberSaveable(stateSaver = NavStateSaver)` и роутит по [top] (T-146).
 *
 * Стек никогда не пуст: внизу всегда домашняя цель ([Screen.Agenda] или
 * [Screen.Files] — см. [StartDestination.home]).
 *
 * @param stack цели от корня к верхушке; последняя — текущий экран
 */
data class NavState(val stack: List<Screen>) {

    init {
        require(stack.isNotEmpty()) { "NavState must contain at least one screen" }
    }

    /** Текущий (верхний) экран. */
    val top: Screen get() = stack.last()

    /** Глубина стека (≥ 1). */
    val size: Int get() = stack.size

    /** Есть ли куда вернуться «Назад» внутри приложения. */
    val canPop: Boolean get() = stack.size > 1

    /** Кладёт цель на верхушку. */
    fun push(screen: Screen): NavState = NavState(stack + screen)

    /** Снимает верхушку; на корне — no-op (выход обрабатывает [BackRouting]). */
    fun pop(): NavState = if (canPop) NavState(stack.dropLast(1)) else this

    /** Заменяет верхушку, не меняя глубину. */
    fun replace(screen: Screen): NavState =
        NavState(stack.dropLast(1) + screen)

    /** Заменяет весь стек одной целью (сброс к домашнему экрану). */
    fun replaceAll(screen: Screen): NavState = NavState(listOf(screen))

    companion object {

        /** Стек из одной цели. */
        fun of(root: Screen): NavState = NavState(listOf(root))

        /**
         * Стартовый стек из чистого правила [StartDestination.home].
         *
         * Правило выбора домашнего экрана не дублируется: вызывающая сторона
         * передаёт уже вычисленный [HomeScreen].
         */
        fun initial(home: HomeScreen): NavState = of(
            when (home) {
                HomeScreen.AGENDA -> Screen.Agenda
                HomeScreen.FILES -> Screen.Files
            },
        )
    }
}

/**
 * `Saver` стека для `rememberSaveable` (S-026 FR-2/AC-6).
 *
 * Сохраняет только saveable-примитивы/`String` (см. [ScreenCodec]), поэтому
 * стек восстанавливается и после смены конфигурации, и после смерти процесса.
 * Повреждённые данные дают `null` — тогда Compose использует корень по
 * умолчанию, а не падает.
 */
val NavStateSaver: Saver<NavState, Any> = listSaver<NavState, Any>(
    save = { state -> state.stack.map { ScreenCodec.encode(it) } },
    restore = { saved ->
        val screens = ArrayList<Screen>(saved.size)
        var valid = true
        for (item in saved) {
            val screen = ScreenCodec.decode(item)
            if (screen == null) {
                valid = false
                break
            }
            screens += screen
        }
        if (!valid || screens.isEmpty()) null else NavState(screens)
    },
)
