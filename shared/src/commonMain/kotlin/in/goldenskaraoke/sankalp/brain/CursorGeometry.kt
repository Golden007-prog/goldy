package `in`.goldenskaraoke.sankalp.brain

import kotlin.math.roundToInt

/** One space for the tip, hit region and badges. Right and bottom are exclusive. */
data class CursorBox(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top
    fun valid() = left >= 0 && top >= 0 && right in 1..65535 && bottom in 1..65535 && width > 0 && height > 0
    fun contains(target: CursorTarget) =
        target.left >= left && target.top >= top && target.right <= right && target.bottom <= bottom

    fun cell(index: Int): CursorBox? {
        if (!valid() || width < 9 || height < 9 || index !in 1..9) return null
        val x = (index - 1) % 3
        val y = (index - 1) / 3
        return CursorBox(left + width * x / 3, top + height * y / 3,
            left + width * (x + 1) / 3, top + height * (y + 1) / 3)
    }

    fun point(x: Int = left + width / 2, y: Int = top + height / 2): CursorTarget {
        val px = x.coerceIn(left, right - 1)
        val py = y.coerceIn(top, bottom - 1)
        return CursorTarget(CursorLabel.Pointer, "tip", px, py, px + 1, py + 1)
    }

    fun position(command: CursorCommand.Position, density: Float): CursorTarget {
        val inset = (19 * density).roundToInt()
        fun location(value: Int, size: Int) = when (value) {
            0 -> inset.coerceAtMost(size / 2)
            2 -> (size - 1 - inset).coerceAtLeast(size / 2)
            else -> size / 2
        }
        return point(left + location(command.x, width), top + location(command.y, height))
    }

    fun move(target: CursorTarget, command: CursorCommand.Motion, density: Float): CursorTarget {
        val amount = if (command.dp < 0) (target.y - top) / 2 else
            ((if (command.continuous) 220 else command.dp.coerceIn(1, 320)) * density).roundToInt()
        return point(target.x + command.x.coerceIn(-1, 1) * amount, target.y + command.y.coerceIn(-1, 1) * amount)
    }
}
