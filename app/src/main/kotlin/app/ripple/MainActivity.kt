package app.ripple

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import app.ripple.ui.RippleScreen
import app.ripple.ui.RippleTheme
import app.ripple.work.CatchUp
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject lateinit var catchUp: CatchUp

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            RippleTheme {
                RippleScreen()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        catchUp.wake()
    }
}
