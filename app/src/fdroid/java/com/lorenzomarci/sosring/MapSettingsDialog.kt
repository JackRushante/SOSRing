package com.lorenzomarci.sosring

import android.content.Context
import android.content.DialogInterface
import android.view.LayoutInflater
import android.view.View
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.lorenzomarci.sosring.databinding.DialogMapProviderBinding

object MapSettingsDialog {

    fun show(context: Context, onChanged: () -> Unit) {
        val store = MapSourceStore(context)
        val form = DialogMapProviderBinding.inflate(LayoutInflater.from(context))
        form.etEsriKey.setText(store.esriKey)
        form.etCustomUrl.setText(store.customUrl)
        form.rgMapProvider.setOnCheckedChangeListener { _, _ -> showFields(form) }
        form.rgMapProvider.check(
            when (store.choice) {
                MapProviderChoice.OSM -> R.id.rbMapOsm
                MapProviderChoice.ESRI -> R.id.rbMapEsri
                MapProviderChoice.CUSTOM -> R.id.rbMapCustom
            }
        )
        val dialog = MaterialAlertDialogBuilder(context)
            .setTitle(R.string.map_settings_title)
            .setView(form.root)
            .setPositiveButton(R.string.btn_save, null)
            .setNegativeButton(R.string.btn_cancel, null)
            .show()
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener {
            if (save(context, store, form)) {
                dialog.dismiss()
                onChanged()
            }
        }
    }

    private fun showFields(form: DialogMapProviderBinding) {
        val choice = choiceOf(form)
        form.groupEsri.visibility = if (choice == MapProviderChoice.ESRI) View.VISIBLE else View.GONE
        form.groupCustom.visibility = if (choice == MapProviderChoice.CUSTOM) View.VISIBLE else View.GONE
    }

    private fun save(context: Context, store: MapSourceStore, form: DialogMapProviderBinding): Boolean {
        val choice = choiceOf(form)
        val key = form.etEsriKey.text?.toString().orEmpty()
        val url = form.etCustomUrl.text?.toString().orEmpty()
        val keyMissing = choice == MapProviderChoice.ESRI && MapSourcePolicy.esri(key) == null
        val urlWrong = choice == MapProviderChoice.CUSTOM && MapSourcePolicy.custom(url) == null
        form.tilEsriKey.error = if (keyMissing) context.getString(R.string.map_esri_key_missing) else null
        form.tilCustomUrl.error = if (urlWrong) context.getString(R.string.map_custom_url_wrong) else null
        if (keyMissing || urlWrong) return false
        store.choice = choice
        store.esriKey = key
        store.customUrl = url
        return true
    }

    private fun choiceOf(form: DialogMapProviderBinding): MapProviderChoice =
        when (form.rgMapProvider.checkedRadioButtonId) {
            R.id.rbMapEsri -> MapProviderChoice.ESRI
            R.id.rbMapCustom -> MapProviderChoice.CUSTOM
            else -> MapProviderChoice.OSM
        }
}
