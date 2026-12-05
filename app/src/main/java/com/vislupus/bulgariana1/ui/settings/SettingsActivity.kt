package com.vislupus.bulgariana1.ui.settings

import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import com.vislupus.bulgariana1.R
import com.vislupus.bulgariana1.config.AppConfig
import com.vislupus.bulgariana1.config.AppLanguage
import com.vislupus.bulgariana1.config.ThemeMode
import com.vislupus.bulgariana1.data.export.ImportProblem
import com.vislupus.bulgariana1.data.export.ProgressFiles
import com.vislupus.bulgariana1.data.export.ProgressImportException
import com.vislupus.bulgariana1.data.export.ProgressJsonCodec
import com.vislupus.bulgariana1.data.export.ProgressSnapshot
import com.vislupus.bulgariana1.data.export.ProgressValidator
import com.vislupus.bulgariana1.ui.BaseActivity
import com.vislupus.bulgariana1.ui.SystemBars
import java.time.Instant
import java.time.LocalDate

/** Appearance, typing help, export/import/reset of progress, about. */
class SettingsActivity : BaseActivity() {

    private class ImportPreview(val snapshot: ProgressSnapshot, val currentAnswers: Int)

    private lateinit var languageValue: TextView
    private lateinit var themeValue: TextView
    private lateinit var textSizeValue: TextView
    private lateinit var textSizePreview: TextView
    private lateinit var textSizeSeek: SeekBar
    private lateinit var stressSwitch: Switch

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)
        val settings = container.settings

        findViewById<ImageButton>(R.id.back_button).apply {
            contentDescription = str(R.string.action_back)
            setOnClickListener { finish() }
        }
        setText(R.id.top_title, R.string.settings_title)
        setText(R.id.section_appearance, R.string.settings_appearance)
        setText(R.id.language_title, R.string.settings_language)
        setText(R.id.theme_title, R.string.settings_theme)
        setText(R.id.text_size_title, R.string.settings_text_size)
        setText(R.id.stress_summary, R.string.settings_stress_summary)
        setText(R.id.section_typing, R.string.settings_typing)
        setText(R.id.typing_text, R.string.settings_typing_text)
        setText(R.id.section_data, R.string.settings_data)
        setText(R.id.export_title, R.string.settings_export)
        setText(R.id.export_summary, R.string.settings_export_summary)
        setText(R.id.import_title, R.string.settings_import)
        setText(R.id.import_summary, R.string.settings_import_summary)
        setText(R.id.reset_progress_title, R.string.settings_reset_progress)
        setText(R.id.reset_progress_summary, R.string.settings_reset_progress_summary)
        setText(R.id.section_about, R.string.settings_about)
        setText(R.id.privacy_text, R.string.settings_privacy)
        setText(R.id.backup_text, R.string.settings_backup_note)
        setText(R.id.licenses_text, R.string.settings_licenses)
        findViewById<TextView>(R.id.version_text).text = str(R.string.settings_version, versionName())

        languageValue = findViewById(R.id.language_value)
        themeValue = findViewById(R.id.theme_value)
        findViewById<View>(R.id.row_language).setOnClickListener { chooseLanguage() }
        findViewById<View>(R.id.row_theme).setOnClickListener { chooseTheme() }

        textSizeValue = findViewById(R.id.text_size_value)
        textSizePreview = findViewById(R.id.text_size_preview)
        textSizePreview.text = str(R.string.text_size_preview)
        textSizeSeek = findViewById(R.id.text_size_seek)
        textSizeSeek.max = (AppConfig.TEXT_SCALE_MAX - AppConfig.TEXT_SCALE_MIN) / AppConfig.TEXT_SCALE_STEP
        textSizeSeek.contentDescription = str(R.string.settings_text_size)
        textSizeSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar, progress: Int, fromUser: Boolean) {
                val percent = AppConfig.TEXT_SCALE_MIN + progress * AppConfig.TEXT_SCALE_STEP
                showTextSize(percent)
                if (fromUser) container.settings.textScalePercent = percent
            }

            override fun onStartTrackingTouch(seekBar: SeekBar) = Unit
            override fun onStopTrackingTouch(seekBar: SeekBar) = Unit
        })

        stressSwitch = findViewById(R.id.stress_switch)
        stressSwitch.text = str(R.string.settings_stress)
        stressSwitch.setOnCheckedChangeListener { _, checked -> settings.showStressMarks = checked }

        findViewById<View>(R.id.row_export).setOnClickListener { startExport() }
        findViewById<View>(R.id.row_import).setOnClickListener { startImport() }
        findViewById<View>(R.id.row_reset_progress).setOnClickListener { confirmResetProgress() }
        findViewById<Button>(R.id.reset_settings_button).apply {
            text = str(R.string.settings_reset_settings)
            setOnClickListener {
                container.settings.resetToDefaults()
                toast(R.string.settings_reset_done)
                recreate()
            }
        }

        val scroll = findViewById<ScrollView>(R.id.scroll)
        SystemBars.apply(this, findViewById(R.id.root), findViewById(R.id.top_bar), scroll, lightBackground = !isDarkTheme)
        showValues()
    }

    private fun setText(viewId: Int, stringId: Int) {
        findViewById<TextView>(viewId).text = str(stringId)
    }

    private fun showValues() {
        val settings = container.settings
        languageValue.text = languageLabel(settings.language)
        themeValue.text = themeLabel(settings.themeMode)
        textSizeSeek.progress = (settings.textScalePercent - AppConfig.TEXT_SCALE_MIN) / AppConfig.TEXT_SCALE_STEP
        showTextSize(settings.textScalePercent)
        stressSwitch.isChecked = settings.showStressMarks
    }

    private fun showTextSize(percent: Int) {
        textSizeValue.text = str(R.string.settings_text_size_value, percent)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) textSizeSeek.stateDescription = textSizeValue.text
        textSizePreview.setTextSize(TypedValue.COMPLEX_UNIT_SP, BASE_PREVIEW_SP * percent / 100f)
    }

    private fun languageLabel(language: AppLanguage) = when (language) {
        AppLanguage.ENGLISH -> str(R.string.language_english)
        AppLanguage.BULGARIAN -> str(R.string.language_bulgarian)
    }

    private fun themeLabel(theme: ThemeMode) = when (theme) {
        ThemeMode.SYSTEM -> str(R.string.theme_system)
        ThemeMode.LIGHT -> str(R.string.theme_light)
        ThemeMode.DARK -> str(R.string.theme_dark)
    }

    private fun chooseLanguage() {
        val options = AppLanguage.entries
        dialog()
            .setTitle(str(R.string.settings_language))
            .setSingleChoiceItems(options.map(::languageLabel).toTypedArray(), options.indexOf(container.settings.language)) { d, which ->
                d.dismiss()
                if (options[which] != container.settings.language) {
                    container.settings.language = options[which]
                    recreate()
                }
            }
            .setNegativeButton(str(R.string.action_cancel), null)
            .show()
    }

    private fun chooseTheme() {
        val options = ThemeMode.entries
        dialog()
            .setTitle(str(R.string.settings_theme))
            .setSingleChoiceItems(options.map(::themeLabel).toTypedArray(), options.indexOf(container.settings.themeMode)) { d, which ->
                d.dismiss()
                if (options[which] != container.settings.themeMode) {
                    container.settings.themeMode = options[which]
                    recreate()
                }
            }
            .setNegativeButton(str(R.string.action_cancel), null)
            .show()
    }

    // ---- export / import / reset ----

    private fun startExport() {
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("application/json")
            .putExtra(Intent.EXTRA_TITLE, "${AppConfig.EXPORT_FILE_PREFIX}-${LocalDate.now()}.json")
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_EXPORT)
    }

    private fun startImport() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT)
            .addCategory(Intent.CATEGORY_OPENABLE)
            .setType("*/*")
            .putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain", "application/octet-stream"))
        @Suppress("DEPRECATION")
        startActivityForResult(intent, REQUEST_IMPORT)
    }

    @Deprecated("Framework Activity result API (no AndroidX in this app)")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) return
        when (requestCode) {
            REQUEST_EXPORT -> export(uri)
            REQUEST_IMPORT -> readImport(uri)
        }
    }

    private fun export(uri: Uri) {
        val files = ProgressFiles(contentResolver)
        val appId = packageName
        val name = versionName()
        val code = versionCode()
        // Runs on the database thread so the snapshot is consistent with pending writes.
        runTask(container.dbExecutor, {
            val json = ProgressJsonCodec.encode(container.store.snapshot(), appId, name, code, Instant.now())
            files.write(uri, json)
        }, { toast(R.string.export_done) }, { e ->
            Log.w(TAG, "export failed", e)
            toast(R.string.export_failed)
        })
    }

    private fun readImport(uri: Uri) {
        val files = ProgressFiles(contentResolver)
        val strings = renderStrings()
        runTask(container.workExecutor, {
            val text = files.read(uri, AppConfig.IMPORT_MAX_BYTES)
            val lessonCount = container.course.index(strings).size
            val snapshot = ProgressValidator.validate(
                ProgressJsonCodec.decode(text),
                lessonCount = lessonCount,
                maxValueLength = AppConfig.MAX_ANSWER_LENGTH,
                maxAnswers = AppConfig.IMPORT_MAX_ANSWERS,
            )
            ImportPreview(snapshot, container.store.answerCount())
        }, { preview -> confirmImport(preview) }, { e ->
            Log.w(TAG, "import rejected: ${e.message}")
            toast(importMessage(e))
        })
    }

    private fun confirmImport(preview: ImportPreview) {
        val answers = ui.getQuantityString(R.plurals.answers_count, preview.snapshot.answerCount, preview.snapshot.answerCount)
        val lessons = ui.getQuantityString(R.plurals.lessons_count, preview.snapshot.lessonCount, preview.snapshot.lessonCount)
        val current = ui.getQuantityString(R.plurals.answers_count, preview.currentAnswers, preview.currentAnswers)
        dialog()
            .setTitle(str(R.string.import_title))
            .setMessage(str(R.string.import_message, answers, lessons, current))
            .setNegativeButton(str(R.string.action_cancel), null)
            .setPositiveButton(str(R.string.action_import)) { _, _ ->
                val now = System.currentTimeMillis()
                runTask(container.dbExecutor, { container.store.replaceAll(preview.snapshot, now) }, {
                    toast(R.string.import_done)
                }, { e ->
                    Log.w(TAG, "import failed", e)
                    toast(R.string.import_failed)
                })
            }
            .show()
    }

    private fun importMessage(e: Exception): Int = when ((e as? ProgressImportException)?.problem) {
        ImportProblem.UNREADABLE -> R.string.import_unreadable
        ImportProblem.TOO_LARGE -> R.string.import_too_large
        ImportProblem.NOT_PROGRESS_FILE -> R.string.import_not_progress
        ImportProblem.NEWER_VERSION -> R.string.import_newer
        ImportProblem.INVALID_CONTENT -> R.string.import_invalid
        null -> R.string.import_failed
    }

    private fun confirmResetProgress() {
        val strings = renderStrings()
        runTask(container.workExecutor, { container.course.index(strings).size }, { lessons ->
            dialog()
                .setTitle(str(R.string.reset_title))
                .setMessage(str(R.string.reset_message, lessons))
                .setNegativeButton(str(R.string.action_cancel), null)
                .setPositiveButton(str(R.string.action_delete)) { _, _ ->
                    runTask(container.dbExecutor, { container.store.resetAll() }, { toast(R.string.reset_done) }, { e ->
                        Log.w(TAG, "reset failed", e)
                        toast(R.string.save_failed)
                    })
                }
                .show()
        }, { e -> Log.w(TAG, "course index failed", e) })
    }

    // ---- package info ----

    @Suppress("DEPRECATION")
    private fun packageInfo() = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        packageManager.getPackageInfo(packageName, PackageManager.PackageInfoFlags.of(0))
    } else {
        packageManager.getPackageInfo(packageName, 0)
    }

    private fun versionName(): String = packageInfo().versionName.orEmpty()

    @Suppress("DEPRECATION")
    private fun versionCode(): Long = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        packageInfo().longVersionCode
    } else {
        packageInfo().versionCode.toLong()
    }

    private companion object {
        const val TAG = "SettingsActivity"
        const val REQUEST_EXPORT = 41
        const val REQUEST_IMPORT = 42
        const val BASE_PREVIEW_SP = 16f
    }
}
