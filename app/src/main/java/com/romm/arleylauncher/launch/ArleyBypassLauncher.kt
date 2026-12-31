package com.romm.arleylauncher.launch

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.romm.arleylauncher.data.Game

/** Integration hypothesis: send the Fake ROM content URI to the known ArleyBypass activity.
 * Must be verified on-device before treating direct game launch as supported. */
class ArleyBypassLauncher(private val context: Context) {
    fun launch(game: Game): Result<Unit> = runCatching {
        val uri = Uri.parse(game.fakeRomUri)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            component = android.content.ComponentName(
                "com.arley4d.bypassarley4d",
                "com.arley4d.bypassarley4d.MainActivity"
            )
            setDataAndType(uri, "application/octet-stream")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}
