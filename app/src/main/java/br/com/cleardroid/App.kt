package br.com.cleardroid

import android.app.Application
import android.content.Context
import android.os.Environment
import androidx.room.Room
import br.com.cleardroid.analyzer.AnalyzeDevice
import br.com.cleardroid.analyzer.ScanController
import br.com.cleardroid.analyzer.apps.AppAnalyzer
import br.com.cleardroid.analyzer.files.AppFiles
import br.com.cleardroid.analyzer.files.EmptyFolders
import br.com.cleardroid.analyzer.files.FileIdentity
import br.com.cleardroid.analyzer.files.FileScanner
import br.com.cleardroid.analyzer.memory.DeviceAnalyzer
import br.com.cleardroid.analyzer.memory.RamMonitor
import br.com.cleardroid.analyzer.storage.StorageAnalyzer
import br.com.cleardroid.cleaner.CleanController
import br.com.cleardroid.data.OwnCache
import br.com.cleardroid.data.TuningSource
import br.com.cleardroid.ui.files.Thumbs
import br.com.cleardroid.data.local.AppDatabase
import br.com.cleardroid.data.preferences.Preferences
import br.com.cleardroid.data.preferences.ThemePreference
import br.com.cleardroid.permissions.PermissionManager
import br.com.cleardroid.work.Notifier
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class App : Application() {
    val container by lazy { AppContainer(this) }

    @Suppress("DEPRECATION")
    override fun onCreate() {
        super.onCreate()
        FileIdentity.primary = Environment.getExternalStorageDirectory().path
        container.theme.apply()
    }

    override fun onTrimMemory(level: Int) { super.onTrimMemory(level); container.thumbs.clear() }
}

/** Injeção de dependências manual. */
class AppContainer(context: Context) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val db = Room.databaseBuilder(context, AppDatabase::class.java, "cleardroid.db").addMigrations(AppDatabase.V1_TO_V2, AppDatabase.V2_TO_V3, AppDatabase.V3_TO_V4).build()
    val files = db.files()
    val history = db.history()
    val preferences = Preferences(context)
    val theme = ThemePreference(context)
    val permissions = PermissionManager(context)
    val notifier = Notifier(context, preferences)
    val device = DeviceAnalyzer(context, StorageAnalyzer(context))
    val tuning = TuningSource(context, preferences)
    val ram = RamMonitor(context, history)
    val thumbs = Thumbs(context)
    val scanner = FileScanner(context, files, permissions, tuning)
    val apps = AppAnalyzer(context, permissions)
    val analyze = AnalyzeDevice(context, device, scanner, apps, permissions, files, history, preferences, tuning)
    val appFiles = AppFiles(files, scanner, permissions, analyze.indexLock)
    val emptyFolders = EmptyFolders(context, permissions, scanner)
    val ownCache = OwnCache(context)
    val scans = ScanController(scope, analyze)
    val cleaning = CleanController(context, scope, files, history, device, analyze, notifier)
}
