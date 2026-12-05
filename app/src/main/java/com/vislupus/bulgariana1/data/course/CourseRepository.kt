package com.vislupus.bulgariana1.data.course

import android.content.res.AssetManager
import com.vislupus.bulgariana1.config.AppConfig
import com.vislupus.bulgariana1.domain.lesson.RenderStrings

/** Style and script that every lesson page embeds. */
class PageAssets(val css: String, val script: String)

/** Lessons shipped as app assets (assets/lessons/NNN_*.md - the same files as the printed book). */
class CourseRepository(private val assets: AssetManager) : LessonSource {
    @Volatile private var index: CourseIndex? = null
    @Volatile private var pageAssets: PageAssets? = null
    @Volatile private var answerFiles: Set<String>? = null

    override fun lessonFiles(): List<String> = assets.list(AppConfig.LESSON_ASSET_DIR)?.toList().orEmpty()

    override fun read(fileName: String): String = readAsset("${AppConfig.LESSON_ASSET_DIR}/$fileName")

    /** Builds the course index once (parses all lessons); call from a background thread. */
    fun index(strings: RenderStrings): CourseIndex =
        index ?: synchronized(this) {
            index ?: CourseIndexBuilder.build(this, strings).also { index = it }
        }

    /** Text of the lesson's answer key (assets/answers/NNN.txt), or null if the lesson has none. */
    fun answerKeySource(lesson: Int): String? {
        val names = answerFiles ?: (assets.list(AppConfig.ANSWER_ASSET_DIR)?.toSet().orEmpty()).also { answerFiles = it }
        val name = String.format(java.util.Locale.ROOT, "%03d.txt", lesson)
        return if (name in names) readAsset("${AppConfig.ANSWER_ASSET_DIR}/$name") else null
    }

    fun pageAssets(): PageAssets =
        pageAssets ?: synchronized(this) {
            pageAssets ?: PageAssets(readAsset(AppConfig.LESSON_CSS_ASSET), readAsset(AppConfig.LESSON_SCRIPT_ASSET))
                .also { pageAssets = it }
        }

    private fun readAsset(path: String): String =
        assets.open(path).use { it.readBytes().toString(Charsets.UTF_8) }
}
