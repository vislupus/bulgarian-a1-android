package com.vislupus.bulgariana1.ui.course

import android.content.res.Resources
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.BaseAdapter
import android.widget.ImageView
import android.widget.TextView
import com.vislupus.bulgariana1.R
import com.vislupus.bulgariana1.data.course.CourseIndex
import com.vislupus.bulgariana1.data.course.LessonInfo
import com.vislupus.bulgariana1.data.local.LessonProgress
import com.vislupus.bulgariana1.data.local.ProgressSummary
import com.vislupus.bulgariana1.ui.Localization

sealed interface CourseRow {
    data class Week(val week: Int, val unitBulgarian: String, val unitEnglish: String) : CourseRow
    data class Lesson(val info: LessonInfo, val progress: LessonProgress) : CourseRow
}

/** Weeks and lessons of the course (framework ListView adapter with view recycling). */
class CourseAdapter(private val inflater: LayoutInflater, private val ui: Resources) : BaseAdapter() {
    private var rows: List<CourseRow> = emptyList()

    fun submit(index: CourseIndex, summary: ProgressSummary) {
        val result = ArrayList<CourseRow>(index.size + index.size / 7 + 1)
        var week = 0
        for (info in index.lessons) {
            if (info.week != week) {
                week = info.week
                result += CourseRow.Week(week, info.unitBulgarian, info.unitEnglish)
            }
            result += CourseRow.Lesson(info, summary.of(info.number))
        }
        rows = result
        notifyDataSetChanged()
    }

    override fun getCount() = rows.size
    override fun getItem(position: Int): CourseRow = rows[position]
    override fun getItemId(position: Int): Long = when (val row = rows[position]) {
        is CourseRow.Week -> -row.week.toLong()
        is CourseRow.Lesson -> row.info.number.toLong()
    }
    override fun hasStableIds() = true
    override fun getViewTypeCount() = 2
    override fun getItemViewType(position: Int) = if (rows[position] is CourseRow.Week) TYPE_WEEK else TYPE_LESSON
    override fun areAllItemsEnabled() = false
    override fun isEnabled(position: Int) = rows[position] is CourseRow.Lesson

    override fun getView(position: Int, convertView: View?, parent: ViewGroup): View =
        when (val row = rows[position]) {
            is CourseRow.Week -> bindWeek(row, convertView ?: inflater.inflate(R.layout.item_week, parent, false))
            is CourseRow.Lesson -> bindLesson(row, convertView ?: inflater.inflate(R.layout.item_lesson, parent, false))
        }

    private fun bindWeek(row: CourseRow.Week, view: View): View {
        val holder = view.tag as? WeekHolder ?: WeekHolder(view).also { view.tag = it }
        holder.title.text = ui.getString(R.string.week_label, row.week) + " · " + row.unitBulgarian
        holder.subtitle.text = row.unitEnglish
        holder.subtitle.visibility = if (row.unitEnglish.isEmpty()) View.GONE else View.VISIBLE
        return view
    }

    private fun bindLesson(row: CourseRow.Lesson, view: View): View {
        val holder = view.tag as? LessonHolder ?: LessonHolder(view).also { view.tag = it }
        val info = row.info
        val weekday = Localization.weekdayName(info.number, Localization.locale(ui))
        holder.number.text = info.number.toString()
        holder.number.setBackgroundResource(if (info.isReview) R.drawable.bg_day_badge_review else R.drawable.bg_day_badge)
        holder.title.text = info.title
        holder.subtitle.text = info.subtitle
        holder.meta.text = if (row.progress.filledFields > 0) {
            ui.getString(R.string.lesson_meta_fields, weekday, info.pdfPage, row.progress.filledFields, info.exerciseFieldCount)
        } else {
            ui.getString(R.string.lesson_meta, weekday, info.pdfPage)
        }
        val complete = row.progress.isComplete
        holder.done.visibility = if (complete) View.VISIBLE else View.INVISIBLE
        var description = ui.getString(R.string.lesson_row_description, info.number, info.title, info.subtitle) +
            ". " + holder.meta.text
        if (info.isReview) description += ". " + ui.getString(R.string.lesson_review)
        if (complete) description += ". " + ui.getString(R.string.lesson_completed)
        view.contentDescription = description
        return view
    }

    private class WeekHolder(view: View) {
        val title: TextView = view.findViewById(R.id.week_title)
        val subtitle: TextView = view.findViewById(R.id.week_subtitle)
    }

    private class LessonHolder(view: View) {
        val number: TextView = view.findViewById(R.id.lesson_number)
        val title: TextView = view.findViewById(R.id.lesson_title)
        val subtitle: TextView = view.findViewById(R.id.lesson_subtitle)
        val meta: TextView = view.findViewById(R.id.lesson_meta)
        val done: ImageView = view.findViewById(R.id.lesson_done)
    }

    private companion object {
        const val TYPE_WEEK = 0
        const val TYPE_LESSON = 1
    }
}
