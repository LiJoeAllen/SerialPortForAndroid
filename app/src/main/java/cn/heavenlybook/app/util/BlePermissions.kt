package cn.heavenlybook.app.util

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

/**
 * BLE 连接所需运行时权限。
 *
 * - Android 12+（API 31+）：连接 GATT 需要运行时权限 [Manifest.permission.BLUETOOTH_CONNECT]
 * - Android 11 及以下：BLUETOOTH / BLUETOOTH_ADMIN 为安装期权限，无需运行时申请
 */
object BlePermissions {

    fun required(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            emptyArray()
        }

    fun allGranted(context: Context): Boolean =
        required().all {
            context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
        }
}
