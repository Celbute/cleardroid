package br.com.cleardroid.ui.common

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.result.contract.ActivityResultContracts

const val GRANT = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

/** Seletor oficial de pastas; a entrada é a pasta em que ele deve abrir. */
class PickFolder : ActivityResultContracts.OpenDocumentTree() {
    override fun createIntent(context: Context, input: Uri?) = super.createIntent(context, input)
        .putExtra(Intent.EXTRA_LOCAL_ONLY, true).addFlags(GRANT or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
}

/** Guarda o acesso para as próximas vezes. Devolve quantos o Android permitiu. */
fun BaseActivity.holdAccess(uris: List<Uri>) = uris.count { uri ->
    runCatching { contentResolver.takePersistableUriPermission(uri, GRANT) }.isSuccess ||
        runCatching { contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION) }.isSuccess
}
