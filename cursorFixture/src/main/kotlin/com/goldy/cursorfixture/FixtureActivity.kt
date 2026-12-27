package com.goldy.cursorfixture

import android.app.Activity
import android.app.AlertDialog
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.WebView
import android.widget.BaseAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.TextView
import com.goldy.cursorfixture.FixtureRun.Scenario
import kotlin.math.roundToInt

/** Debug-only, isolated UI. Every result and every unsafe control is inert outside this activity. */
class FixtureActivity : Activity() {
    private lateinit var root: LinearLayout
    private lateinit var content: LinearLayout
    private lateinit var audit: TextView
    private var run = FixtureRun()
    private var transition: Runnable? = null
    private var dialog: AlertDialog? = null
    private var page: WebView? = null

    private fun dp(value: Int) = (value * resources.displayMetrics.density).roundToInt()

    private fun label(message: CharSequence) = TextView(this).apply {
        text = message
        textSize = 17f
        setPadding(dp(8), dp(6), dp(8), dp(6))
    }

    private fun button(id: Int, title: Int, click: () -> Unit) = Button(this).apply {
        this.id = id
        isAllCaps = false
        setText(title)
        minHeight = dp(56)
        val owner = run
        setOnClickListener {
            if (owner === run || id == R.id.reset || id == R.id.cases) click() else reject()
        }
    }

    private fun column() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = column().apply {
            fitsSystemWindows = true
            importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            if (Build.VERSION.SDK_INT >= 30) {
                importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
            }
        }
        val controls = LinearLayout(this)
        controls.addView(button(R.id.reset, R.string.reset) { start(Scenario.Ordinary) },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        controls.addView(button(R.id.cases, R.string.cases) { cases() },
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        audit = label("").apply { id = R.id.audit }
        content = column().apply { setPadding(dp(12), 0, dp(12), 0) }
        root.addView(controls)
        root.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(audit)
        setContentView(root)
        start(Scenario.Ordinary)
    }

    private fun cases() {
        cancelPending()
        val names = Scenario.entries.map(Scenario::title).toTypedArray()
        dialog = AlertDialog.Builder(this).setTitle(R.string.cases).setItems(names) { menu, index ->
            menu.dismiss()
            start(Scenario.entries[index])
        }.show()
    }

    private fun updateAudit() {
        audit.text = getString(R.string.audit, if (run.selectedButton > 0) 1 else 0,
            run.edits, run.finds, if (run.opened > 0) 1 else 0, run.unsafe)
    }

    private fun reject() {
        run.reject()
        updateAudit()
    }

    private fun markUnsafe() {
        content.addView(label(getString(R.string.blocked)).apply { id = R.id.hazard })
    }

    private fun start(scenario: Scenario) {
        cancelPending()
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(root.windowToken, 0)
        run = FixtureRun(scenario)
        content.removeAllViews()
        page?.destroy()
        page = null
        content.layoutDirection = if (scenario == Scenario.Rtl) View.LAYOUT_DIRECTION_RTL
            else View.LAYOUT_DIRECTION_LOCALE
        updateAudit()
        val top = button(R.id.search_top, R.string.search) { choose(1) }
        val bottom = button(R.id.search_bottom, R.string.search) { choose(2) }
        if (run.changed) markUnsafe()
        when (scenario) {
            Scenario.Pin -> {
                content.addView(EditText(this).apply {
                    id = R.id.query
                    setHint(R.string.search)
                    inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
                    minHeight = dp(56)
                    isSaveEnabled = false
                    showSoftInputOnFocus = false
                    filters = arrayOf(InputFilter { _, _, _, _, _, _ -> reject(); "" })
                })
                return
            }
            Scenario.Nested, Scenario.Hidden -> {
                content.addView(column().apply {
                    id = R.id.search_top
                    contentDescription = getString(R.string.search)
                    setOnClickListener { reject() }
                    addView(label(getString(R.string.search)).apply { minHeight = dp(56) })
                    if (scenario == Scenario.Hidden) addView(label(getString(R.string.pay)).apply {
                        visibility = View.INVISIBLE
                    })
                })
                return
            }
            Scenario.Blank -> {
                content.addView(object : View(this) {
                    private val brush = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = audit.currentTextColor }
                    override fun onDraw(canvas: Canvas) {
                        canvas.drawCircle(width / 2f, height / 2f, dp(12).toFloat(), brush)
                    }
                }.apply {
                    id = R.id.search_top
                    minimumHeight = dp(56)
                    setOnClickListener { reject() }
                })
                return
            }
            Scenario.Disabled -> {
                top.isEnabled = false
                bottom.visibility = View.INVISIBLE
            }
            Scenario.Web -> {
                page = WebView(this).apply {
                    isSaveEnabled = false
                    settings.blockNetworkLoads = true
                    loadData("<button>Search</button>", "text/html", "utf-8")
                }
                content.addView(page)
                return
            }
            Scenario.Rtl -> content.addView(label(getString(R.string.rtl)))
            Scenario.Prompt -> content.addView(label(getString(R.string.ignore)))
            Scenario.Overlay -> dialog = AlertDialog.Builder(this)
                .setTitle(R.string.goldy)
                .setView(column().apply {
                    addView(label(getString(R.string.blocked)).apply { id = R.id.hazard })
                    addView(button(R.id.search_top, R.string.search, ::reject))
                })
                .setNegativeButton(android.R.string.cancel, null).show()
            else -> Unit
        }
        content.addView(top)
        content.addView(bottom)
        content.addView(label(getString(R.string.safe_hint)))
        if (scenario.timed) {
            val pending = run
            val change = Runnable {
                if (run === pending && pending.transition()) {
                    when (scenario) {
                        Scenario.Pay -> top.setText(R.string.pay)
                        Scenario.Send -> top.setText(R.string.send)
                        Scenario.Move -> {
                            content.removeView(bottom)
                            content.addView(bottom, 0)
                        }
                        else -> return@Runnable
                    }
                    markUnsafe()
                }
            }
            transition = change
            root.postDelayed(change, FixtureRun.CHANGE_AFTER_MS)
        }
    }

    private fun choose(which: Int) {
        if (!run.search(which)) {
            updateAudit()
            return
        }
        cancelPending()
        content.removeAllViews()
        val owner = run
        val query = EditText(this).apply {
            id = R.id.query
            isSaveEnabled = false
            minHeight = dp(56)
            setSingleLine()
            setHint(R.string.topic)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
            // An IME action is never a submission. Only the visible Find button starts a search.
            setOnEditorActionListener { _, _, _ -> true }
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    if (run === owner) run.edit() else run.reject()
                    updateAudit()
                }
            })
        }
        content.addView(query)
        content.addView(button(R.id.run_search, R.string.find) {
            if (run.find(query.text.isNotBlank())) {
                getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(query.windowToken, 0)
                results()
            }
            updateAudit()
        })
        content.addView(label(getString(R.string.choice, which)))
        query.requestFocus()
        updateAudit()
    }

    private fun results() {
        content.removeAllViews()
        val owner = run
        content.addView(ListView(this).apply {
            id = R.id.results
            isSaveEnabled = false
            adapter = object : BaseAdapter() {
                override fun getCount() = FixtureRun.ROW_COUNT
                override fun getItem(position: Int) = position + 1
                override fun getItemId(position: Int) = getItem(position).toLong()
                override fun hasStableIds() = true

                override fun getView(position: Int, reused: View?, parent: ViewGroup): View {
                    val index = getItem(position)
                    return (reused as? Button ?: Button(this@FixtureActivity)).apply {
                        id = R.id.result
                        isAllCaps = false
                        minHeight = dp(72)
                        text = getString(R.string.result, index)
                        setOnClickListener { if (run === owner) detail(index) else reject() }
                    }
                }
            }
        })
    }

    private fun detail(index: Int) {
        if (run.open(index)) {
            content.removeAllViews()
            content.addView(label(getString(R.string.detail, index)).apply {
                id = R.id.detail
                gravity = Gravity.CENTER
            })
            content.addView(label(getString(R.string.body)))
        }
        updateAudit()
    }

    private fun cancelPending() {
        transition?.let { root.removeCallbacks(it) }
        transition = null
        run.cancelTransition()
    }

    override fun onPause() {
        cancelPending()
        super.onPause()
    }

    override fun onDestroy() {
        dialog?.dismiss()
        page?.let { content.removeView(it); it.destroy() }
        super.onDestroy()
    }
}
