package dev.kalle.calendars
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
@Composable fun savedList(key: String, legacyKey: String? = null, leadingItems: Int = 0): LazyListState {
    val prefs = LocalContext.current.getSharedPreferences("scroll", 0)
    val state = remember(key) {
        val oldIndex = legacyKey?.let { prefs.getInt("$it-index", 0) } ?: 0
        val oldOffset = legacyKey?.let { prefs.getInt("$it-offset", 0) } ?: 0
        val migratedIndex = if (oldIndex > 0 || oldOffset > 0) oldIndex + leadingItems else 0
        LazyListState(prefs.getInt("$key-index", migratedIndex), prefs.getInt("$key-offset", oldOffset))
    }
    LaunchedEffect(state) {
        snapshotFlow { state.firstVisibleItemIndex to state.firstVisibleItemScrollOffset }.collect {
            prefs.edit().putInt("$key-index", it.first).putInt("$key-offset", it.second).apply()
        }
    }
    return state
}
