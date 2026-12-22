package app.ripple

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import app.ripple.days.DayBuild
import app.ripple.ui.RippleScreen
import app.ripple.ui.RippleTheme
import app.ripple.work.CatchUp
import app.ripple.work.ImportJobs
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var catchUp: CatchUp

    @Inject lateinit var imports: ImportJobs

    @Inject lateinit var dayBuild: DayBuild

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RippleTheme {
                RippleScreen(hiltViewModel(), hiltViewModel(), hiltViewModel(), hiltViewModel(), hiltViewModel())
            }
        }
        // What came in while the app was closed is made up for at once, so there is no need to go on without it.
        lifecycleScope.launch { repeatOnLifecycle(Lifecycle.State.STARTED) { dayBuild.keepUp() } }
    }

    override fun onStart() {
        super.onStart()
        catchUp.wake()
        imports.wake()
    }
}
