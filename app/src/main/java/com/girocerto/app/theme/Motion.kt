package com.girocerto.app.theme

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring

/** Durations and springs shared by screens, buttons and the floating window. */
object Motion {
    /** Press feedback and things leaving the screen. */
    const val FAST = 120
    /** Things entering or changing in place. */
    const val STANDARD = 220
    /** Screen transitions and large surfaces. */
    const val EMPHASIZED = 320

    fun <T> press() = spring<T>(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMedium)
}
