package jp.nananek.elaws

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.lifecycle.viewmodel.compose.viewModel
import jp.nananek.elaws.ui.ElawsApp
import jp.nananek.elaws.ui.theme.ElawsTheme
import jp.nananek.elaws.ui.viewmodel.AppViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)

        // Debug-only shortcut for local emulator screenshots. Release builds
        // never read these extras because BuildConfig.DEBUG is false.
        val debugServer = if (BuildConfig.DEBUG) intent.getStringExtra("debugServer") else null
        val debugUser = if (BuildConfig.DEBUG) intent.getStringExtra("debugUsername") else null
        val debugPass = if (BuildConfig.DEBUG) intent.getStringExtra("debugPassword") else null

        setContent {
            ElawsTheme {
                val app: AppViewModel = viewModel(factory = AppViewModel.Factory)
                LaunchedEffect(debugServer, debugUser, debugPass) {
                    if (debugServer != null && debugUser != null && debugPass != null) {
                        app.login(debugServer, debugUser, debugPass)
                    }
                }
                ElawsApp(app)
            }
        }
    }
}
