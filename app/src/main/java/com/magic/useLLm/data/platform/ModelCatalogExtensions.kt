package com.magic.useLLm.data.platform

import android.content.Context
import com.magic.useLLm.domain.model.LocalLlmModel
import com.magic.useLLm.domain.model.ModelCatalog

fun ModelCatalog.availableForDevice(context: Context): List<LocalLlmModel> =
    DeviceMemoryGuard.availableModels(context)
