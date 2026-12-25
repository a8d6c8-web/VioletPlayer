package com.violet.player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.common.AudioAttributes
class PlaybackService : MediaSessionService() {
 private var session: MediaSession? = null
 override fun onCreate() {
  super.onCreate()
  val player = ExoPlayer.Builder(this).build()
  player.setAudioAttributes(AudioAttributes.DEFAULT, true)
  player.setHandleAudioBecomingNoisy(true)
  session = MediaSession.Builder(this, player).build()
 }
 override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session
 override fun onDestroy() { session?.let { it.player.release(); it.release() }; session = null; super.onDestroy() }
}
