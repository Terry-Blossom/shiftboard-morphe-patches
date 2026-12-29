package app.terryblossom.shiftboard.patches.csvexport

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import com.android.tools.smali.dexlib2.AccessFlags

/**
 * Matches `PrivateSettingActivity.onCreate(Bundle)` (the 設定 tab screen)
 * and its `setContentView(R.layout.activity_private_setting)` call.
 *
 * The patch injects an `invoke-static` right after that call so the
 * extension can add the CSV export row to the settings list.
 */
object PrivateSettingOnCreateFingerprint : Fingerprint(
    definingClass = "Ljp/co/recruit/shiftboard/activity/setting/PrivateSettingActivity;",
    name = "onCreate",
    accessFlags = listOf(AccessFlags.PROTECTED),
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;"),
    filters = listOf(
        methodCall(
            definingClass = "Ljp/co/recruit/shiftboard/activity/BaseTabFragmentActivity;",
            name = "setContentView",
            parameters = listOf("I"),
            returnType = "V"
        )
    )
)
