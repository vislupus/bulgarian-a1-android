package com.vislupus.bulgariana1.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Bundle
import android.widget.Toast
import com.vislupus.bulgariana1.App
import com.vislupus.bulgariana1.AppContainer
import com.vislupus.bulgariana1.R
import com.vislupus.bulgariana1.config.AppLanguage
import com.vislupus.bulgariana1.config.AppSettings
import com.vislupus.bulgariana1.config.ThemeMode
import com.vislupus.bulgariana1.domain.lesson.RenderStrings
import java.util.concurrent.Executor

/** Common base: applies the in-app language and theme, runs background tasks, shows messages. */
abstract class BaseActivity : Activity() {

    protected val container: AppContainer get() = (application as App).container

    private lateinit var appliedLanguage: AppLanguage
    private lateinit var appliedTheme: ThemeMode
    private val tasks = ArrayList<TaskHandle>()

    /**
     * Localized resources built from the settings, independent of the Activity's own resources.
     * All texts set from code use these (a WebView can reset an Activity's resource configuration
     * on some Android versions).
     */
    protected lateinit var ui: Resources
        private set

    override fun attachBaseContext(newBase: Context) {
        val settings = AppSettings(newBase)
        appliedLanguage = settings.language
        appliedTheme = settings.themeMode
        super.attachBaseContext(Localization.wrap(newBase, appliedLanguage, appliedTheme))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        ui = Localization.wrap(applicationContext, appliedLanguage, appliedTheme).resources
    }

    override fun onResume() {
        super.onResume()
        val settings = container.settings
        if (settings.language != appliedLanguage || settings.themeMode != appliedTheme) recreate()
    }

    override fun onDestroy() {
        tasks.forEach { it.cancel() }
        tasks.clear()
        super.onDestroy()
    }

    protected val isDarkTheme: Boolean
        get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES

    protected fun str(id: Int, vararg args: Any): String = if (args.isEmpty()) ui.getString(id) else ui.getString(id, *args)

    protected fun toast(id: Int, vararg args: Any) {
        Toast.makeText(this, str(id, *args), Toast.LENGTH_SHORT).show()
    }

    protected fun renderStrings() = RenderStrings(
        answerLabel = ui.getString(R.string.field_answer_label),
        tickLabel = ui.getString(R.string.field_tick_label),
        checkAnswers = ui.getString(R.string.check_answers),
        showAnswers = ui.getString(R.string.show_answers),
        hideAnswers = ui.getString(R.string.hide_answers),
        solutionLabel = ui.getString(R.string.answer_solution_label),
        exampleLabel = ui.getString(R.string.answer_example_label),
        resultCorrect = ui.getString(R.string.check_result_correct),
        resultAllCorrect = ui.getString(R.string.check_result_all_correct),
        resultEmpty = ui.getString(R.string.check_result_empty),
        resultFree = ui.getString(R.string.check_result_free),
        latinHint = ui.getString(R.string.check_latin_hint),
        markCorrect = ui.getString(R.string.check_mark_correct),
        markWrong = ui.getString(R.string.check_mark_wrong),
    )

    protected fun dialog(): AlertDialog.Builder = AlertDialog.Builder(this)

    /** Runs [work] on [executor]; the callbacks run on the main thread unless this screen was destroyed. */
    protected fun <T> runTask(
        executor: Executor,
        work: () -> T,
        onSuccess: (T) -> Unit,
        onError: (Exception) -> Unit,
    ): TaskHandle {
        tasks.removeAll { it.isDone }
        return container.tasks.submit(executor, work, onSuccess, onError).also { tasks += it }
    }
}
