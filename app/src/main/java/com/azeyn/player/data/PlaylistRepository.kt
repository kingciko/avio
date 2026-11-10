package com.azeyn.player.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.azeyn.player.security.SecretStore
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

private val Context.playlistStore by preferencesDataStore(name = "azeyn_playlists")

data class PlaylistConfig(
    val id:String,
    val name:String,
    val kind:String,
    val endpoint:String,
    val username:String?=null,
    val secret:String?=null
)

class PlaylistRepository(private val context:Context, private val secrets:SecretStore=SecretStore()) {
    private val key=stringPreferencesKey("playlist_metadata_v1")

    suspend fun all():List<PlaylistConfig> {
        val raw=context.playlistStore.data.first()[key] ?: return emptyList()
        val array=JSONArray(raw)
        return (0 until array.length()).map { i ->
            val item=array.getJSONObject(i)
            val endpointStored=item.getString("endpoint")
            val endpoint=if(item.getString("kind")=="M3U") secrets.decrypt(endpointStored) else endpointStored
            val secretStored=item.optString("secret").takeIf(String::isNotBlank)
            PlaylistConfig(item.getString("id"),item.getString("name"),item.getString("kind"),
                endpoint,item.optString("username").takeIf(String::isNotBlank),
                secretStored?.let(secrets::decrypt))
        }
    }

    suspend fun save(config:PlaylistConfig) {
        require(config.name.isNotBlank()) { "Playlist name is required" }
        require(config.endpoint.startsWith("https://") || config.endpoint.startsWith("http://")) { "A valid playlist URL is required" }
        val id=config.id.ifBlank { UUID.randomUUID().toString() }
        val next=all().filterNot { it.id==id }+config.copy(id=id)
        val array=JSONArray()
        next.forEach { item ->
            val json=JSONObject().put("id",item.id).put("name",item.name).put("kind",item.kind)
                .put("endpoint",if(item.kind=="M3U") secrets.encrypt(item.endpoint) else item.endpoint)
            item.username?.let { json.put("username",it) }
            if(item.kind=="XTREAM") item.secret?.let { json.put("secret",secrets.encrypt(it)) }
            array.put(json)
        }
        context.playlistStore.edit { it[key]=array.toString() }
    }

    suspend fun remove(id:String) {
        val array=JSONArray()
        all().filterNot { it.id==id }.forEach { item ->
            array.put(JSONObject().put("id",item.id).put("name",item.name).put("kind",item.kind)
                .put("endpoint",if(item.kind=="M3U") secrets.encrypt(item.endpoint) else item.endpoint)
                .put("username",item.username).put("secret",item.secret?.let(secrets::encrypt)))
        }
        context.playlistStore.edit { it[key]=array.toString() }
    }
}
