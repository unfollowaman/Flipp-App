package com.example

import android.util.Log
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AppLoggerTest {

    @Before
    fun setUp() {
        ShadowLog.clear()
        AppLogger.debugLoggingEnabled = true
    }

    @After
    fun tearDown() {
        AppLogger.debugLoggingEnabled = BuildConfig.DEBUG
    }

    @Test
    fun `test e without throwable`() {
        AppLogger.e("TEST_TAG", "error message")
        val logs = ShadowLog.getLogs()
        val log = logs.find { it.tag == "TEST_TAG" && it.msg == "error message" }
        assertNotNull(log)
        assertEquals(Log.ERROR, log?.type)
        assertNull(log?.throwable)
    }

    @Test
    fun `test e with throwable in debug mode`() {
        val exception = RuntimeException("something went wrong")
        AppLogger.e("TEST_TAG", "error message with exception", exception)
        val logs = ShadowLog.getLogs()
        val log = logs.find { it.tag == "TEST_TAG" && it.msg == "error message with exception" }
        assertNotNull(log)
        assertEquals(Log.ERROR, log?.type)
        assertEquals(exception, log?.throwable)
    }

    @Test
    fun `test d`() {
        AppLogger.d("TEST_TAG", "debug message")
        val logs = ShadowLog.getLogs()
        val log = logs.find { it.tag == "TEST_TAG" && it.msg == "debug message" }
        assertNotNull(log)
        assertEquals(Log.DEBUG, log?.type)
    }

    @Test
    fun `test i`() {
        AppLogger.i("TEST_TAG", "info message")
        val logs = ShadowLog.getLogs()
        val log = logs.find { it.tag == "TEST_TAG" && it.msg == "info message" }
        assertNotNull(log)
        assertEquals(Log.INFO, log?.type)
    }

    @Test
    fun `test w without throwable`() {
        AppLogger.w("TEST_TAG", "warning message")
        val logs = ShadowLog.getLogs()
        val log = logs.find { it.tag == "TEST_TAG" && it.msg == "warning message" }
        assertNotNull(log)
        assertEquals(Log.WARN, log?.type)
        assertNull(log?.throwable)
    }

    @Test
    fun `test w with throwable in debug mode`() {
        val exception = IllegalArgumentException("invalid argument")
        AppLogger.w("TEST_TAG", "warning message with exception", exception)
        val logs = ShadowLog.getLogs()
        val log = logs.find { it.tag == "TEST_TAG" && it.msg == "warning message with exception" }
        assertNotNull(log)
        assertEquals(Log.WARN, log?.type)
        assertEquals(exception, log?.throwable)
    }

    @Test
    fun `release mode suppresses debug info raw messages and throwable stacktraces`() {
        AppLogger.debugLoggingEnabled = false
        val exception = IllegalStateException("/data/user/0/secret/file.pdf")

        AppLogger.d("REL_TAG", "debug hidden")
        AppLogger.i("REL_TAG", "info hidden")
        AppLogger.w("REL_TAG", "raw warning /data/user/0/secret/doc.pdf", exception)
        AppLogger.e("REL_TAG", "raw error /data/user/0/secret/doc.pdf", exception)

        val logs = ShadowLog.getLogs().filter { it.tag == "REL_TAG" }
        assertNull(logs.find { it.type == Log.DEBUG })
        assertNull(logs.find { it.type == Log.INFO })

        val warnLog = logs.find { it.type == Log.WARN }
        assertNotNull(warnLog)
        assertEquals("Operation warning", warnLog?.msg)
        assertNull("Release warning must omit raw throwable", warnLog?.throwable)

        val errorLog = logs.find { it.type == Log.ERROR }
        assertNotNull(errorLog)
        assertEquals("Operation error", errorLog?.msg)
        assertNull("Release error must omit raw throwable", errorLog?.throwable)
    }
}
