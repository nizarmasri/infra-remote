package app.infra.remote

import app.infra.remote.SystemBarLook.Nav
import org.junit.Assert.assertEquals
import org.junit.Test

class SystemBarLookTest {

    @Test
    fun lightThemeBeforeApi27GetsADarkScrimBehindTheWhiteButtons() {
        for (sdk in 24..26) assertEquals("API $sdk", Nav.LIGHT_ICONS_SCRIM, SystemBarLook.navigation(sdk, dark = false))
    }

    @Test
    fun lightThemeFromApi27KeepsAClearBarWithDarkButtons() {
        for (sdk in listOf(27, 28, 29, 30, 34, 36)) assertEquals("API $sdk", Nav.DARK_ICONS_CLEAR, SystemBarLook.navigation(sdk, dark = false))
    }

    @Test
    fun darkThemeIsAClearBarWithLightButtonsEverywhere() {
        for (sdk in 24..36) assertEquals("API $sdk", Nav.LIGHT_ICONS_CLEAR, SystemBarLook.navigation(sdk, dark = true))
    }

    @Test
    fun scrimIsTranslucentBlack() {
        assertEquals(0x66000000, SystemBarLook.LEGACY_NAV_SCRIM)
    }
}
