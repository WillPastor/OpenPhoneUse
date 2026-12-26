package com.phoneuse.skydive

import android.content.Context
import com.phoneuse.i18n.tr
import com.phoneuse.log.AppLog as Log
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import org.webrtc.DataChannel
import org.webrtc.DefaultVideoDecoderFactory
import org.webrtc.IceCandidate
import org.webrtc.MediaConstraints
import org.webrtc.MediaStream
import org.webrtc.MediaStreamTrack
import org.webrtc.PeerConnection
import org.webrtc.PeerConnectionFactory
import org.webrtc.RtpTransceiver
import org.webrtc.SdpObserver
import org.webrtc.SessionDescription
import org.webrtc.VideoSink
import org.webrtc.VideoTrack
import java.nio.ByteBuffer
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Stands in for the service inside this process, so capture, video, ink, gestures and the confirmation card can be
 * tried with no account and nothing leaving the phone. It plays a fixed script once frames arrive.
 */
internal class OfflineCheck(private val context: Context) : SkydiveSignaler {
    private var connection: PeerConnection? = null
    private var factory: PeerConnectionFactory? = null
    private val frames = AtomicInteger()

    override suspend fun answer(offer: String, goal: String, display: SkydiveDisplay, supportsPinch: Boolean): String {
        PeerConnectionFactory.initialize(PeerConnectionFactory.InitializationOptions.builder(context).createInitializationOptions())
        val peers = PeerConnectionFactory.builder().setVideoDecoderFactory(DefaultVideoDecoderFactory(null)).createPeerConnectionFactory()
        factory = peers
        val gathered = CompletableDeferred<Unit>()
        var channel: DataChannel? = null
        var played = false
        val sink = VideoSink {
            val n = frames.incrementAndGet()
            if (n == 1) Log.i(TAG, "first frame ${it.rotatedWidth}x${it.rotatedHeight}")
            if (n >= 3 && !played) channel?.takeIf { c -> c.state() == DataChannel.State.OPEN }?.let { c ->
                played = true
                script(display).forEach { c.say(it) }
            }
        }
        val peer = checkNotNull(
            peers.createPeerConnection(
                PeerConnection.RTCConfiguration(emptyList()),
                object : PeerConnection.Observer {
                    override fun onSignalingChange(state: PeerConnection.SignalingState) = Unit
                    override fun onIceConnectionChange(state: PeerConnection.IceConnectionState) = Unit
                    override fun onIceConnectionReceivingChange(receiving: Boolean) = Unit
                    override fun onIceGatheringChange(state: PeerConnection.IceGatheringState) {
                        if (state == PeerConnection.IceGatheringState.COMPLETE) gathered.complete(Unit)
                    }
                    override fun onIceCandidate(candidate: IceCandidate) = Unit
                    override fun onIceCandidatesRemoved(candidates: Array<out IceCandidate>) = Unit
                    override fun onAddStream(stream: MediaStream) = Unit
                    override fun onRemoveStream(stream: MediaStream) = Unit
                    override fun onDataChannel(channel: DataChannel) = Unit
                    override fun onRenegotiationNeeded() = Unit
                    override fun onTrack(transceiver: RtpTransceiver) {
                        val track = transceiver.receiver.track()
                        if (track?.kind() == MediaStreamTrack.VIDEO_TRACK_KIND) (track as VideoTrack).addSink(sink)
                    }
                },
            ),
        )
        connection = peer
        channel = peer.createDataChannel("", DataChannel.Init().apply { negotiated = true; ordered = true; id = 0 })
        val data = channel
        data.registerObserver(object : DataChannel.Observer {
            override fun onBufferedAmountChange(previousAmount: Long) = Unit
            override fun onStateChange() {
                if (data.state() == DataChannel.State.OPEN) data.say("""{"type":"session.created"}""")
            }
            override fun onMessage(buffer: DataChannel.Buffer) {
                val bytes = ByteArray(buffer.data.remaining()).also(buffer.data::get)
                Log.i(TAG, "client: ${bytes.toString(Charsets.UTF_8)} (frames ${frames.get()})")
            }
        })
        sdp<Unit> { peer.setRemoteDescription(it, SessionDescription(SessionDescription.Type.OFFER, offer)) }
        val answer = sdp<SessionDescription> { peer.createAnswer(it, MediaConstraints()) }
        sdp<Unit> { peer.setLocalDescription(it, answer) }
        withTimeoutOrNull(3_000) { gathered.await() }
        return peer.localDescription.description
    }

    fun close() {
        connection?.dispose()
        connection = null
        factory?.dispose()
        factory = null
    }

    private fun DataChannel.say(json: String) = send(DataChannel.Buffer(ByteBuffer.wrap(json.toByteArray()), false))

    /** Says something, draws a box, an arrow and a circle with words on them, then asks before going home. */
    private fun script(d: SkydiveDisplay): List<String> {
        val x = d.width / 2
        val y = d.height / 2
        fun line(vararg points: Pair<Int, Int>) = points.joinToString(",") { (px, py) -> "\"$px,$py\"" }
        val circle = (0..24).map { x - 90 + (46 * cos(it * PI / 12)).toInt() to y + 190 + (46 * sin(it * PI / 12)).toInt() }.toTypedArray()
        val commands = listOf(
            """{"type":"computer.sleep","ms":3000}""",
            """{"type":"computer.ink","tool":"pen","points":[${line(x - 150 to y - 60, x + 150 to y - 60, x + 150 to y + 40, x - 150 to y + 40, x - 150 to y - 60)}],"color":"primary","size":4}""",
            """{"type":"computer.ink","tool":"text1","points":[${line(x + 100 to y - 60)}],"color":"primary","size":28,"text":"${tr("Offline check: drawing works", "오프라인 점검: 그리기가 보여요")}"}""",
            """{"type":"computer.ink","tool":"pen","points":[${line(x + 130 to y + 230, x + 60 to y + 170, x + 20 to y + 70)}],"color":"orange","size":4}""",
            """{"type":"computer.ink","tool":"pen","points":[${line(x - 2 to y + 98, x + 20 to y + 70, x + 48 to y + 92)}],"color":"orange","size":4}""",
            """{"type":"computer.ink","tool":"pen","points":[${line(*circle)}],"color":"green","size":4}""",
            """{"type":"computer.ink","tool":"text1","points":[${line(x - 90 to y + 236)}],"color":"green","size":28,"text":"${tr("Circles too", "동그라미도 그려요")}"}""",
            """{"type":"computer.sleep","ms":4000}""",
            """{"type":"computer.confirm","title":"${tr("Offline check", "오프라인 점검")}","description":"${tr("Go ahead opens the home screen", "진행하면 홈 화면으로 이동해요")}"}""",
            """{"type":"computer.press","key":"home"}""",
            """{"type":"computer.hangup"}""",
        )
        val updates = commands.mapIndexed { i, c -> """{"op":"ready","command_id":"check$i","command":$c}""" }
        return listOf(
            """{"type":"computer.label.updated","text":"${tr("This is how I talk. Watch the screen: I will draw on it and then ask you something.", "저는 이렇게 말해요. 곧 화면에 그림을 그리고, 그다음에 한 가지 여쭤볼게요.")}"}""",
            """{"type":"computer.commands","updates":[${updates.joinToString(",")}]}""",
        )
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun <T> sdp(start: (SdpObserver) -> Unit): T = suspendCancellableCoroutine { cont ->
        start(object : SdpObserver {
            override fun onCreateSuccess(description: SessionDescription) = cont.resume(description as T)
            override fun onSetSuccess() = cont.resume(Unit as T)
            override fun onCreateFailure(error: String?) = cont.resumeWithException(IllegalStateException(error))
            override fun onSetFailure(error: String?) = cont.resumeWithException(IllegalStateException(error))
        })
    }

    private companion object {
        const val TAG = "Skydive"
    }
}
