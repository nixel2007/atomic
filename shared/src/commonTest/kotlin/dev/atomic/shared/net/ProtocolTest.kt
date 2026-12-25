package dev.atomic.shared.net

import dev.atomic.shared.engine.GameEngine
import dev.atomic.shared.engine.GameSettings
import dev.atomic.shared.engine.GameState
import dev.atomic.shared.engine.Player
import dev.atomic.shared.model.Level
import dev.atomic.shared.model.Pos
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ProtocolTest {

    @Test
    fun clientCreateRoomRoundTrip() {
        val msg: ClientMessage = ClientMessage.CreateRoom(
            level = Level.rectangular("room-1", "Standard 6x9", 6, 9),
            settings = GameSettings(),
            seats = 3,
            nickname = "alice"
        )
        val decoded = decodeClientMessage(msg.encode())
        assertEquals(msg, decoded)
    }

    @Test
    fun serverErrorRoundTrip() {
        val msg: ServerMessage = ServerMessage.ErrorMessage(ErrorCode.RoomFull, "no free seat")
        val decoded = decodeServerMessage(msg.encode())
        assertEquals(msg, decoded)
    }

    @Test
    fun gameOverRoundTripKeepsTheWinningMove() {
        val msg: ServerMessage = ServerMessage.GameOver(finishedState(), winnerSeat = 0, lastMove = Pos(0, 0))
        assertEquals(msg, decodeServerMessage(msg.encode()))
    }

    @Test
    fun gameOverFromAServerWithoutLastMoveStillDecodes() {
        // given — a GameOver as sent by servers that predate the lastMove field
        val json = ServerMessage.GameOver(finishedState(), winnerSeat = 0).encode()
        assertFalse("lastMove" in json, "expected no lastMove in $json")

        // when / then — it decodes, just without the move
        val decoded = assertIs<ServerMessage.GameOver>(decodeServerMessage(json))
        assertNull(decoded.lastMove)
    }

    private fun finishedState(): GameState {
        val start = GameState.initial(
            level = Level.rectangular("r", "r", 3, 3),
            settings = GameSettings(),
            players = List(2) { Player(index = it, name = "p$it", color = 0xFFFFFFFFL) }
        )
        return listOf(Pos(0, 0), Pos(1, 0), Pos(0, 0)).fold(start, GameEngine::applyMove)
    }

    @Test
    fun clientMakeMoveRoundTrip() {
        val msg: ClientMessage = ClientMessage.MakeMove(Pos(3, 4))
        val json = msg.encode()
        assertTrue("\"t\"" in json, "expected class discriminator 't' in $json")
        assertEquals(msg, decodeClientMessage(json))
    }
}
