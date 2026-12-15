package com.atlasosint.app

import androidx.work.testing.WorkManagerTestInitHelper
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import java.lang.reflect.Field

@RunWith(RobolectricTestRunner::class)
class MainActivityRefreshLifecycleTest {

    @Test
    fun realActivityLifecycleStartsImmediateRefreshSessionAndCancelsItOnStop() {
        val application = RuntimeEnvironment.getApplication()
        WorkManagerTestInitHelper.initializeTestWorkManager(application)

        val controller = Robolectric.buildActivity(MainActivity::class.java)
            .create()
            .start()
            .resume()
        val activity = controller.get()

        try {
            assertTrue(readField<Boolean>(activity, "appIsForeground"))
            assertNotNull(currentTaskSession(activity))

            controller.pause().stop()
            assertFalse(readField<Boolean>(activity, "appIsForeground"))
            assertNull(currentTaskSession(activity))

            controller.start().resume()
            assertTrue(readField<Boolean>(activity, "appIsForeground"))
            assertNotNull(currentTaskSession(activity))
        } finally {
            controller.pause().stop().destroy()
        }
    }

    private fun currentTaskSession(activity: MainActivity): Long? {
        val registry = readField<ActiveRefreshTaskRegistry>(activity, "activeFeedTaskRegistry")
        return registry.currentSession()
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> readField(target: Any, name: String): T {
        val field: Field = target.javaClass.getDeclaredField(name)
        field.isAccessible = true
        return field.get(target) as T
    }
}
