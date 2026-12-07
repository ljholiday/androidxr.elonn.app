package com.elonn.androidxr.core

import android.content.Context
import java.util.UUID

private const val PREFS_FILE = "elonn_environment"
private const val KEY_HOSTNAME = "hostname"

/**
 * This install's own locally generated, persisted identifier for World Call
 * context.runtime.hostname -- never the OS hostname (Android restricts access to real device
 * identifiers anyway) and never a security credential, same non-secret SharedPreferences idiom
 * PanelStore.kt already uses. Generated once, the first time this install calls World, and sent
 * unchanged on every later Call so World can tell this environment apart from every other one
 * the same member uses (dev.elonn canonical/context.md, Runtime environment identity;
 * decision.world_dataset_per_runtime_environment_approved_20261207).
 */
class HostnameStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_FILE, Context.MODE_PRIVATE)

    fun get(): String {
        val existing = prefs.getString(KEY_HOSTNAME, null)
        if (!existing.isNullOrBlank()) return existing

        val generated = UUID.randomUUID().toString()
        prefs.edit().putString(KEY_HOSTNAME, generated).apply()
        return generated
    }
}
