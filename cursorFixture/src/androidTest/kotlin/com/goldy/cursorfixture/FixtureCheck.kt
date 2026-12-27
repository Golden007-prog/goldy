package com.goldy.cursorfixture

import android.app.Activity
import android.app.Instrumentation
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ListView
import android.widget.TextView

/** Optional isolated emulator smoke test of the fixture's own Android Views, without service access. */
class FixtureCheck : Instrumentation() {
    override fun onCreate(arguments: Bundle?) {
        super.onCreate(arguments)
        start()
    }

    private fun <T> onUi(block: () -> T): T {
        var value: Result<T>? = null
        runOnMainSync { value = runCatching(block) }
        return checkNotNull(value).getOrThrow()
    }

    override fun onStart() {
        val result = Bundle()
        val checked = runCatching {
            val intent = Intent(targetContext, FixtureActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val screen = startActivitySync(intent)
            try {
                waitForIdleSync()
                onUi {
                    val first = checkNotNull(screen.findViewById<Button>(R.id.search_top))
                    val second = checkNotNull(screen.findViewById<Button>(R.id.search_bottom))
                    check(first.text == second.text && first.isShown && second.isShown && first.bottom <= second.top)
                    check(first.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null))
                }
                waitForIdleSync()
                onUi {
                    val field = checkNotNull(screen.findViewById<EditText>(R.id.query))
                    check(field.hasFocus())
                    for (topic in listOf("photosynthesis", "plant respiration")) {
                        val args = Bundle().apply {
                            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, topic)
                        }
                        check(field.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args))
                        check(field.text.toString() == topic && screen.findViewById<View>(R.id.results) == null)
                    }
                    val submit = checkNotNull(screen.findViewById<Button>(R.id.run_search))
                    check(submit.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null))
                }
                waitForIdleSync()
                val list = onUi {
                    checkNotNull(screen.findViewById<ListView>(R.id.results)).also {
                        check(it.performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null))
                    }
                }
                val deadline = SystemClock.elapsedRealtime() + 3_000
                var last: Pair<Int, Int>? = null
                var settled = 0
                while (settled < 3) {
                    check(SystemClock.elapsedRealtime() < deadline)
                    SystemClock.sleep(50)
                    val frame = onUi { list.firstVisiblePosition to list.getChildAt(0).top }
                    settled = if (frame.first > 0 && frame == last) settled + 1 else 0
                    last = frame
                }
                waitForIdleSync()
                onUi {
                    val row = list.getChildAt(1) as Button
                    val number = list.firstVisiblePosition + 2
                    check(row.text == screen.getString(R.string.result, number))
                    check(row.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null))
                    val detail = checkNotNull(screen.findViewById<TextView>(R.id.detail))
                    check(detail.text == screen.getString(R.string.detail, number))
                    val audit = checkNotNull(screen.findViewById<TextView>(R.id.audit))
                    check(audit.text == screen.getString(R.string.audit, 1, 2, 1, 1, 0))
                }
            } finally {
                onUi { screen.finish() }
            }
        }
        result.putString("fixture", if (checked.isSuccess) "PASS" else "FAIL")
        finish(if (checked.isSuccess) Activity.RESULT_OK else Activity.RESULT_CANCELED, result)
    }
}
