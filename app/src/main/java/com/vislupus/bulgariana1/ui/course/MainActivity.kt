package com.vislupus.bulgariana1.ui.course

import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.ListView
import android.widget.ProgressBar
import android.widget.TextView
import com.vislupus.bulgariana1.R
import com.vislupus.bulgariana1.data.course.CourseIndex
import com.vislupus.bulgariana1.data.local.ProgressSummary
import com.vislupus.bulgariana1.ui.BaseActivity
import com.vislupus.bulgariana1.ui.SystemBars
import com.vislupus.bulgariana1.ui.lesson.LessonActivity
import com.vislupus.bulgariana1.ui.settings.SettingsActivity

/** Course overview: continue card, overall progress, 13 weeks with 91 days. */
class MainActivity : BaseActivity() {

    private lateinit var list: ListView
    private lateinit var loading: View
    private lateinit var errorPanel: View
    private lateinit var continueLabel: TextView
    private lateinit var continueTitle: TextView
    private lateinit var continueSubtitle: TextView
    private lateinit var progressText: TextView
    private lateinit var progressBar: ProgressBar
    private lateinit var adapter: CourseAdapter
    private var continueLesson = 1
    private var loaded = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        list = findViewById(R.id.course_list)
        loading = findViewById(R.id.loading)
        errorPanel = findViewById(R.id.error_panel)
        findViewById<TextView>(R.id.top_title).text = str(R.string.app_name)
        findViewById<TextView>(R.id.error_text).text = str(R.string.course_error)
        findViewById<Button>(R.id.retry_button).apply {
            text = str(R.string.action_retry)
            setOnClickListener { load() }
        }
        findViewById<ImageButton>(R.id.settings_button).apply {
            contentDescription = str(R.string.action_settings)
            setOnClickListener { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) }
        }

        val header = layoutInflater.inflate(R.layout.header_continue, list, false)
        continueLabel = header.findViewById(R.id.continue_label)
        continueTitle = header.findViewById(R.id.continue_title)
        continueSubtitle = header.findViewById(R.id.continue_subtitle)
        progressText = header.findViewById(R.id.progress_text)
        progressBar = header.findViewById(R.id.progress_bar)
        header.findViewById<TextView>(R.id.continue_hint).text = str(R.string.continue_hint)
        header.findViewById<View>(R.id.continue_card).setOnClickListener { openLesson(continueLesson) }
        list.addHeaderView(header, null, false)

        adapter = CourseAdapter(layoutInflater, ui)
        list.adapter = adapter
        list.setOnItemClickListener { _, _, position, _ ->
            (list.getItemAtPosition(position) as? CourseRow.Lesson)?.let { openLesson(it.info.number) }
        }

        SystemBars.apply(this, findViewById(R.id.root), findViewById(R.id.top_bar), list, lightBackground = !isDarkTheme)
    }

    override fun onResume() {
        super.onResume()
        load()
    }

    private fun load() {
        if (!loaded) {
            loading.visibility = View.VISIBLE
            errorPanel.visibility = View.GONE
        }
        val strings = renderStrings()
        runTask(
            container.workExecutor,
            { container.course.index(strings) to container.store.summary() },
            { (index, summary) -> show(index, summary) },
            { e ->
                Log.w(TAG, "course could not be loaded", e)
                loading.visibility = View.GONE
                if (!loaded) errorPanel.visibility = View.VISIBLE
            },
        )
    }

    private fun show(index: CourseIndex, summary: ProgressSummary) {
        loaded = true
        loading.visibility = View.GONE
        errorPanel.visibility = View.GONE
        list.visibility = View.VISIBLE
        adapter.submit(index, summary)

        val last = summary.lastOpenedLesson?.takeIf { index.lesson(it) != null }
        continueLesson = when {
            last == null -> 1
            summary.of(last).isComplete && last < index.size -> last + 1
            else -> last
        }
        val info = index.lesson(continueLesson)!!
        continueLabel.text = str(if (last == null) R.string.continue_start_label else R.string.continue_label)
        continueTitle.text = str(R.string.continue_day, info.number, info.title)
        continueSubtitle.text = info.subtitle
        val done = summary.completedCount
        progressText.text = str(R.string.progress_days, done, index.size)
        progressBar.max = index.size
        progressBar.progress = done
    }

    private fun openLesson(number: Int) {
        startActivity(LessonActivity.intent(this, number))
    }

    private companion object {
        const val TAG = "MainActivity"
    }
}
