package com.krishinirnay.feature.privacy

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.krishinirnay.core.data.local.FarmStores
import com.krishinirnay.core.data.repository.FeedbackRepository
import com.krishinirnay.core.data.repository.SettingsRepository
import com.krishinirnay.core.followup.FeedbackCsv
import com.krishinirnay.core.privacy.MyData
import com.krishinirnay.core.privacy.PrivacyChoices
import com.krishinirnay.core.photo.newSharedFile
import com.krishinirnay.core.photo.uriFor
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@HiltViewModel
class PrivacyViewModel @Inject constructor(
    @ApplicationContext private val context: android.content.Context,
    private val farm: FarmStores,
    private val myData: MyData,
    private val feedback: FeedbackRepository,
    private val settings: SettingsRepository,
) : ViewModel() {

    /** Null until the saved answer is read: nobody is asked twice because the disk was slow. */
    val choices: StateFlow<PrivacyChoices?> = flow<PrivacyChoices?> {
        emit(farm.privacy.read())
        emitAll(farm.privacy.flow)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val language: StateFlow<String> = settings.language
    val busy = MutableStateFlow(false)
    val deleteFailed = MutableStateFlow(false)

    fun setLanguage(tag: String) {
        viewModelScope.launch { settings.setLanguage(tag) }
    }

    fun change(transform: (PrivacyChoices) -> PrivacyChoices) {
        viewModelScope.launch { farm.privacy.update(transform) }
    }

    fun exportAll(onReady: (Uri) -> Unit) = run { onReady(myData.export()) }

    fun exportFeedback(onReady: (Uri) -> Unit) = run {
        val csv = FeedbackCsv.of(feedback.load())
        // The mark at the front tells Excel that Hindi and Marathi notes are UTF-8.
        onReady(withContext(Dispatchers.IO) { uriFor(context, newSharedFile(context, "krishinirnay_feedback.csv").apply { writeText("\uFEFF$csv") }) })
    }

    fun deleteAll() = run {
        deleteFailed.value = false
        deleteFailed.value = !myData.deleteAll()
    }

    private fun run(work: suspend () -> Unit) {
        if (busy.value) return
        busy.value = true
        viewModelScope.launch { try { work() } finally { busy.value = false } }
    }
}
