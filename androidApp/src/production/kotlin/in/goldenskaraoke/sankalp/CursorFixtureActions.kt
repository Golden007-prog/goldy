package `in`.goldenskaraoke.sankalp

import `in`.goldenskaraoke.sankalp.brain.CursorStep

/** Production and unsigned previews have no fixture editor or test-list dispatcher. */
internal object CursorFixtureActions {
    fun matches(nodes: CursorNodes, expected: String?): Boolean = false

    fun change(
        original: CursorNodes, fresh: CursorNodes, step: CursorStep.Change, draft: String?,
        stillCurrent: () -> Boolean
    ): String? = null
}
