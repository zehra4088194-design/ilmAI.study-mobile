package study.ilmai.mobile

import android.Manifest
import android.content.pm.PackageManager
import io.livekit.android.LiveKit
import io.livekit.android.renderer.SurfaceViewRenderer
import io.livekit.android.room.Room
import io.livekit.android.room.track.Track
import io.livekit.android.room.track.VideoTrack
import kotlinx.coroutines.*
import org.json.JSONObject

internal class QuranRoom(private val a: MainActivity, private val group: JSONObject) {
    private val scope = MainScope()
    private val groupId = group.getString("id")
    private var video: VideoTrack? = null
    private var joined = false

    fun open() {
        a.page(group.getString("name"), group.optString("session_time"))
        a.note("Join to listen. You can turn on your microphone during class.")
        a.btn("Join class") {
            a.task({ a.api.post("quran-token", StudyApi.obj("groupId",groupId)) }, { connect(it) })
        }
    }

    private fun attendance(event:String) {
        val account = a.owner
        a.work.execute {
            if (account == a.api.id()) runCatching {
                a.api.post("quran-attendance", StudyApi.obj("groupId",groupId,"event",event))
            }.onFailure { a.ui.post { if (a.owner == account) a.toast("Attendance could not sync.") } }
        }
    }

    private fun connect(ticket:JSONObject) {
        a.page(group.getString("name"), "Live Quran class")
        val teacher = ticket.getString("role") == "teacher"
        val room = LiveKit.create(a.applicationContext)
        val status = a.note("Connecting…")
        val renderer = SurfaceViewRenderer(a)
        room.initVideoRenderer(renderer)
        a.body.addView(renderer,-1,a.dp(205))
        a.leaveRoom = Runnable { a.back() }
        a.release = Runnable {
            a.leaveRoom = null
            scope.cancel()
            video?.removeRenderer(renderer)
            renderer.release()
            room.disconnect()
            room.release()
            if (joined && !teacher) attendance("leave")
        }
        a.link("Leave class") { a.back() }
        scope.launch {
            try {
                room.connect(ticket.getString("url"),ticket.getString("token"))
                ensureActive()
                joined = true
                if (!teacher) attendance("join")
                val local = room.localParticipant
                fun toggle(permission:String, action:suspend ()->Unit) {
                    if (a.checkSelfPermission(permission) != PackageManager.PERMISSION_GRANTED) {
                        a.requestPermissions(arrayOf(permission),81)
                        a.toast("After allowing access, tap again to enable.")
                    } else scope.launch {
                        try { action() } catch (error:Exception) {
                            if(isActive) a.toast("Could not change media settings.")
                        }
                    }
                }
                val mic = a.button("Turn on microphone", {
                    toggle(Manifest.permission.RECORD_AUDIO) { local.setMicrophoneEnabled(!local.isMicrophoneEnabled) }
                },false)
                a.put(mic)
                val camera = a.button("Turn on camera", {
                    toggle(Manifest.permission.CAMERA) { local.setCameraEnabled(!local.isCameraEnabled) }
                },false)
                if(teacher) {
                    a.put(camera)
                    val lesson = a.field("Current lesson",group.optString("current_lesson",""),2)
                    a.btn("Update lesson") {
                        val text = lesson.text.toString().take(200)
                        a.task({a.api.post("quran-lesson",StudyApi.obj("groupId",groupId,"lesson",text))},
                            {a.toast("Lesson updated")})
                    }
                }
                val list = a.col()
                a.put(list)
                var previous = ""
                while(isActive && room.state != Room.State.DISCONNECTED) {
                    val others = room.remoteParticipants.values.toList()
                    status.text = room.state.name.lowercase().replaceFirstChar { it.uppercase() }+" · "+(others.size+1)+" participants"
                    mic.text = if(local.isMicrophoneEnabled) "Mute microphone" else "Turn on microphone"
                    camera.text = if(local.isCameraEnabled) "Turn off camera" else "Turn on camera"
                    val track = (if(teacher) local else others.firstOrNull { it.isCameraEnabled })
                        ?.getTrackPublication(Track.Source.CAMERA)?.track as? VideoTrack
                    if(track !== video) {
                        video?.removeRenderer(renderer)
                        video = track
                        track?.addRenderer(renderer)
                        if(track == null) renderer.clearImage()
                    }
                    val signature = others.joinToString { "${it.identity}:${it.isMicrophoneEnabled}:${it.getTrackPublication(Track.Source.MICROPHONE)?.sid}" }
                    if(signature != previous) {
                        previous = signature
                        list.removeAllViews()
                        others.forEach { member ->
                            val pub = member.getTrackPublication(Track.Source.MICROPHONE)
                            val change = if (teacher && pub != null) Runnable {
                                val payload = StudyApi.obj("roomName",ticket.getString("roomName"),
                                    "participantIdentity",member.identity?.value,"trackSid",pub.sid,"muted",member.isMicrophoneEnabled)
                                a.task({a.api.post("quran-mute",payload)},{a.toast("Microphone request sent")})
                            } else null
                            a.cardInto(list,member.name ?: "Participant",if(member.isMicrophoneEnabled) "Speaking enabled" else "Muted",change)
                        }
                    }
                    delay(750)
                }
                if(isActive) a.back()
            } catch (error:Exception) {
                if(isActive) { a.back(); a.toast("Could not connect to class. Please retry.") }
            }
        }
    }
}
