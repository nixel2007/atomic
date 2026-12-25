package dev.atomic.app.online

import dev.atomic.shared.engine.GameEngine
import dev.atomic.shared.engine.GameSettings
import dev.atomic.shared.engine.GameState
import dev.atomic.shared.engine.Player
import dev.atomic.shared.model.Level
import dev.atomic.shared.model.Pos
import dev.atomic.shared.net.ServerMessage
import kotlin.test.Test
import kotlin.test.assertEquals

class MoveReplayTest {

    private val start = GameState.initial(
        level = Level.rectangular("r", "r", 3, 3),
        settings = GameSettings(),
        players = List(2) { Player(index = it, name = "p$it", color = 0xFFFFFFFFL) }
    )

    @Test
    fun winningMoveIsReplayedFromPlacementThroughTheExplosion() {
        // given — P0 is about to explode the corner into P1's only atom
        val before = play(Pos(0, 0), Pos(1, 0))
        val after = GameEngine.applyMove(before, Pos(0, 0))
        assertEquals(0, after.winner)

        // when — the server confirms that move
        val boards = ServerMessage.GameUpdated(after, lastMove = Pos(0, 0), bySeat = 0).toMoveUpdate().replay(before)

        // then — the loaded corner is shown first, the final board last
        assertEquals(2, boards.size)
        assertEquals(2, boards.first().countAt(Pos(0, 0)))
        assertEquals(1, boards.first().ownerAt(Pos(1, 0)), "enemy atom must still be visible before the explosion")
        assertEquals(after.board, boards.last())
    }

    @Test
    fun gameOverAfterTheWinningMoveKeepsTheFinalBoard() {
        // given — the winning move has already been played out
        val after = play(Pos(0, 0), Pos(1, 0), Pos(0, 0))

        // when — GameOver follows
        val update = ServerMessage.GameOver(after, winnerSeat = 0).toMoveUpdate()

        // then — nothing is left to animate
        assertEquals(listOf(after.board), update.replay(after))
    }

    @Test
    fun gameOverWithoutTheMoveSnapsToTheFinalBoard() {
        // given — an older server that sends GameOver instead of the winning GameUpdated
        val before = play(Pos(0, 0), Pos(1, 0))
        val after = GameEngine.applyMove(before, Pos(0, 0))

        val update = ServerMessage.GameOver(after, winnerSeat = 0).toMoveUpdate()

        assertEquals(listOf(after.board), update.replay(before))
    }

    @Test
    fun moveThatDoesNotFitTheKnownStateSnapsInsteadOfThrowing() {
        // given — the client missed P1's move, so it still thinks it's P1's turn
        val stale = play(Pos(0, 0))
        val after = play(Pos(0, 0), Pos(1, 0), Pos(0, 0))
        val update = MoveUpdate(after, move = Pos(0, 0))

        assertEquals(listOf(after.board), update.replay(stale))
        assertEquals(listOf(after.board), update.replay(previous = null))
    }

    @Test
    fun moveThatLeadsElsewhereSnapsInsteadOfShowingAWrongCascade() {
        // given — the client is behind, but the move happens to be legal there too
        val after = play(Pos(0, 0), Pos(1, 0), Pos(0, 0))

        assertEquals(listOf(after.board), MoveUpdate(after, move = Pos(0, 0)).replay(start))
    }

    @Test
    fun updatesAreQueuedInOrder() {
        val first = MoveUpdate(play(Pos(0, 0)), move = Pos(0, 0))
        val second = MoveUpdate(play(Pos(0, 0), Pos(1, 0)), move = Pos(1, 0))

        assertEquals(listOf(first, second), emptyList<MoveUpdate>().enqueue(first, start).enqueue(second, start))
    }

    @Test
    fun updateOlderThanTheResultIsIgnored() {
        // given — the final move and the result overtook an earlier broadcast
        val late = MoveUpdate(play(Pos(0, 0), Pos(1, 0)), move = Pos(1, 0))
        val final = play(Pos(0, 0), Pos(1, 0), Pos(0, 0))
        val queue = emptyList<MoveUpdate>()
            .enqueue(MoveUpdate(final, move = Pos(0, 0)), start)
            .enqueue(MoveUpdate(final, move = null), start)
        assertEquals(2, queue.size)

        // then — it can't bring the game back, whether the result is still queued or already shown
        assertEquals(queue, queue.enqueue(late, start))
        assertEquals(emptyList(), emptyList<MoveUpdate>().enqueue(late, shown = final))
    }

    @Test
    fun updateForAGameThatWasLeftIsIgnored() {
        // given — the player went back to the lobby while GameOver was on its way
        val late = MoveUpdate(play(Pos(0, 0), Pos(1, 0), Pos(0, 0)), move = null)

        assertEquals(emptyList(), emptyList<MoveUpdate>().enqueue(late, shown = null))
    }

    private fun play(vararg moves: Pos): GameState = moves.fold(start, GameEngine::applyMove)
}
