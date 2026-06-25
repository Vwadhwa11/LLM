package com.magic.useLLm.data.local.prefs

import android.content.Context
import com.magic.useLLm.domain.model.LocalLlmModel
import com.magic.useLLm.domain.model.ModelCatalog

class ModelPreferences(context: Context) {

    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun getSelectedModelId(): String =
        prefs.getString(KEY_SELECTED_MODEL_ID, ModelCatalog.default.id)
            ?: ModelCatalog.default.id

    fun setSelectedModelId(modelId: String) {
        prefs.edit().putString(KEY_SELECTED_MODEL_ID, modelId).apply()
    }

    fun getSelectedModel(): LocalLlmModel =
        ModelCatalog.byId(getSelectedModelId())

    companion object {
        private const val PREFS_NAME = "llm_model_prefs"
        private const val KEY_SELECTED_MODEL_ID = "selected_model_id"
    }
}
