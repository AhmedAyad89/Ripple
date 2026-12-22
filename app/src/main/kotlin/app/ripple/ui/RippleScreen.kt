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

/** One tab per verb: log, look. Talk joins them with the coach. */
private enum class Tab(@param:StringRes val title: Int, @param:DrawableRes val icon: Int) {
    Today(R.string.tab_today, R.drawable.ic_today),
    Overview(R.string.tab_overview, R.drawable.ic_overview)
}

private const val LOOK_UP = "look up"

@Composable
fun RippleScreen(
    today: TodayViewModel,
    overview: OverviewViewModel,
    lookUp: LookUpViewModel,
    entry: EntryViewModel,
    settings: SettingsViewModel
) {
    var tab by rememberSaveable { mutableStateOf(Tab.Today) }
    var inSettings by rememberSaveable { mutableStateOf(false) }
    var openEntry by rememberSaveable { mutableStateOf<Long?>(null) }
    var isLookingUp by rememberSaveable { mutableStateOf(false) }
    // Its kind and its name, which can be kept while Android has the app closed.
    var openTopic by rememberSaveable { mutableStateOf<Pair<Topic.Kind, String>?>(null) }
    SayOnce(entry.problem, entry::problemShown)
    // Remembers how far a tab, the search or a page was scrolled while something is open over it.
    val kept = rememberSaveableStateHolder()

    // Once closed they are forgotten, so that they open afresh.
    fun closeTopic() {
        openTopic?.let(kept::removeState)
        openTopic = null
    }

    fun closeLookUp() {
        kept.removeState(LOOK_UP)
        lookUp.clear()
        isLookingUp = false
    }
    val covered = inSettings || openEntry != null || isLookingUp
    BackHandler(enabled = covered || tab != Tab.Today) {
        when {
            inSettings -> inSettings = false
            openEntry != null -> openEntry = null
            openTopic != null -> closeTopic()
            isLookingUp -> closeLookUp()
            else -> tab = Tab.Today
        }
    }

    Scaffold(bottomBar = {
        if (!covered) {
            TabBar(selected = tab, onSelect = { tab = it })
        }
    }) { padding ->
        Box(Modifier.padding(padding).consumeWindowInsets(padding).imePadding()) {
            val id = openEntry
            val topic = openTopic
            when {
                inSettings -> SettingsScreen(settings, onBack = { inSettings = false })

                id != null -> EntryScreen(entry, EntryId(id), onBack = { openEntry = null })

                topic != null -> kept.SaveableStateProvider(topic) {
                    TopicScreen(
                        lookUp,
                        Topic(topic.first, topic.second),
                        onOpen = { openEntry = it.value },
                        onBack = ::closeTopic
                    )
                }

                isLookingUp -> kept.SaveableStateProvider(LOOK_UP) {
                    LookUpScreen(lookUp, onOpen = { openTopic = it.kind to it.name }, onBack = ::closeLookUp)
                }

                else -> kept.SaveableStateProvider(tab) {
                    when (tab) {
                        Tab.Today -> TodayScreen(
                            today,
                            entry,
                            onOpen = { openEntry = it.value },
                            onOpenSettings = { inSettings = true }
                        )

                        Tab.Overview -> OverviewScreen(
                            overview,
                            entry,
                            onOpen = { openEntry = it.value },
                            onLookUp = { isLookingUp = true }
                        )
                    }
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
