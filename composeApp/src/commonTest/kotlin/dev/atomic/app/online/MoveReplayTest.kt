package dev.atomic.app.online

import dev.atomic.shared.engine.GameEngine
import dev.atomic.shared.engine.GameSettings
import dev.atomic.shared.engine.GameState
import dev.atomic.shared.engine.Player
import dev.atomic.shared.model.Level
import dev.atomic.shared.model.Pos
import dev.atomic.shared.net.ServerMessage.GameUpdated
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MoveReplayTest {

    private val start = GameState.initial(
        level = Level.rectangular("r", "r", 3, 3),
        settings = GameSettings(),
        players = List(2) { Player(index = it, name = "p$it", color = 0xFFFFFFFFL) }
    )

    /** P0 explodes the corner into P1's only atom and wins. */
    private val winningGame = arrayOf(Pos(0, 0), Pos(1, 0), Pos(0, 0))

    @Test
    fun winningMoveIsReplayedFromPlacementThroughTheExplosion() {
        val win = updateAfter(*winningGame)
        assertEquals(0, win.state.winner)

        val boards = win.replay(previous = play(Pos(0, 0), Pos(1, 0)))

        // the loaded corner is shown first, the final board last
        assertEquals(2, boards.size)
        assertEquals(2, boards.first().countAt(Pos(0, 0)))
        assertEquals(1, boards.first().ownerAt(Pos(1, 0)), "enemy atom must still be visible before the explosion")
        assertEquals(win.state.board, boards.last())
    }

    @Test
    fun moveThatDoesNotFitTheKnownStateSnapsInsteadOfThrowing() {
        // given — the client missed P1's move, so it still thinks it's P1's turn
        val stale = play(Pos(0, 0))
        val update = updateAfter(*winningGame)

        assertEquals(listOf(update.state.board), update.replay(stale))
        assertEquals(listOf(update.state.board), update.replay(previous = null))
    }

    @Test
    fun moveThatLeadsElsewhereSnapsInsteadOfShowingAWrongCascade() {
        // given — the client is behind, but the move happens to be legal there too
        val update = updateAfter(*winningGame)

        assertEquals(listOf(update.state.board), update.replay(start))
    }

    @Test
    fun updatesAreQueuedInOrder() {
        val first = updateAfter(Pos(0, 0))
        val second = updateAfter(Pos(0, 0), Pos(1, 0))

        assertEquals(listOf(first, second), emptyList<GameUpdated>().enqueue(first, start).enqueue(second, start))
    }

    @Test
    fun updateOlderThanTheResultIsIgnored() {
        // given — the final move overtook an earlier broadcast
        val late = updateAfter(Pos(0, 0), Pos(1, 0))
        val win = updateAfter(*winningGame)

        // then — it can't bring the game back, whether the win is still queued or already shown
        assertEquals(listOf(win), listOf(win).enqueue(late, start))
        assertEquals(emptyList(), emptyList<GameUpdated>().enqueue(late, shown = win.state))
    }

    @Test
    fun updateForAGameThatWasLeftIsIgnored() {
        assertEquals(emptyList(), emptyList<GameUpdated>().enqueue(updateAfter(*winningGame), shown = null))
    }

    @Test
    fun resultIsAlreadyKnownFromTheWinningMove() {
        val win = updateAfter(*winningGame)

        assertFalse(listOf(win).isMissingResult(shown = play(Pos(0, 0), Pos(1, 0))), "still being animated")
        assertFalse(emptyList<GameUpdated>().isMissingResult(shown = win.state), "already on screen")
    }

    @Test
    fun resultIsMissingWhenAnOlderServerSendsOnlyGameOver() {
        val beforeTheWin = updateAfter(Pos(0, 0), Pos(1, 0))

        assertTrue(emptyList<GameUpdated>().isMissingResult(shown = beforeTheWin.state))
        assertTrue(listOf(beforeTheWin).isMissingResult(shown = start), "an earlier move is still being animated")
    }

    @Test
    fun resultOfAGameThatWasLeftIsNotMissing() {
        assertFalse(emptyList<GameUpdated>().isMissingResult(shown = null))
    }

    private fun play(vararg moves: Pos): GameState = moves.fold(start, GameEngine::applyMove)

    private fun updateAfter(vararg moves: Pos) =
        GameUpdated(play(*moves), lastMove = moves.last(), bySeat = (moves.size - 1) % 2)
}
