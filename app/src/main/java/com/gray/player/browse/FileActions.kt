package com.gray.player.browse

import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.widget.Toast
import androidx.activity.compose.ManagedActivityResultLauncher
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.ActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.gray.player.data.Video

/**
 * Rename, delete and share. Android only lets an app change other apps' media after the user
 * confirms in a system dialog, so each change goes through [launcher] and finishes in [onResult].
 */
class FileActions(private val context: Context, private val onChanged: () -> Unit) {
    lateinit var launcher: ManagedActivityResultLauncher<IntentSenderRequest, ActivityResult>
    private var pending: (() -> Unit)? = null

    fun onResult(ok: Boolean) {
        if (ok) runCatching { pending?.invoke() }.onFailure { toast("Couldn't finish: ${it.message}") }
        pending = null
        onChanged()
    }

    /** Moves to the system trash (restorable for 30 days from the Files app) on Android 11+. */
    fun delete(videos: List<Video>) {
        if (videos.isEmpty()) return
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= 30) {
            pending = null
            launch(MediaStore.createTrashRequest(resolver, videos.map { it.uri }, true).intentSender)
            return
        }
        // shortcut: Android 10 can only ask about one file at a time, so multi-delete there removes just the first.
        guarded(videos.first().uri) { resolver.delete(videos.first().uri, null, null) }
    }

    fun rename(video: Video, newBaseName: String) {
        val ext = video.name.substringAfterLast('.', "")
        val name = newBaseName.trim().let { if (ext.isEmpty()) it else "$it.$ext" }
        if (newBaseName.isBlank() || name == video.name) return
        val apply = {
            context.contentResolver.update(
                video.uri,
                ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, name) },
                null, null,
            )
            Unit
        }
        if (Build.VERSION.SDK_INT >= 30) {
            pending = apply
            launch(MediaStore.createWriteRequest(context.contentResolver, listOf(video.uri)).intentSender)
        } else {
            guarded(video.uri, apply)
        }
    }

    fun share(videos: List<Video>) {
        if (videos.isEmpty()) return
        val intent = if (videos.size == 1) {
            Intent(Intent.ACTION_SEND).putExtra(Intent.EXTRA_STREAM, videos.first().uri)
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList<Uri>(videos.map { it.uri }))
        }
        context.startActivity(Intent.createChooser(intent.setType("video/*").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION), null))
    }

    private fun guarded(uri: Uri, action: () -> Unit) {
        try {
            action()
            onChanged()
        } catch (e: RecoverableSecurityException) {
            pending = action
            launch(e.userAction.actionIntent.intentSender)
        } catch (e: Exception) {
            toast("Couldn't change ${uri.lastPathSegment}: ${e.message}")
        }
    }

    private fun launch(sender: android.content.IntentSender) = launcher.launch(IntentSenderRequest.Builder(sender).build())

    private fun toast(text: String) = Toast.makeText(context, text, Toast.LENGTH_LONG).show()
}

@Composable
fun rememberFileActions(onChanged: () -> Unit): FileActions {
    val context = LocalContext.current
    val actions = remember { FileActions(context, onChanged) }
    actions.launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        actions.onResult(it.resultCode == Activity.RESULT_OK)
    }
    return actions
}
