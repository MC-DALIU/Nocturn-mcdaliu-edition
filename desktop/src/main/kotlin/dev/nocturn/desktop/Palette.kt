package dev.nocturn.desktop

import androidx.compose.material3.ColorScheme
import dev.nocturn.app.ui.theme.*

internal data class PaletteOption(
    val id: String,
    val label: String,
    val darkScheme: ColorScheme,
    val lightScheme: ColorScheme,
)

internal val paletteOptions = listOf(
    PaletteOption("m3e", "M3E", M3eDarkColors, M3eLightColors),
    PaletteOption("nocturn", "Nocturn", NocturnDarkColors, NocturnLightColors),
    PaletteOption("amber", "Amber", AmberDarkColors, AmberLightColors),
    PaletteOption("ocean", "Ocean", OceanDarkColors, OceanLightColors),
    PaletteOption("mint", "Mint", MintDarkColors, MintLightColors),
    PaletteOption("rose", "Rose", RoseDarkColors, RoseLightColors),
    PaletteOption("baseline", "M3", M3BaselineDarkColors, M3BaselineLightColors),
)

internal fun colorSchemeFor(palette: String, dark: Boolean): ColorScheme {
    val option = paletteOptions.firstOrNull { it.id == palette } ?: paletteOptions.first()
    return if (dark) option.darkScheme else option.lightScheme
}
