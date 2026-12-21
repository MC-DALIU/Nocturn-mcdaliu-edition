package dev.nocturn.app.ui.util

import androidx.compose.runtime.staticCompositionLocalOf

/** False when the active renderer is software; decorative transitions then resolve immediately. */
internal val LocalAnimationsEnabled = staticCompositionLocalOf { true }
