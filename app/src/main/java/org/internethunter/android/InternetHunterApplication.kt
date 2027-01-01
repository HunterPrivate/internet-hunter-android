package org.internethunter.android

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.os.Build
import io.nekohasekai.libbox.SetupOptions
import io.nekohasekai.libbox.setup
import org.internethunter.android.profiles.EncryptedProfileStore

class InternetHunterApplication : Application() {
    val profileStore: EncryptedProfileStore by lazy { EncryptedProfileStore(this) }

    @Volatile private var libboxInitialized = false

    override fun onCreate() {
        super.onCreate()
        application = this
    }

    @Synchronized
    fun ensureLibboxInitialized() {
        if (libboxInitialized) return
        val workDir = getExternalFilesDir(null) ?: filesDir
        setup(SetupOptions(
            basePath = filesDir.absolutePath,
            workingPath = workDir.absolutePath,
            tempPath = cacheDir.absolutePath,
            fixAndroidStack = false,
            commandServerListenPort = 0,
            commandServerSecret = "",
            logMaxLines = 1000,
            debug = BuildConfig.DEBUG,
            crashReportSource = "InternetHunter",
            appVersion = BuildConfig.VERSION_CODE.toString(),
            appMarketingVersion = BuildConfig.VERSION_NAME,
            oomKillerEnabled = false,
            oomKillerDisabled = false,
            oomMemoryLimit = 0L,
            powerReportEnabled = false,
            platformMetadata = "Android/${Build.VERSION.SDK_INT} ${Build.MANUFACTURER} ${Build.MODEL}",
        ))
        libboxInitialized = true
    }

    companion object {
        lateinit var application: InternetHunterApplication
            private set

        val connectivity: ConnectivityManager by lazy {
            application.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        }
    }
}
