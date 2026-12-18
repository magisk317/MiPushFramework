package io.github.magisk317.mipush.feature.navigation

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class AppDestinationsRouteTest {

    @Test
    fun appDetailsRoute_rejectsBlankPackageName() {
        assertThrows(IllegalArgumentException::class.java) {
            AppDestinations.AppDetails.route(" ")
        }
    }

    @Test
    fun appDetailsRoute_encodesSpecialChars() {
        val route = AppDestinations.AppDetails.route("com.example/app")
        assertEquals("app_details/com.example%2Fapp", route)
    }

    @Test
    fun `recent events preserve the package argument and resolve to the events tab`() {
        val route = AppDestinations.RecentEvents.route("com.example/app")
        assertEquals("events/com.example%2Fapp", route)
        assertEquals(TopLevelPage.EVENTS, TopLevelPage.fromRoute(route))
        assertEquals(TopLevelPage.EVENTS, TopLevelPage.fromRoute(AppDestinations.RecentEvents.ROUTE_PATTERN))
    }

    @Test
    fun `configuration paths remain one argument beneath the settings tab`() {
        val route = AppDestinations.ConfigurationEditor.route("local/one + two#1.yaml")
        assertEquals("settings/configurations/local%2Fone%20%2B%20two%231.yaml", route)
        assertEquals(TopLevelPage.SETTINGS, TopLevelPage.fromRoute(route))
    }
}
