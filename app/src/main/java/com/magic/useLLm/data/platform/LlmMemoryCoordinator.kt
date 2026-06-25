package com.magic.useLLm.data.platform

import android.content.Context
import com.magic.useLLm.data.platform.DeviceMemoryGuard
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Global hooks for unloading the LLM under memory pressure or when the app backgrounds.
 * [ChatViewModel] registers a listener to close its session.
 */
object LlmMemoryCoordinator {

    fun interface Listener {
        fun onUnloadRequested(reason: String)
    }

    private val listeners = CopyOnWriteArrayList<Listener>()

    fun register(listener: Listener) {
        listeners.addIfAbsent(listener)
    }

    fun unregister(listener: Listener) {
        listeners.remove(listener)
    }

    fun onAppBackgrounded(context: Context) {
        if (!DeviceMemoryGuard.unloadOnBackground(context)) return
        notifyUnload("app backgrounded")
    }

    fun onTrimMemoryCritical(context: Context) {
        notifyUnload("system low memory")
    }

    private fun notifyUnload(reason: String) {
        listeners.forEach { it.onUnloadRequested(reason) }
    }
}
