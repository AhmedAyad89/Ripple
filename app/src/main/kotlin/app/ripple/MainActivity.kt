package app.ripple

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.ripple.days.DayBuild
import app.ripple.ui.RippleScreen
import app.ripple.ui.RippleTheme
import app.ripple.work.Answering
import app.ripple.work.BackupJob
import app.ripple.work.CatchUp
import app.ripple.work.ImportJobs
import app.ripple.work.RoundsJob
import app.ripple.work.WeeklyNotification
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var catchUp: CatchUp

    @Inject lateinit var answering: Answering

    @Inject lateinit var imports: ImportJobs

    @Inject lateinit var rounds: RoundsJob

    @Inject lateinit var backups: BackupJob

    @Inject lateinit var dayBuild: DayBuild

    /** The notification was tapped, and the screen hasn't gone to the coach yet. */
    private var isCoachWanted by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // When Android brings the app back, the tap that once opened it is long past.
        if (savedInstanceState == null) onNewIntent(intent)
        setContent {
            RippleTheme {
                RippleScreen(
                    today = hiltViewModel(),
                    overview = hiltViewModel(),
                    coach = hiltViewModel(),
                    notebook = hiltViewModel(),
                    lookUp = hiltViewModel(),
                    entry = hiltViewModel(),
                    settings = hiltViewModel(),
                    isCoachWanted = isCoachWanted,
                    onAtCoach = { isCoachWanted = false }
                )
            }
        }
        // What came in while the app was closed is made up for at once, so there is no need to go on without it.
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { dayBuild.keepUp() } }
    }

    /** Also comes while the app is open, which then keeps everything as it was. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == WeeklyNotification.OPEN_COACH) isCoachWanted = true
    }

    override fun onStart() {
        super.onStart()
        catchUp.wake()
        answering.wake()
        imports.wake()
        rounds.keepGoing()
        backups.wake()
    }
}
