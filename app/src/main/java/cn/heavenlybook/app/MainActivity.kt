package cn.heavenlybook.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import cn.heavenlybook.app.ui.navigation.AppNavigation
import cn.heavenlybook.app.ui.theme.SerialPortForAndroidTheme
import com.hjq.permissions.XXPermissions
import com.hjq.permissions.permission.PermissionLists

class MainActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestPermissions()
        setContent {
            SerialPortForAndroidTheme {
                AppNavigation()
            }
        }
    }

    private fun requestPermissions() {
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            listOf(PermissionLists.getReadMediaImagesPermission())
        } else {
            listOf(PermissionLists.getManageExternalStoragePermission())
        }
        XXPermissions.with(this)
            .permissions(permissions)
            .request { _, _ -> }
    }
}
