package com.eventtix.app

import android.app.Application
import com.eventtix.app.util.ThemePreferences
import org.osmdroid.config.Configuration
import java.io.File

class EventTixApp : Application() {
    override fun onCreate() {
        super.onCreate()
        ThemePreferences.applySavedTheme(this)
        configureOsmDroid()
    }

    private fun configureOsmDroid() {
        val osmConfig = Configuration.getInstance()
        osmConfig.load(this, getSharedPreferences("osmdroid_prefs", MODE_PRIVATE))
        osmConfig.userAgentValue = packageName
        val basePath = File(cacheDir, "osmdroid").apply { mkdirs() }
        osmConfig.osmdroidBasePath = basePath
        osmConfig.osmdroidTileCache = File(basePath, "tiles").apply { mkdirs() }
    }
}
