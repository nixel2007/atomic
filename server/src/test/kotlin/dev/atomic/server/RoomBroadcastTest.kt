package dev.atomic.server

import dev.atomic.shared.engine.GameSettings
import dev.atomic.shared.model.Level
import dev.atomic.shared.model.Pos
import dev.atomic.shared.net.ServerMessage
import dev.atomic.shared.net.decodeServerMessage
import io.ktor.websocket.Frame
import io.ktor.websocket.WebSocketExtension
import io.ktor.websocket.WebSocketSession
import io.ktor.websocket.readText
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals

/** One player's dead or slow socket must not keep a message from the others. */
class RoomBroadcastTest {

    private class FakeSocket(capacity: Int = Channel.UNLIMITED) : WebSocketSession {
        val frames = Channel<Frame>(capacity)
        override val coroutineContext: CoroutineContext = Dispatchers.Unconfined
        override var masking = false
        override var maxFrameSize = Long.MAX_VALUE
        override val incoming = Channel<Frame>()
        override val outgoing = frames
        override val extensions: List<WebSocketExtension<*>> = emptyList()
        override suspend fun flush() = Unit
        @Deprecated("Use cancel() instead.")
        override fun terminate() = Unit

        fun received(): List<String> = generateSequence { frames.tryReceive().getOrNull() }
            .map { decodeServerMessage((it as Frame.Text).readText())::class.simpleName!! }
            .toList()
    }

    private val host = FakeSocket()
    private val guest = FakeSocket()
    private val watcher = FakeSocket()

    /** A room one move away from the host's victory. */
    private suspend fun roomBeforeTheWinningMove(): Room {
        val room = Room("000000", Level.rectangular("r", "r", 3, 3), GameSettings(), maxSeats = 2)
        room.admit(Session(host), "alice")
        room.admit(Session(guest), "bob")
        room.admitSpectator(Session(watcher))
        room.markReady(0)
        room.markReady(1)
        room.applyMove(0, Pos(0, 0))
        room.applyMove(1, Pos(1, 0))
        listOf(host, guest, watcher).forEach { it.received() }
        return room
    }

    @Test
    fun resultReachesTheOthersWhenOneSocketIsClosed() = runBlocking {
        val room = roomBeforeTheWinningMove()
        guest.frames.close()

        room.applyMove(0, Pos(0, 0))

        assertEquals(listOf("GameUpdated", "GameOver"), host.received())
        assertEquals(listOf("GameUpdated", "GameOver"), watcher.received())
    }

    @Test
    fun resultReachesTheOthersWhenOneSocketIsCancelled() = runBlocking {
        // A dropped connection cancels the channel, and that surfaces as a
        // CancellationException although the sender itself isn't cancelled.
        val room = roomBeforeTheWinningMove()
        guest.frames.cancel()

        room.applyMove(0, Pos(0, 0))

        assertEquals(listOf("GameUpdated", "GameOver"), host.received())
        assertEquals(listOf("GameUpdated", "GameOver"), watcher.received())
    }

    @Test
    fun leavingIsAnnouncedPastADeadSocket() = runBlocking {
        val room = roomBeforeTheWinningMove()
        guest.frames.cancel()

        room.leave(0)

        assertEquals(listOf(ServerMessage.PlayerLeft::class.simpleName!!), watcher.received())
    }

    @Test
    fun leavingDuringABroadcastDoesNotCutItShort() = runBlocking {
        // given — a broadcast is stuck on the first player's full send queue
        val slow = FakeSocket(capacity = Channel.RENDEZVOUS)
        val last = FakeSocket()
        val room = Room("000000", Level.rectangular("r", "r", 3, 3), GameSettings(), maxSeats = 3)
        room.admit(Session(slow), "alice")
        room.admit(Session(guest), "bob")
        room.admit(Session(last), "carol")
        val chat = launch(start = CoroutineStart.UNDISPATCHED) { room.chat(0, "hi") }

        // when — the next player leaves before it moves on
        val leave = launch(start = CoroutineStart.UNDISPATCHED) { room.leave(1) }
        repeat(2) { slow.frames.receive() }
        joinAll(chat, leave)

        // then — the last one still gets both messages
        assertEquals(setOf("Chat", "PlayerLeft"), last.received().toSet())
    }
}
