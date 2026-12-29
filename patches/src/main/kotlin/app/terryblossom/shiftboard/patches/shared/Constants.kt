package app.terryblossom.shiftboard.patches.shared

import app.morphe.patcher.patch.ApkFileType
import app.morphe.patcher.patch.AppTarget
import app.morphe.patcher.patch.Compatibility

object Constants {
    val COMPATIBILITY_SHIFTBOARD = Compatibility(
        name = "シフトボード",
        packageName = "jp.co.recruit.shiftboard",
        apkFileType = ApkFileType.APK,
        appIconColor = 0x00AF00,
        targets = listOf(
            // Verified with the 5.96.0 APK (versionCode 59600).
            AppTarget(
                version = "5.96.0",
                description = "Verified APK (versionCode 59600)."
            ),
            // Newer versions (5.99.0 is the latest on Uptodown) are not tested.
            AppTarget(
                version = null,
                isExperimental = true,
                description = "Untested app versions. The patch only relies on the Settings activity and its setContentView call."
            )
        )
    )
}
