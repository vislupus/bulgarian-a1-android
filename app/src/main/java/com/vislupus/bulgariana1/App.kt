package com.vislupus.bulgariana1

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.os.Process
import com.vislupus.bulgariana1.config.AppSettings
import com.vislupus.bulgariana1.data.course.CourseRepository
import com.vislupus.bulgariana1.data.local.ProgressDatabase
import com.vislupus.bulgariana1.data.local.ProgressStore
import com.vislupus.bulgariana1.ui.TaskRunner
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.ThreadFactory

class App : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

/** Manual dependency container: one instance of each app-wide service. */
class AppContainer(app: Application) {
    val settings = AppSettings(app)
    val mainHandler = Handler(Looper.getMainLooper())

    /**
     * All database work runs here, one task at a time, in the order it was requested
     * (so a lesson page always reads answers after the writes queued before it).
     */
    val dbExecutor: ExecutorService = Executors.newSingleThreadExecutor(backgroundThreads("progress-db"))

    /** Building the course index and reading import files (no database writes). */
    val workExecutor: ExecutorService = Executors.newSingleThreadExecutor(backgroundThreads("lesson-work"))

    val tasks = TaskRunner(mainHandler)
    val store = ProgressStore(ProgressDatabase(app))
    val course = CourseRepository(app.assets)

    private fun backgroundThreads(name: String) = ThreadFactory { runnable ->
        Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            runnable.run()
        }, name)
    }
}
