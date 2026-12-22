package com.monetcarlos.monetsu.manager.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Provides user-invoked navigation shortcuts while Android binds the service. */
class MonetSUAccessibilityService : AccessibilityService() {
    override fun onServiceConnected() {
        super.onServiceConnected()
        connected.value = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        connected.compareAndSet(this, null)
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        connected.compareAndSet(this, null)
        super.onDestroy()
    }

    companion object {
        private val connected = MutableStateFlow<MonetSUAccessibilityService?>(null)
        internal val connection = connected.asStateFlow()
    }
}
