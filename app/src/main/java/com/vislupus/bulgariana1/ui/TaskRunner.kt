package com.vislupus.bulgariana1.ui

import android.os.Handler
import java.util.concurrent.Executor

/** Handle of a background task; cancelling only suppresses the result callback. */
class TaskHandle {
    @Volatile var isCancelled = false
        private set

    @Volatile var isDone = false
        internal set

    fun cancel() {
        isCancelled = true
    }
}

/** Runs blocking work on an executor and delivers the result on the main thread. */
class TaskRunner(private val main: Handler) {
    fun <T> submit(executor: Executor, work: () -> T, onSuccess: (T) -> Unit, onError: (Exception) -> Unit): TaskHandle {
        val handle = TaskHandle()
        executor.execute {
            if (handle.isCancelled) {
                handle.isDone = true
                return@execute
            }
            var error: Exception? = null
            var value: T? = null
            try {
                value = work()
            } catch (e: Exception) {
                error = e
            }
            main.post {
                handle.isDone = true
                if (handle.isCancelled) return@post
                val failure = error
                @Suppress("UNCHECKED_CAST")
                if (failure != null) onError(failure) else onSuccess(value as T)
            }
        }
        return handle
    }
}
