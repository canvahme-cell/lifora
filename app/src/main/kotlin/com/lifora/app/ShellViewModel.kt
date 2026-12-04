package com.lifora.app

import androidx.lifecycle.ViewModel
import com.lifora.core.data.records.RecordRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject

/** Small lookups the app shell needs to open linked items. */
@HiltViewModel
class ShellViewModel @Inject constructor(private val records: RecordRepository) : ViewModel() {
    /** A price entry opens its product's page. */
    suspend fun parentOf(id: String): String? = records.get(id)?.parentId?.takeIf { it.isNotEmpty() }
}
