package dev.atomic.app.online

import dev.atomic.shared.engine.Board
import dev.atomic.shared.engine.GameEngine
import dev.atomic.shared.engine.GameState
import dev.atomic.shared.model.Pos
import dev.atomic.shared.net.ServerMessage

/**
 * A server-confirmed move waiting to be shown on the board. [move] is null
 * when the server didn't say which move it was; [winnerSeat] is set when the
 * move ended the game.
 */
internal data class MoveUpdate(val state: GameState, val move: Pos?, val winnerSeat: Int? = null)

internal fun ServerMessage.GameUpdated.toMoveUpdate() = MoveUpdate(state, lastMove)

internal fun ServerMessage.GameOver.toMoveUpdate() = MoveUpdate(state, lastMove, winnerSeat)

/**
 * Boards to step through on the way from [previous] to [MoveUpdate.state].
 * Falls back to just the final board when the move is unknown or doesn't fit
 * [previous] — the server's state is authoritative, the replay is cosmetic.
 */
internal fun MoveUpdate.replay(previous: GameState?): List<Board> {
    if (move == null || previous == null || !GameEngine.isLegalMove(previous, move)) return listOf(state.board)
    return GameEngine.applyMoveTraced(previous, move).waves
}
