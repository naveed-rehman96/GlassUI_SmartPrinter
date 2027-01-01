package com.glassprint.scanner.app.util.ui

import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.result.ActivityResultLauncher
import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import com.glassprint.scanner.app.R

/**
 * Asks for a runtime permission in context: a short "why we need this" sheet first, then the
 * system prompt. If the user has permanently denied it, offers a shortcut to the app settings.
 */
object PermissionHelper {

    fun isGranted(activity: Activity, permission: String) =
        ContextCompat.checkSelfPermission(activity, permission) == PackageManager.PERMISSION_GRANTED

    fun requestWithRationale(
        activity: Activity,
        permission: String,
        launcher: ActivityResultLauncher<String>,
        @StringRes title: Int,
        @StringRes message: Int,
        @DrawableRes icon: Int = 0,
        onGranted: () -> Unit
    ) {
        if (isGranted(activity, permission)) {
            onGranted()
            return
        }
        AppDialog.with(activity)
            .kind(FeedbackKind.INFO)
            .apply { if (icon != 0) icon(icon) }
            .title(title)
            .message(message)
            .primary(R.string.perm_continue) { launcher.launch(permission) }
            .secondary(R.string.perm_not_now)
            .show()
    }

    /** True when the system will no longer show the prompt, so only Settings can grant it. */
    fun isPermanentlyDenied(activity: Activity, permission: String) =
        !isGranted(activity, permission) && !ActivityCompat.shouldShowRequestPermissionRationale(activity, permission)

    fun showOpenSettings(activity: Activity, @StringRes message: Int) {
        AppDialog.with(activity)
            .kind(FeedbackKind.WARNING)
            .title(R.string.perm_denied_title)
            .message(message)
            .primary(R.string.perm_open_settings) { openAppSettings(activity) }
            .secondary(R.string.perm_not_now)
            .show()
    }

    fun openAppSettings(activity: Activity) {
        activity.startActivity(
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null))
        )
    }
}
