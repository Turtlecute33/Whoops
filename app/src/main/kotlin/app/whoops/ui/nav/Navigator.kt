package app.whoops.ui.nav

import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.ViewModel

/** The back stack. A ViewModel, so it survives configuration changes. Every route is in it at most once. */
class Navigator : ViewModel() {
    private val stack = mutableStateListOf<Route>(Route.Home)

    val backStack: List<Route> get() = stack

    /** Opens [route]. When it is in the stack already, goes back to it instead. */
    fun go(route: Route) {
        val index = stack.indexOf(route)
        if (index < 0) stack += route else stack.removeRange(index + 1, stack.size)
    }

    /** On the last route, Android handles the system back. A second tap on a back arrow must not close the app. */
    fun back() {
        if (stack.size > 1) stack.removeAt(stack.lastIndex)
    }
}
