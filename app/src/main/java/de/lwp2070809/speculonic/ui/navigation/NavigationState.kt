package de.lwp2070809.speculonic.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.rememberDecoratedNavEntries
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import de.lwp2070809.speculonic.util.LogManager
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
private data class BackStackEntry(
    val key: AppRoute,
    val stack: List<AppRoute>
)

@Serializable
private data class NavigationSaveState(
    val topLevelRoute: AppRoute,
    val backStacks: List<BackStackEntry>
)

@Composable
fun rememberNavigationState(
    startRoute: NavKey,
    topLevelRoutes: Set<NavKey>
): NavigationState {
    return rememberSaveable(
        saver = NavigationState.saver(startRoute, topLevelRoutes)
    ) {
        NavigationState(startRoute, topLevelRoutes)
    }
}

class NavigationState(
    val startRoute: NavKey,
    val topLevelRoutes: Set<NavKey>,
    initialTopLevelRoute: NavKey = startRoute,
    initialBackStacks: Map<NavKey, List<NavKey>> = mapOf(startRoute to listOf(startRoute))
) {
    var topLevelRoute: NavKey by mutableStateOf(initialTopLevelRoute)
        private set

    var isDualPane: Boolean by mutableStateOf(false)

    var backStacks: Map<NavKey, List<NavKey>> by mutableStateOf(initialBackStacks)
        private set

    fun isTopLevelRoute(route: NavKey) = topLevelRoutes.contains(route)

    fun navigateToTopLevelRoute(route: NavKey) {
        topLevelRoute = route
        if (!backStacks.containsKey(route)) {
            backStacks = backStacks + (route to listOf(route))
        }
    }

    fun popToRootForTopLevelRoute(route: NavKey) {
        if (backStacks.containsKey(route)) {
            backStacks = backStacks + (route to listOf(route))
        }
    }

    fun addRoute(route: NavKey, inclusive: Boolean = false) {
        val stack = backStacks[topLevelRoute] ?: emptyList()
        if (stack.isNotEmpty() && stack.last() == route) {
            return
        }
        val baseStack = computeBaseStack(stack, route, inclusive)
        backStacks = backStacks + (topLevelRoute to (baseStack + route))
    }

    private fun computeBaseStack(
        stack: List<NavKey>,
        route: NavKey,
        inclusive: Boolean
    ): List<NavKey> {
        val lastRoute = stack.lastOrNull() as? AppRoute
        val canReplaceDetailPane = isDualPane &&
            !inclusive &&
            route is AppRoute &&
            route.isDetailPane &&
            lastRoute != null &&
            lastRoute.isDetailPane &&
            !isDetailDrillDown(lastRoute, route)
        return when {
            canReplaceDetailPane -> {
                var trimmed = stack
                while (trimmed.size > 1 && (trimmed.last() as? AppRoute)?.isDetailPane == true) {
                    trimmed = trimmed.dropLast(1)
                }
                trimmed
            }
            inclusive && stack.isNotEmpty() -> stack.dropLast(1)
            else -> stack
        }
    }

    fun popRoute() {
        val stack = backStacks[topLevelRoute] ?: emptyList()
        if (stack.size > 1) {
            backStacks = backStacks + (topLevelRoute to stack.dropLast(1))
        } else if (topLevelRoute != startRoute) {
            
            navigateToTopLevelRoute(startRoute)
        }
    }

    fun popListRoute() {
        val stack = backStacks[topLevelRoute] ?: emptyList()
        val lastListIndex = stack.indexOfLast { (it as? AppRoute)?.isListPane == true && !it.isTopLevel }
        if (lastListIndex != -1) {
            val newStack = stack.filterIndexed { index, _ -> index != lastListIndex }
            backStacks = backStacks + (topLevelRoute to newStack)
        } else {
            popRoute()
        }
    }

    private fun isDetailDrillDown(prev: AppRoute, next: AppRoute): Boolean {
        if (prev is AppRoute.ArtistDetail && next is AppRoute.AlbumDetail) return true
        if (prev is AppRoute.DownloadManager || prev is AppRoute.PlaybackQueue) return true
        return false
    }

    private val currentBackStackState by derivedStateOf {
        backStacks[topLevelRoute]?.takeIf { it.isNotEmpty() } ?: listOf(topLevelRoute)
    }

    fun getCurrentBackStack(): List<NavKey> = currentBackStackState

    fun getRetainedKeys(): List<NavKey> {
        val inactiveKeys = topLevelRoutes.mapNotNull {
            if (it != topLevelRoute && backStacks.containsKey(it) && backStacks[it]!!.isNotEmpty()) {
                backStacks[it]!!.last()
            } else {
                null
            }
        }
        
        val activeKeys = backStacks[topLevelRoute]?.takeIf { it.isNotEmpty() } ?: listOf(startRoute)
        return inactiveKeys + activeKeys
    }

    private fun getTopLevelRoutesInUse(): List<NavKey> =
        if (topLevelRoute == startRoute) {
            listOf(startRoute)
        } else {
            listOf(startRoute, topLevelRoute)
        }

    @Composable
    fun toDecoratedEntries(
        entryProvider: (NavKey) -> NavEntry<NavKey>
    ): List<NavEntry<NavKey>> {
        val decoratedEntries = topLevelRoutes.associateWith { topKey ->
            key(topKey) {
                val stack = backStacks[topKey] ?: listOf(topKey)
                val decorators = listOf(
                    rememberSaveableStateHolderNavEntryDecorator<NavKey>(),
                    rememberViewModelStoreNavEntryDecorator<NavKey>(),
                    remember { ClickBlockerNavEntryDecorator<NavKey>() }
                )
                rememberDecoratedNavEntries(
                    backStack = stack,
                    entryDecorators = decorators,
                    entryProvider = entryProvider
                )
            }
        }
        return getTopLevelRoutesInUse().flatMap { decoratedEntries[it] ?: emptyList() }
    }

    companion object {
        fun saver(
            startRoute: NavKey,
            topLevelRoutes: Set<NavKey>
        ): Saver<NavigationState, String> = Saver(
            save = { state ->
                val topRoute = state.topLevelRoute as? AppRoute ?: startRoute as AppRoute
                val entries = state.backStacks.map { (key, stack) ->
                    BackStackEntry(
                        key = key as? AppRoute ?: startRoute as AppRoute,
                        stack = stack.map { it as? AppRoute ?: startRoute as AppRoute }
                    )
                }
                val saveState = NavigationSaveState(topRoute, entries)
                Json.encodeToString(NavigationSaveState.serializer(), saveState)
            },
            restore = { jsonStr ->
                try {
                    val saveState = Json.decodeFromString(NavigationSaveState.serializer(), jsonStr)
                    val restoredBackStacks = saveState.backStacks.associate { entry ->
                        (entry.key as NavKey) to entry.stack.map { it as NavKey }
                    }
                    NavigationState(
                        startRoute = startRoute,
                        topLevelRoutes = topLevelRoutes,
                        initialTopLevelRoute = saveState.topLevelRoute,
                        initialBackStacks = restoredBackStacks
                    )
                } catch (e: Exception) {
                    LogManager.w("NavigationState: Failed to restore navigation back stack", e)
                    NavigationState(startRoute, topLevelRoutes)
                }
            }
        )
    }
}
