package br.com.cleardroid.permissions

import android.Manifest.permission.*
import android.app.AppOpsManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Process
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import br.com.cleardroid.compatibility.Compat

enum class Access { FULL, PARTIAL, NONE }

class PermissionManager(private val context: Context) {
    fun filePermissions(): Array<String> = when {
        Compat.partialMedia -> arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_AUDIO, READ_MEDIA_VISUAL_USER_SELECTED)
        Compat.granularMedia -> arrayOf(READ_MEDIA_IMAGES, READ_MEDIA_VIDEO, READ_MEDIA_AUDIO)
        Compat.systemDelete -> arrayOf(READ_EXTERNAL_STORAGE)
        else -> arrayOf(READ_EXTERNAL_STORAGE, WRITE_EXTERNAL_STORAGE)
    }

    fun fileAccess(): Access {
        val needed = filePermissions().filter { it != "android.permission.READ_MEDIA_VISUAL_USER_SELECTED" }
        return when {
            needed.all(::granted) -> Access.FULL
            filePermissions().any(::granted) -> Access.PARTIAL
            else -> Access.NONE
        }
    }

    fun notifications() = NotificationManagerCompat.from(context).areNotificationsEnabled()

    @Suppress("DEPRECATION")
    fun usageAccess(): Boolean {
        val ops = context.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val mode = ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return if (mode == AppOpsManager.MODE_DEFAULT) granted(PACKAGE_USAGE_STATS) else mode == AppOpsManager.MODE_ALLOWED
    }

    private fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
}
