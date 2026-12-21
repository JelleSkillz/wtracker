package be.jellepauwels.wtracker

import android.os.Bundle
import android.content.Intent
import androidx.activity.ComponentActivity
import be.jellepauwels.wtracker.route.IncomingGpx
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import be.jellepauwels.wtracker.ui.theme.WandelTheme
import org.maplibre.android.MapLibre

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapLibre.getInstance(this)
        enableEdgeToEdge()
        if (savedInstanceState == null) IncomingGpx.handle(intent)
        setContent {
            WandelTheme {
                WandelApp()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        IncomingGpx.handle(intent)
    }
}
