package com.indo

import android.annotation.SuppressLint
import android.content.Context
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.Toast
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.textfield.TextInputEditText

/**
 * UI pengaturan GfyMultimedx (sesi login).
 *
 * Pola mengikuti recloudstream/TestPlugins (BlankFragment): resource milik
 * plugin tidak bisa dirujuk lewat R karena library di-build terpisah dari
 * app, jadi semua id di-lookup via [android.content.res.Resources.getIdentifier]
 * dengan [BuildConfig.LIBRARY_PACKAGE_NAME].
 */
@SuppressLint("DiscouragedApi")
class GfySettingsFragment(private val plugin: GfyMultimedxPlugin) : BottomSheetDialogFragment() {

    /** Resource id dari nama (lookup package library, bukan app). */
    private fun resId(type: String, name: String): Int? {
        val pkg = BuildConfig.LIBRARY_PACKAGE_NAME
        return plugin.resources?.getIdentifier(name, type, pkg)
    }

    @SuppressWarnings("UNCHECKED_CAST")
    private fun <T : View> View.findByName(name: String): T? {
        val id = resId("id", name) ?: return null
        return if (id == 0) null else findViewById(id)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        val layoutId = resId("layout", "fragment_gfy_multimedx_settings") ?: return null
        return inflater.inflate(plugin.resources?.getLayout(layoutId), container, false)
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)

        val ctx: Context = view.context
        val prefs = ctx.getSharedPreferences(GfyMultimedx.PREFS_NAME, Context.MODE_PRIVATE)

        val input: TextInputEditText? = view.findByName("cookieInput")
        val save: Button? = view.findByName("saveBtn")
        val clear: Button? = view.findByName("clearBtn")

        input?.setText(prefs.getString(GfyMultimedx.COOKIE_KEY, "") ?: "")

        save?.setOnClickListener {
            val cookie = input?.text?.toString()?.trim().orEmpty()
            prefs.edit().putString(GfyMultimedx.COOKIE_KEY, cookie).apply()
            Toast.makeText(
                ctx,
                if (cookie.isNotBlank()) "Sesi GfyMultimedx disimpan" else "Sesi GfyMultimedx dikosongkan",
                Toast.LENGTH_SHORT
            ).show()
            dismiss()
        }

        clear?.setOnClickListener {
            prefs.edit().remove(GfyMultimedx.COOKIE_KEY).apply()
            input?.setText("")
            Toast.makeText(ctx, "Sesi GfyMultimedx dihapus", Toast.LENGTH_SHORT).show()
        }
    }
}
