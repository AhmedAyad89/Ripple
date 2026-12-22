package app.ripple.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.ripple.core.Topic
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

/** Something that opens over the tabs. */
@Serializable
sealed interface Page {
    /** What its state is kept under. */
    val key: String get() = toString()

    @Serializable
    data object Settings : Page

    @Serializable
    data class Entry(val id: Long) : Page

    @Serializable
    data object LookUp : Page

    @Serializable
    data class Note(val id: Long) : Page

    @Serializable
    data class About(val kind: Topic.Kind, val name: String) : Page
}

/** The pages that are open, each over the one before it. Kept while Android has the app closed. */
class Pages(open: List<Page> = emptyList()) {
    var open by mutableStateOf(open)
        private set

    val top: Page? get() = open.lastOrNull()

    /** Opens [page] over [from], or over the tabs. Once something is over [from], a second quick tap there does nothing. */
    fun open(page: Page, from: Page? = null) {
        if (top == from) open = open + page
    }

    /** Closes [page] if it is on top, so that it can only be closed once. Says whether it did. */
    fun close(page: Page): Boolean {
        if (top != page) return false
        open = open.dropLast(1)
        return true
    }

    fun closeAll() {
        open = emptyList()
    }

    companion object {
        val Saver = Saver<Pages, String>(
            save = { Json.encodeToString(it.open) },
            restore = {
                try {
                    Pages(Json.decodeFromString<List<Page>>(it))
                } catch (_: SerializationException) {
                    // From before an update of the app that changed the pages. None is open then.
                    null
                }
            }
        )
    }
}

@Composable
fun rememberPages(): Pages = rememberSaveable(saver = Pages.Saver) { Pages() }
