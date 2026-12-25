package dev.atomic.app.online

import dev.atomic.shared.engine.Board
import dev.atomic.shared.engine.GameEngine
import dev.atomic.shared.engine.GameState
import dev.atomic.shared.model.Pos
import dev.atomic.shared.net.ServerMessage

/**
 * A server-confirmed state waiting to be shown on the board. [move] is the
 * move that led to it, or null when there is nothing to animate.
 */
internal data class MoveUpdate(val state: GameState, val move: Pos?)

internal fun ServerMessage.GameUpdated.toMoveUpdate() = MoveUpdate(state, lastMove)

/** The winning move itself arrives in the preceding [ServerMessage.GameUpdated]. */
internal fun ServerMessage.GameOver.toMoveUpdate() = MoveUpdate(state, move = null)

/**
 * Adds [update] to the queue of moves to show after [shown], the state on
 * screen. Two kinds of late messages are dropped:
 * - for a game the player has already left, when nothing is shown;
 * - for a move before the result. The server broadcasts moves outside its
 *   lock, so one may arrive after the result, but can't follow it.
 */
internal fun List<MoveUpdate>.enqueue(update: MoveUpdate, shown: GameState?): List<MoveUpdate> {
    val latest = lastOrNull()?.state ?: shown ?: return this
    return if (latest.isOver && !update.state.isOver) this else this + update
}

/**
 * Boards to step through on the way from [previous] to [MoveUpdate.state].
 * Falls back to just the final board when the move is unknown or doesn't lead
 * there from [previous] — the server's state is authoritative, the replay is
 * cosmetic.
 */
internal fun MoveUpdate.replay(previous: GameState?): List<Board> {
    val snap = listOf(state.board)
    if (move == null || previous == null || !GameEngine.isLegalMove(previous, move)) return snap
    val traced = GameEngine.applyMoveTraced(previous, move)
    return if (traced.finalState.board == state.board) traced.waves else snap
}
