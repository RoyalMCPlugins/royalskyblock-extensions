package com.mystipixel.royalskyblock.ext.ecominions

import java.lang.reflect.InvocationTargetException
import java.util.concurrent.atomic.AtomicBoolean
import java.util.logging.Level
import java.util.logging.Logger

/** Logs one kind of failure the first time only, for code that runs per minion or per event. */
class LogOnce(private val logger: Logger, private val message: String) {

    private val logged = AtomicBoolean()

    fun log(problem: Throwable) {
        if (logged.compareAndSet(false, true)) {
            val cause = (problem as? InvocationTargetException)?.cause ?: problem
            logger.log(Level.WARNING, "$message (later errors are not logged)", cause)
        }
    }
}
