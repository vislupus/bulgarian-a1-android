package com.vislupus.bulgariana1.ui.lesson

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.database.SQLException
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ImageButton
import android.widget.PopupMenu
import android.widget.TextView
import com.vislupus.bulgariana1.R
import com.vislupus.bulgariana1.config.AppConfig
import com.vislupus.bulgariana1.data.course.CourseIndex
import com.vislupus.bulgariana1.domain.lesson.AnswerKeyFormatException
import com.vislupus.bulgariana1.domain.lesson.AnswerKeyParser
import com.vislupus.bulgariana1.domain.lesson.LessonPage
import com.vislupus.bulgariana1.domain.lesson.LessonParser
import com.vislupus.bulgariana1.domain.lesson.LessonRenderer
import com.vislupus.bulgariana1.domain.lesson.PageState
import com.vislupus.bulgariana1.domain.lesson.StressMarks
import com.vislupus.bulgariana1.ui.BaseActivity
import com.vislupus.bulgariana1.ui.Localization
import com.vislupus.bulgariana1.ui.SystemBars
import com.vislupus.bulgariana1.ui.TaskHandle
import com.vislupus.bulgariana1.ui.ThemeColors
import com.vislupus.bulgariana1.ui.settings.SettingsActivity
import java.util.UUID
import java.util.concurrent.atomic.AtomicReference
import kotlin.math.roundToInt

/** One lesson (= one day = one textbook page) with fill-in fields that are saved as you type. */
class LessonActivity : BaseActivity(), LessonBridge.Listener {

    /** A rendered page: answers are accepted only for its token, lesson and field ids. */
    private class PageSession(val token: String, val lesson: Int, val keys: Set<String>)

    private class ScrollPosition(val lesson: Int, val ratio: Float)

    private class LoadedPage(val session: PageSession, val html: String)

    private lateinit var web: WebView
    private lateinit var loading: View
    private lateinit var errorPanel: View
    private lateinit var errorText: TextView
    private lateinit var retryButton: Button
    private lateinit var barTitle: TextView
    private lateinit var barSubtitle: TextView
    private lateinit var bottomBar: View
    private lateinit var prevButton: Button
    private lateinit var nextButton: Button
    private lateinit var position: TextView

    private var index: CourseIndex? = null
    private var lessonNumber = 1
    private var loadHandle: TaskHandle? = null
    private var webDestroyed = false
    private var shownWithStressMarks = true
    private var shownTextScale = 0

    /** Recent pages (current and a few previous ones, for late saves after switching lessons). */
    private val sessions = object : LinkedHashMap<String, PageSession>() {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, PageSession>?) = size > 4
    }
    private val lastScroll = AtomicReference<ScrollPosition?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lessonNumber = savedInstanceState?.getInt(STATE_LESSON) ?: intent.getIntExtra(EXTRA_LESSON, 1)
        setContentView(R.layout.activity_lesson)

        web = findViewById(R.id.lesson_web)
        loading = findViewById(R.id.loading)
        errorPanel = findViewById(R.id.error_panel)
        errorText = findViewById(R.id.error_text)
        retryButton = findViewById(R.id.retry_button)
        barTitle = findViewById(R.id.bar_title)
        barSubtitle = findViewById(R.id.bar_subtitle)
        bottomBar = findViewById(R.id.bottom_bar)
        prevButton = findViewById(R.id.prev_button)
        nextButton = findViewById(R.id.next_button)
        position = findViewById(R.id.position_text)

        findViewById<ImageButton>(R.id.back_button).apply {
            contentDescription = str(R.string.action_back)
            setOnClickListener { finish() }
        }
        val menuButton = findViewById<ImageButton>(R.id.menu_button)
        menuButton.contentDescription = str(R.string.action_more)
        menuButton.setOnClickListener { showMenu(menuButton) }
        prevButton.text = str(R.string.lesson_previous)
        nextButton.text = str(R.string.lesson_next)
        retryButton.text = str(R.string.action_retry)
        prevButton.setOnClickListener { showLesson(lessonNumber - 1) }
        nextButton.setOnClickListener { showLesson(lessonNumber + 1) }

        // While the keyboard is open the previous/next bar is hidden to leave room for the lesson.
        SystemBars.apply(this, findViewById(R.id.root), findViewById(R.id.top_bar), bottomBar, !isDarkTheme) { visible ->
            bottomBar.visibility = if (visible) View.GONE else View.VISIBLE
        }
        setUpWebView()
        loadCourse()
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setUpWebView() {
        web.setBackgroundColor(getColor(R.color.bg))
        web.settings.apply {
            javaScriptEnabled = true
            javaScriptCanOpenWindowsAutomatically = false
            allowFileAccess = false
            allowContentAccess = false
            blockNetworkLoads = true
            domStorageEnabled = false
            safeBrowsingEnabled = false // no network content is ever loaded
            cacheMode = WebSettings.LOAD_NO_CACHE
            setGeolocationEnabled(false)
            setSupportZoom(false)
            builtInZoomControls = false
            displayZoomControls = false
            textZoom = textZoomFor(container.settings.textScalePercent)
        }
        shownTextScale = container.settings.textScalePercent
        web.webViewClient = object : WebViewClient() {
            // Lesson pages have no links; nothing may navigate away from them.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) = true

            override fun onPageFinished(view: WebView, url: String?) {
                if (errorPanel.visibility != View.VISIBLE) {
                    loading.visibility = View.GONE
                    web.visibility = View.VISIBLE
                }
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                Log.w(TAG, "WebView renderer gone (crash=${detail.didCrash()})")
                destroyWebView()
                showError(R.string.lesson_view_stopped) { recreate() }
                return true
            }
        }
        web.addJavascriptInterface(LessonBridge(this), LessonBridge.NAME)
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) WebView.setWebContentsDebuggingEnabled(true)
    }

    /** System font scale x the app's lesson text size, so accessibility text scaling keeps working. */
    private fun textZoomFor(percent: Int): Int = (resources.configuration.fontScale * percent).roundToInt().coerceIn(50, 400)

    private fun loadCourse() {
        showLoading()
        val strings = renderStrings()
        runTask(container.workExecutor, { container.course.index(strings) }, { idx ->
            index = idx
            showLesson(lessonNumber)
        }, { e ->
            Log.w(TAG, "course index failed", e)
            showError(R.string.lesson_error) { loadCourse() }
        })
    }

    private fun showLesson(number: Int) {
        val idx = index ?: return
        if (webDestroyed) return
        lessonNumber = number.coerceIn(1, idx.size)
        updateChrome(idx)
        showLoading()
        loadHandle?.cancel()
        // Bridge calls from the page are synchronous, so once the flush has returned every pending
        // answer is queued on the database thread, where the new page then reads its answers.
        val n = lessonNumber
        flushPage { loadPage(idx, n) }
    }

    private fun loadPage(idx: CourseIndex, n: Int) {
        if (webDestroyed || n != lessonNumber) return
        persistScroll()
        val showStress = container.settings.showStressMarks
        shownWithStressMarks = showStress
        val colors = ThemeColors.cssVariables(resources, theme)
        val dark = isDarkTheme
        val strings = renderStrings()
        loadHandle?.cancel()
        loadHandle = runTask(container.dbExecutor, {
            val info = idx.lesson(n) ?: throw IllegalStateException("lesson $n missing")
            val source = container.course.read(info.fileName)
            val lesson = LessonParser.parse(if (showStress) source else StressMarks.strip(source))
            val answerKey = container.course.answerKeySource(n)?.let { keySource ->
                try {
                    AnswerKeyParser.parse(if (showStress) keySource else StressMarks.strip(keySource))
                } catch (e: AnswerKeyFormatException) {
                    Log.w(TAG, "answer key of lesson $n: ${e.message}")
                    null // the lesson still opens, only without "Check answers"
                }
            }
            val rendered = LessonRenderer.render(lesson, strings, answerKey)
            for (problem in rendered.answerProblems) Log.w(TAG, "answer key of lesson $n: $problem")
            val assets = container.course.pageAssets()
            val token = UUID.randomUUID().toString()
            val state = PageState(
                token = token,
                answers = container.store.answers(n),
                scrollRatio = container.store.scrollRatio(n),
                saveDebounceMs = AppConfig.ANSWER_SAVE_DEBOUNCE_MS,
                scrollReportMs = AppConfig.SCROLL_REPORT_INTERVAL_MS,
                maxAnswerLength = AppConfig.MAX_ANSWER_LENGTH,
            )
            val html = LessonPage.build(rendered, assets.css, assets.script, colors, dark, state, strings)
            LoadedPage(PageSession(token, n, rendered.fieldKeys.toHashSet()), html)
        }, { page ->
            if (webDestroyed) return@runTask
            synchronized(sessions) { sessions[page.session.token] = page.session }
            web.loadDataWithBaseURL(null, page.html, "text/html", "UTF-8", null)
            val now = System.currentTimeMillis()
            container.dbExecutor.execute { safeWrite { container.store.markOpened(n, now) } }
        }, { e ->
            Log.w(TAG, "lesson $n failed", e)
            showError(R.string.lesson_error) { showLesson(n) }
        })
    }

    private fun updateChrome(idx: CourseIndex) {
        val info = idx.lesson(lessonNumber) ?: return
        val weekday = Localization.weekdayName(info.number, Localization.locale(ui))
        barTitle.text = str(R.string.lesson_bar_title, info.number, weekday)
        barSubtitle.text = str(R.string.lesson_bar_subtitle, info.week, info.pdfPage)
        position.text = str(R.string.lesson_position, info.number, idx.size)
        prevButton.isEnabled = info.number > 1
        nextButton.isEnabled = info.number < idx.size
        prevButton.alpha = if (prevButton.isEnabled) 1f else DISABLED_ALPHA
        nextButton.alpha = if (nextButton.isEnabled) 1f else DISABLED_ALPHA
    }

    private fun showLoading() {
        errorPanel.visibility = View.GONE
        loading.visibility = View.VISIBLE
        if (!webDestroyed) web.visibility = View.INVISIBLE
    }

    private fun showError(message: Int, retry: () -> Unit) {
        loading.visibility = View.GONE
        if (!webDestroyed) web.visibility = View.INVISIBLE
        errorText.text = str(message)
        retryButton.setOnClickListener { retry() }
        errorPanel.visibility = View.VISIBLE
    }

    private fun showMenu(anchor: View) {
        val menu = PopupMenu(this, anchor)
        menu.menu.add(0, MENU_LARGER, 0, str(R.string.menu_text_larger))
        menu.menu.add(0, MENU_SMALLER, 1, str(R.string.menu_text_smaller))
        menu.menu.add(0, MENU_CLEAR, 2, str(R.string.menu_clear))
        menu.menu.add(0, MENU_SETTINGS, 3, str(R.string.action_settings))
        menu.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                MENU_LARGER -> changeTextSize(AppConfig.TEXT_SCALE_STEP)
                MENU_SMALLER -> changeTextSize(-AppConfig.TEXT_SCALE_STEP)
                MENU_CLEAR -> confirmClear()
                MENU_SETTINGS -> startActivity(Intent(this, SettingsActivity::class.java))
            }
            true
        }
        menu.show()
    }

    private fun changeTextSize(delta: Int) {
        val settings = container.settings
        settings.textScalePercent = settings.textScalePercent + delta
        shownTextScale = settings.textScalePercent
        if (!webDestroyed) web.settings.textZoom = textZoomFor(shownTextScale)
        toast(R.string.text_size_now, settings.textScalePercent)
    }

    private fun confirmClear() {
        val n = lessonNumber
        dialog()
            .setTitle(str(R.string.clear_title, n))
            .setMessage(str(R.string.clear_message))
            .setNegativeButton(str(R.string.action_cancel), null)
            .setPositiveButton(str(R.string.action_clear)) { _, _ -> clearLesson(n) }
            .show()
    }

    private fun clearLesson(n: Int) {
        // Forget the open page first so that late saves from it cannot bring answers back.
        synchronized(sessions) { sessions.values.removeAll { it.lesson == n } }
        runTask(container.dbExecutor, { container.store.clearLesson(n) }, {
            toast(R.string.cleared)
            showLesson(n)
        }, { e ->
            Log.w(TAG, "clear failed", e)
            toast(R.string.save_failed)
            showLesson(n)
        })
    }

    // ---- bridge callbacks (WebView thread) ----

    override fun onAnswer(token: String, key: String, value: String) {
        val session = synchronized(sessions) { sessions[token] } ?: return
        if (key !in session.keys) return
        val clean = value.take(AppConfig.MAX_ANSWER_LENGTH).filter { it >= ' ' || it == '\t' }
        val now = System.currentTimeMillis()
        container.dbExecutor.execute {
            safeWrite { container.store.saveAnswer(session.lesson, key, clean, now) }
        }
    }

    override fun onScroll(token: String, ratio: Float) {
        val session = synchronized(sessions) { sessions[token] } ?: return
        lastScroll.set(ScrollPosition(session.lesson, ratio.coerceIn(0f, 1f)))
    }

    private fun safeWrite(write: () -> Unit) {
        try {
            write()
        } catch (e: SQLException) {
            Log.w(TAG, "database write failed", e)
            container.mainHandler.post { toast(R.string.save_failed) }
        }
    }

    // ---- lifecycle ----

    /** Asks the page to send unsaved answers and its reading position right now. */
    private fun flushPage(then: (() -> Unit)? = null) {
        if (webDestroyed) {
            then?.invoke()
            return
        }
        if (then == null) {
            web.evaluateJavascript(FLUSH_SCRIPT, null)
            return
        }
        var done = false
        val continueOnce = {
            if (!done) {
                done = true
                then()
            }
        }
        web.evaluateJavascript(FLUSH_SCRIPT) { continueOnce() }
        // Safety net in case the page cannot answer (e.g. a busy renderer).
        container.mainHandler.postDelayed({ continueOnce() }, FLUSH_TIMEOUT_MS)
    }

    private fun persistScroll() {
        val scroll = lastScroll.getAndSet(null) ?: return
        container.dbExecutor.execute { safeWrite { container.store.saveScroll(scroll.lesson, scroll.ratio) } }
    }

    override fun onResume() {
        super.onResume()
        if (webDestroyed) return
        web.onResume()
        // Apply changes made in Settings while this lesson was in the background.
        val settings = container.settings
        if (settings.textScalePercent != shownTextScale) {
            shownTextScale = settings.textScalePercent
            web.settings.textZoom = textZoomFor(shownTextScale)
        }
        if (index != null && settings.showStressMarks != shownWithStressMarks) showLesson(lessonNumber)
    }

    override fun onPause() {
        flushPage()
        if (!webDestroyed) web.onPause()
        super.onPause()
    }

    override fun onStop() {
        persistScroll()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_LESSON, lessonNumber)
    }

    override fun onDestroy() {
        loadHandle?.cancel()
        destroyWebView()
        super.onDestroy()
    }

    private fun destroyWebView() {
        if (webDestroyed) return
        webDestroyed = true
        (web.parent as? ViewGroup)?.removeView(web)
        web.destroy()
    }

    companion object {
        private const val TAG = "LessonActivity"
        private const val EXTRA_LESSON = "lesson"
        private const val STATE_LESSON = "lesson"
        private const val MENU_LARGER = 1
        private const val MENU_SMALLER = 2
        private const val MENU_CLEAR = 3
        private const val MENU_SETTINGS = 4
        private const val DISABLED_ALPHA = 0.4f
        private const val FLUSH_SCRIPT = "window.__flush && window.__flush();"
        private const val FLUSH_TIMEOUT_MS = 700L

        fun intent(context: Context, lesson: Int): Intent =
            Intent(context, LessonActivity::class.java).putExtra(EXTRA_LESSON, lesson)
    }
}
