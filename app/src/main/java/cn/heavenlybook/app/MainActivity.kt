package cn.heavenlybook.app

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import cn.heavenlybook.app.ui.theme.SerialPortForAndroidTheme
import com.hjq.permissions.XXPermissions
import com.hjq.permissions.permission.PermissionLists
import serialport.android.SerialPort

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        // 根据Android版本选择不同的权限策略
        val permissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // Android 13+ 使用新的媒体权限
            listOf(
                PermissionLists.getReadMediaImagesPermission(),
                PermissionLists.getWriteExercisePermission()
            )
        } else {
            // Android 12及以下使用MANAGE_EXTERNAL_STORAGE
            listOf(
                PermissionLists.getManageExternalStoragePermission()
            )
        }

        XXPermissions.with(this)
            .permissions(permissions)
            // 设置不触发错误检测机制（局部设置）
            //.unchecked()
            .request { grantedList, deniedList ->
                val allGranted = deniedList.isEmpty()
                if (!allGranted) {
                    // 判断请求失败的权限是否被用户勾选了不再询问的选项
                    val doNotAskAgain = XXPermissions.isDoNotAskAgainPermissions(this, deniedList)
                    // 在这里处理权限请求失败的逻辑
                    // ......
                    return@request
                }
                // 在这里处理权限请求成功的逻辑
                // ......
            }
        setContent {
            SerialPortForAndroidTheme {
                Scaffold(modifier = Modifier.fillMaxSize()) { innerPadding ->
                    Greeting(
                        name = "Android",
                        modifier = Modifier.padding(innerPadding)
                    )
                }
            }
        }
    }
}

@Composable
fun Greeting(name: String, modifier: Modifier = Modifier) {
    Text(
        text = "Hello $name!",
        modifier = modifier
    )
    Button(onClick = {
        var serialPort: SerialPort? = null
        try {
            serialPort = SerialPort.builder("/dev/ttyS0", 9600)
                .stopBits(1)
                .dataBits(8)
                .parity(0)
                .flowControl(0)
                .flags(0)
                .build()
            val fd = serialPort.open()
            // TODO: 在这里进行串口读写操作

            // 注意：使用完毕后必须关闭串口
            serialPort.close()
        } catch (e: SecurityException) {
            // 权限不足：需要ROOT权限或设备权限配置
            e.printStackTrace()
        } catch (e: IllegalArgumentException) {
            // 设备文件不存在或不可访问
            e.printStackTrace()
        } catch (e: Exception) {
            // 其他异常（如IO异常）
            e.printStackTrace()
        } finally {
            // 确保串口被关闭，防止资源泄漏
            try {
                serialPort?.close()
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }) {
        Text(text = "Click me")
    }
}

@Preview(showBackground = true)
@Composable
fun GreetingPreview() {
    SerialPortForAndroidTheme {
        Greeting("Android")
    }
}