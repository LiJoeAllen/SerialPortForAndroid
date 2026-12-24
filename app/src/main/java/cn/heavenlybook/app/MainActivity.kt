package cn.heavenlybook.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import cn.heavenlybook.app.ui.navigation.AppNavigation
import cn.heavenlybook.app.ui.theme.SerialPortForAndroidTheme

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SerialPortForAndroidTheme {
                AppNavigation()
            }
        }
    }
}
