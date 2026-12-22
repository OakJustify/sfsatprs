package com.sfs.autopresensi

import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/** Runs blocking network work on a single background thread and delivers the result on the main thread. */
object Async {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun <T> run(work: () -> T, onDone: (Result<T>) -> Unit) {
        executor.execute {
            val result = runCatching(work)
            mainHandler.post { onDone(result) }
        }
    }
}

fun Throwable.shortMessage(): String = message ?: javaClass.simpleName
