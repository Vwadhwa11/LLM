package com.magic.useLLm

import android.content.ComponentCallbacks2
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.magic.useLLm.data.platform.LlmMemoryCoordinator
import com.magic.useLLm.presentation.ChatApp
import com.magic.useLLm.presentation.ui.theme.LLMTheme

class MainActivity : ComponentActivity() {

    private var memoryCallbacksRegistered = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        registerMemoryCallbacks()
        setContent {
            LLMTheme {
                ChatApp()
            }
        }
    }

    override fun onStop() {
        super.onStop()
        LlmMemoryCoordinator.onAppBackgrounded(applicationContext)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        when (level) {
            ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
            ComponentCallbacks2.TRIM_MEMORY_COMPLETE,
            -> LlmMemoryCoordinator.onTrimMemoryCritical(applicationContext)
            ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN,
            -> LlmMemoryCoordinator.onAppBackgrounded(applicationContext)
        }
    }

    private fun registerMemoryCallbacks() {
        if (memoryCallbacksRegistered) return
        memoryCallbacksRegistered = true
        registerComponentCallbacks(
            object : android.content.ComponentCallbacks2 {
                override fun onConfigurationChanged(newConfig: android.content.res.Configuration) = Unit

                override fun onLowMemory() {
                    LlmMemoryCoordinator.onTrimMemoryCritical(applicationContext)
                }

                override fun onTrimMemory(level: Int) {
                    when (level) {
                        ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL,
                        ComponentCallbacks2.TRIM_MEMORY_COMPLETE,
                        -> LlmMemoryCoordinator.onTrimMemoryCritical(applicationContext)
                        ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN,
                        -> LlmMemoryCoordinator.onAppBackgrounded(applicationContext)
                    }
                }
            },
        )
    }
}
