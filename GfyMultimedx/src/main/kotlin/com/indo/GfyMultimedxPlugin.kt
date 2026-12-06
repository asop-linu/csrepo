package com.indo

import android.content.Context
import androidx.appcompat.app.AppCompatActivity
import com.lagradost.cloudstream3.plugins.CloudstreamPlugin
import com.lagradost.cloudstream3.plugins.Plugin

@CloudstreamPlugin
class GfyMultimedxPlugin : Plugin() {
    private var activity: AppCompatActivity? = null

    override fun load(context: Context) {
        activity = context as? AppCompatActivity
        registerMainAPI(GfyMultimedx())

        // UI pengaturan sesi login (lihat design D2). Pola mengikuti
        // recloudstream/TestPlugins ExamplePlugin.
        openSettings = {
            val frag = GfySettingsFragment(this)
            activity?.let {
                frag.show(it.supportFragmentManager, "GfyMultimedxSettings")
            }
        }
    }
}
