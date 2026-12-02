package com.example.storage

import android.content.Context
import android.net.Uri

/** Remembers MediaStore URIs the app exported so a panic wipe can delete them. */
class ExportRegistry(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized
    fun record(uri: Uri) {
        val set = prefs.getStringSet(KEY, emptySet()).orEmpty().toMutableSet()
        set.add(uri.toString())
        prefs.edit().putStringSet(KEY, set).commit()
    }

    @Synchronized
    fun all(): List<Uri> = prefs.getStringSet(KEY, emptySet()).orEmpty().map { Uri.parse(it) }

    @Synchronized
    fun clear() {
        prefs.edit().clear().commit()
    }

    companion object {
        private const val PREFS = "sg_export_registry"
        private const val KEY = "uris"
    }
}
