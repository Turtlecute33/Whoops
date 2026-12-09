package app.whoops.ui.nav

/** Screens. The back stack lives in [Navigator] (a ViewModel). */
sealed interface Route {
    data object Home : Route
    data object Settings : Route
}
