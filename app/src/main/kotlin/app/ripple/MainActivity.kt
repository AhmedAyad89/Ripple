package app.ripple

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import app.ripple.ui.RippleScreen
import app.ripple.ui.RippleTheme
import app.ripple.work.CatchUp
import app.ripple.work.ImportJobs
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var catchUp: CatchUp

    @Inject lateinit var imports: ImportJobs

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RippleTheme {
                RippleScreen(hiltViewModel(), hiltViewModel(), hiltViewModel(), hiltViewModel())
            }
        }
    }

    override fun onStart() {
        super.onStart()
        catchUp.wake()
        imports.wake()
    }
}
