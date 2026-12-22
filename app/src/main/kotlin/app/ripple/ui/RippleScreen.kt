package app.ripple.ui

import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import app.ripple.R
import app.ripple.core.EntryId
import app.ripple.core.Topic
import app.ripple.data.Note
import app.ripple.ui.coach.CoachScreen
import app.ripple.ui.coach.CoachViewModel
import app.ripple.ui.coach.NoteScreen
import app.ripple.ui.coach.NotebookViewModel
import app.ripple.ui.entry.EntryScreen
import app.ripple.ui.entry.EntryViewModel
import app.ripple.ui.lookup.LookUpScreen
import app.ripple.ui.lookup.LookUpViewModel
import app.ripple.ui.lookup.TopicScreen
import app.ripple.ui.overview.OverviewScreen
import app.ripple.ui.overview.OverviewViewModel
import app.ripple.ui.settings.SettingsScreen
import app.ripple.ui.settings.SettingsViewModel
import app.ripple.ui.today.TodayScreen
import app.ripple.ui.today.TodayViewModel

/** One tab per verb: log, look, talk. */
private enum class Tab(@param:StringRes val title: Int, @param:DrawableRes val icon: Int) {
    Today(R.string.tab_today, R.drawable.ic_today),
    Overview(R.string.tab_overview, R.drawable.ic_overview),
    Coach(R.string.tab_coach, R.drawable.ic_coach)
}

@Composable
fun RippleScreen(
    today: TodayViewModel,
    overview: OverviewViewModel,
    coach: CoachViewModel,
    notebook: NotebookViewModel,
    lookUp: LookUpViewModel,
    entry: EntryViewModel,
    settings: SettingsViewModel,
    isCoachWanted: Boolean = false,
    onAtCoach: () -> Unit = {}
) {
    var tab by rememberSaveable { mutableStateOf(Tab.Today) }
    val pages = rememberPages()
    SayOnce(entry.problem, entry::problemShown)
    // Remembers how far a tab or a page was scrolled while something is open over it.
    val kept = rememberSaveableStateHolder()

    // Once closed it is forgotten, so that it opens afresh.
    fun close(page: Page) {
        if (!pages.close(page)) return
        kept.removeState(page.key)
        if (page == Page.LookUp) lookUp.clear()
    }

    LaunchedEffect(isCoachWanted) {
        if (!isCoachWanted) return@LaunchedEffect
        // Not forgotten as when the user closes them, since something may be half written there.
        pages.closeAll()
        tab = Tab.Coach
        onAtCoach()
    }

    val page = pages.top
    BackHandler(enabled = page != null || tab != Tab.Today) {
        if (page != null) close(page) else tab = Tab.Today
    }

    Scaffold(bottomBar = {
        if (page == null) {
            TabBar(selected = tab, onSelect = { tab = it })
        }
    }) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding).imePadding()) {
            kept.SaveableStateProvider(page?.key ?: tab) {
                val onOpen = { id: EntryId -> pages.open(Page.Entry(id.value), from = page) }
                when (page) {
                    null -> when (tab) {
                        Tab.Today -> TodayScreen(
                            today,
                            entry,
                            onOpen,
                            onOpenSettings = { pages.open(Page.Settings) }
                        )

                        Tab.Overview -> OverviewScreen(
                            overview,
                            entry,
                            onOpen,
                            onLookUp = { pages.open(Page.LookUp) }
                        )

                        Tab.Coach -> CoachScreen(
                            coach,
                            notebook,
                            onOpen,
                            onOpenNote = { pages.open(Page.Note(it.value)) }
                        )
                    }

                    Page.Settings -> SettingsScreen(settings, onBack = { close(page) })

                    is Page.Entry -> EntryScreen(entry, EntryId(page.id), onBack = { close(page) })

                    is Page.Note -> NoteScreen(
                        notebook,
                        Note.Id(page.id),
                        onTalk = {
                            close(page)
                            coach.startWith(it)
                        },
                        onBack = { close(page) }
                    )

                    Page.LookUp -> LookUpScreen(
                        lookUp,
                        onOpen = { pages.open(Page.About(it.kind, it.name), from = page) },
                        onBack = { close(page) }
                    )

                    is Page.About -> TopicScreen(
                        lookUp,
                        Topic(page.kind, page.name),
                        onOpen,
                        onBack = { close(page) }
                    )
                }
            }
        }
    }
}

@Composable
private fun TabBar(selected: Tab, onSelect: (Tab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column {
        HorizontalDivider(color = colors.outlineVariant)
        NavigationBar(containerColor = colors.surface) {
            Tab.entries.forEach { tab ->
                NavigationBarItem(
                    selected = tab == selected,
                    onClick = { onSelect(tab) },
                    icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                    label = { Text(stringResource(tab.title), style = MaterialTheme.typography.labelSmall) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = colors.primary,
                        selectedTextColor = colors.primary,
                        indicatorColor = colors.primaryContainer,
                        unselectedIconColor = colors.onSurfaceVariant,
                        unselectedTextColor = colors.onSurfaceVariant
                    )
                )
            }
        }
    }
}
