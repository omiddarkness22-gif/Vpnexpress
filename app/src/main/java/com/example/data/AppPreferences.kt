package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "dualbridge_prefs")

data class BridgeSettings(
    val selectedProfileId: Long? = null,
    val socksPort: Int = 10808,
    val httpPort: Int = 10809,
    val allowLan: Boolean = false,
    val preferHttpForOpenVpn: Boolean = false,
    val useVpnMode: Boolean = true
)

class AppPreferences(private val context: Context) {
    private object Keys {
        val SELECTED_PROFILE_ID = longPreferencesKey("selected_profile_id")
        val SOCKS_PORT = intPreferencesKey("socks_port")
        val HTTP_PORT = intPreferencesKey("http_port")
        val ALLOW_LAN = booleanPreferencesKey("allow_lan")
        val PREFER_HTTP_OPENVPN = booleanPreferencesKey("prefer_http_openvpn")
        val USE_VPN_MODE = booleanPreferencesKey("use_vpn_mode")
    }

    val settings: Flow<BridgeSettings> = context.dataStore.data.map { prefs ->
        BridgeSettings(
            selectedProfileId = prefs[Keys.SELECTED_PROFILE_ID],
            socksPort = prefs[Keys.SOCKS_PORT] ?: 10808,
            httpPort = prefs[Keys.HTTP_PORT] ?: 10809,
            allowLan = prefs[Keys.ALLOW_LAN] ?: false,
            preferHttpForOpenVpn = prefs[Keys.PREFER_HTTP_OPENVPN] ?: false,
            useVpnMode = prefs[Keys.USE_VPN_MODE] ?: true
        )
    }

    suspend fun setSelectedProfileId(id: Long?) {
        context.dataStore.edit { prefs ->
            if (id == null) prefs.remove(Keys.SELECTED_PROFILE_ID)
            else prefs[Keys.SELECTED_PROFILE_ID] = id
        }
    }

    suspend fun setPorts(socksPort: Int, httpPort: Int) {
        context.dataStore.edit { prefs ->
            prefs[Keys.SOCKS_PORT] = socksPort.coerceIn(1024, 65535)
            prefs[Keys.HTTP_PORT] = httpPort.coerceIn(1024, 65535)
        }
    }

    suspend fun setAllowLan(allow: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.ALLOW_LAN] = allow
        }
    }

    suspend fun setPreferHttpForOpenVpn(preferHttp: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.PREFER_HTTP_OPENVPN] = preferHttp
        }
    }

    suspend fun setUseVpnMode(enabled: Boolean) {
        context.dataStore.edit { prefs ->
            prefs[Keys.USE_VPN_MODE] = enabled
        }
    }
}
