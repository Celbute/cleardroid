package br.com.cleardroid.ui.common

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import br.com.cleardroid.domain.model.Destination
import br.com.cleardroid.ui.apps.AppsActivity
import br.com.cleardroid.ui.cleaning.FoldersActivity
import br.com.cleardroid.ui.files.FileMode
import br.com.cleardroid.ui.files.FilesActivity
import br.com.cleardroid.ui.settings.SettingsActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder

/** Abre o destino oficial de cada recomendação. Nada é executado sem a participação do usuário. */
fun BaseActivity.go(target: Destination) {
    when (target) {
        Destination.LARGE -> files(FileMode.LARGE)
        Destination.DUPLICATES -> files(FileMode.DUPLICATES)
        Destination.INSTALLERS -> files(FileMode.INSTALLERS)
        Destination.DOWNLOADS -> files(FileMode.DOWNLOADS)
        Destination.APPS -> startActivity(Intent(this, AppsActivity::class.java))
        Destination.CACHE -> startActivity(Intent(this, AppsActivity::class.java).putExtra(AppsActivity.BY_CACHE, true))
        Destination.FOLDERS -> startActivity(Intent(this, FoldersActivity::class.java))
        Destination.BATTERY_USAGE -> open(Intent(Intent.ACTION_POWER_USAGE_SUMMARY))
        Destination.PERMISSIONS -> startActivity(Intent(this, SettingsActivity::class.java))
        Destination.STORAGE_SETTINGS -> open(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS))
        Destination.UPDATES -> open(Intent(if (Build.VERSION.SDK_INT >= 26) Settings.ACTION_DEVICE_INFO_SETTINGS else Settings.ACTION_SETTINGS))
        Destination.BATTERY -> open(Intent(Settings.ACTION_BATTERY_SAVER_SETTINGS))
        Destination.RESTART -> MaterialAlertDialogBuilder(this).setTitle("Como reiniciar")
            .setMessage(if (isTv) "Abra Configurações › Sistema › Reiniciar (o nome varia com a marca). Outra opção é tirar a TV ou o aparelho da tomada por um minuto. O Android não permite que aplicativos façam isso por você." else "Segure o botão de energia (em alguns modelos, junto com o de aumentar volume) e toque em Reiniciar. O Android não permite que aplicativos façam isso por você.")
            .setPositiveButton("Entendi", null).present()
    }
}

fun BaseActivity.files(mode: FileMode) = startActivity(Intent(this, FilesActivity::class.java).putExtra(FilesActivity.MODE, mode.name))

fun BaseActivity.appDetails(pkg: String) = open(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", pkg, null)))
