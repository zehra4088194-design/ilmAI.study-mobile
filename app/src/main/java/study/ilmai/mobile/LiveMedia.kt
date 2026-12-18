package study.ilmai.mobile

import android.view.View
import io.livekit.android.LiveKit
import io.livekit.android.events.RoomEvent
import io.livekit.android.events.collect
import io.livekit.android.renderer.TextureViewRenderer
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.*

/** One foreground-only, explicitly joined room. The server owns all publication grants. */
class LiveMedia(private val host: MainActivity, private val teacher: Boolean, private val listener: Listener) {
    interface Listener {
        fun status(message: String)
        fun joined()
        fun disconnected()
        fun controls(canSpeak: Boolean, mic: Boolean, camera: Boolean)
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val room = LiveKit.create(host.applicationContext)
    private val video = TextureViewRenderer(host)
    private var attached: VideoTrack? = null
    private var closed = false
    private var connected = false
    private var changing = false
    private val local get() = room.localParticipant

    fun view(): View {
        room.initVideoRenderer(video)
        video.setMirror(teacher)
        video.keepScreenOn = true
        return video
    }

    private fun attach(track: VideoTrack?) {
        if (track === attached) return
        attached?.removeRenderer(video)
        attached = track
        video.visibility = if (track == null) View.INVISIBLE else View.VISIBLE
        track?.addRenderer(video)
    }

    private fun maySpeak(): Boolean {
        val grant = local.permissions ?: return false
        return grant.canPublish && (grant.canPublishSources.isEmpty() || Track.Source.MICROPHONE in grant.canPublishSources)
    }

    private fun syncControls() {
        if (!closed && connected) listener.controls(maySpeak(), local.isMicrophoneEnabled, local.isCameraEnabled)
    }

    fun connect(url: String, token: String) {
        scope.launch {
            launch {
                room.events.collect { event ->
                    if (!closed) when (event) {
                        is RoomEvent.TrackSubscribed -> {
                            val track = event.track
                            if (!teacher && track is VideoTrack) {
                                attach(track)
                                listener.status("Watching live")
                            }
                        }
                        is RoomEvent.TrackUnsubscribed -> if (event.track === attached) {
                            attach(null)
                            listener.status("Waiting for video")
                        }
                        is RoomEvent.ParticipantPermissionsChanged -> if (event.participant === local) {
                            if (!maySpeak() && local.isMicrophoneEnabled) mute()
                            syncControls()
                        }
                        is RoomEvent.TrackMuted -> if (event.publication.track === attached) video.visibility = View.INVISIBLE
                        is RoomEvent.TrackUnmuted -> if (event.publication.track === attached) video.visibility = View.VISIBLE
                        is RoomEvent.Reconnecting -> listener.status("Reconnecting…")
                        is RoomEvent.Reconnected -> { listener.status("Connected"); syncControls() }
                        is RoomEvent.Disconnected -> listener.disconnected()
                        else -> Unit
                    }
                }
            }
            try {
                withTimeout(30000) { room.connect(url, token) }
                if (closed) return@launch
                connected = true
                listener.status(if (teacher) "Connected · camera and microphone off" else if (attached == null) "Connected · waiting for video" else "Watching live")
                listener.joined()
                syncControls()
            } catch (failure: Exception) {
                if (!closed) listener.disconnected()
            }
        }
    }

    fun toggle(camera: Boolean) {
        if (closed || !connected || changing || !host.active) return
        if ((camera && !teacher) || (!camera && !maySpeak())) return
        changing = true
        scope.launch {
            try {
                val enabled = if (camera) !local.isCameraEnabled else !local.isMicrophoneEnabled
                val changed = if (camera) local.setCameraEnabled(enabled) else local.setMicrophoneEnabled(enabled)
                if (!closed) {
                    if (camera) attach(if (local.isCameraEnabled) local.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack else null)
                    listener.status(if (changed) "Connected" else "Device unavailable. Check media permissions.")
                }
            } catch (failure: Exception) {
                if (!closed) listener.status("Could not change media. Check permissions.")
            } finally {
                changing = false
                syncControls()
            }
        }
    }

    fun mute() {
        if (!closed && connected) scope.launch {
            try { local.setMicrophoneEnabled(false) }
            catch (failure: Exception) { if (!closed) listener.disconnected() }
            syncControls()
        }
    }

    fun close() {
        if (closed) return
        closed = true
        scope.cancel()
        runCatching { attach(null) }
        runCatching { video.release() }
        runCatching { room.release() }
    }
}
