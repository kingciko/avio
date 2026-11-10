package com.azeyn.player.playback

import android.content.Context
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.exoplayer.ExoPlayer

data class PlaybackItem(val title:String,val url:String,val subtitle:String?=null)

class MediaPlayback(context:Context) {
    val player:ExoPlayer = ExoPlayer.Builder(context).build().apply {
        setSeekBackIncrementMs(10_000)
        setSeekForwardIncrementMs(10_000)
    }

    fun play(item:PlaybackItem) {
        val media=MediaItem.Builder().setUri(item.url)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(item.title).setSubtitle(item.subtitle).build())
            .build()
        player.setMediaItem(media)
        player.prepare()
        player.playWhenReady=true
    }

    fun release()=player.release()
}
