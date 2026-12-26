package com.proboo.app

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import androidx.test.platform.app.InstrumentationRegistry
import com.proboo.app.limits.LimitService
import org.junit.Assert.*
import org.junit.Test

class AccessTest {
    @Test fun accessibilityServiceDiscoverableAndPackageOnly() {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val manager=requireNotNull(context.getSystemService(AccessibilityManager::class.java))
        val info=manager.installedAccessibilityServiceList.single {it.resolveInfo.serviceInfo.name==LimitService::class.java.name}
        assertEquals(Manifest.permission.BIND_ACCESSIBILITY_SERVICE,info.resolveInfo.serviceInfo.permission)
        assertEquals(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED,info.eventTypes)
        assertEquals(0,info.capabilities and AccessibilityServiceInfo.CAPABILITY_CAN_RETRIEVE_WINDOW_CONTENT)
        assertTrue(info.resolveInfo.serviceInfo.exported)
        assertEquals("ProBoo app limits",info.resolveInfo.loadLabel(context.packageManager).toString())
    }
}
