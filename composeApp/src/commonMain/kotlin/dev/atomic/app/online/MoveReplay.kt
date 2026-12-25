package dev.atomic.app.online

import dev.atomic.shared.engine.Board
import dev.atomic.shared.engine.GameEngine
import dev.atomic.shared.engine.GameState
import dev.atomic.shared.net.ServerMessage.GameUpdated

/**
 * Adds [update] to the queue of moves to show after [shown], the state on
 * screen. Two kinds of late messages are dropped:
 * - for a game the player has already left, when nothing is shown;
 * - for a move before the winning one. The server broadcasts moves outside its
 *   lock, so one may arrive after the win, but can't follow it.
 */
internal fun List<GameUpdated>.enqueue(update: GameUpdated, shown: GameState?): List<GameUpdated> {
    val latest = latestState(shown) ?: return this
    return if (latest.isOver && !update.state.isOver) this else this + update
}

/**
 * Whether GameOver brings news: the game is still on, but its winning move is
 * neither queued nor on screen. Happens with servers before 1.2.0, which don't
 * send GameUpdated for that move.
 */
internal fun List<GameUpdated>.isMissingResult(shown: GameState?): Boolean =
    latestState(shown)?.isOver == false

private fun List<GameUpdated>.latestState(shown: GameState?): GameState? = lastOrNull()?.state ?: shown

/**
 * Boards to step through on the way from [previous] to the updated state.
 * Falls back to just the final board when the move doesn't lead there from
 * [previous] — the server's state is authoritative, the replay is cosmetic.
 */
internal fun GameUpdated.replay(previous: GameState?): List<Board> {
    val snap = listOf(state.board)
    if (previous == null || !GameEngine.isLegalMove(previous, lastMove)) return snap
    val traced = GameEngine.applyMoveTraced(previous, lastMove)
    return if (traced.finalState.board == state.board) traced.waves else snap
}
