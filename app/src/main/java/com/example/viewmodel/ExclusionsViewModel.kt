package com.example.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.AppContainer
import com.example.data.db.ExclusionEntity
import com.example.data.db.ExclusionType
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class ExclusionsViewModel(
    private val container: AppContainer,
) : ViewModel() {

    val exclusions: StateFlow<List<ExclusionEntity>> =
        container.exclusionRepository.exclusions
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun addExclusion(type: ExclusionType, pattern: String, label: String) {
        if (pattern.isBlank()) return
        viewModelScope.launch {
            container.exclusionRepository.addExclusion(type, pattern, label)
        }
    }

    fun toggle(entity: ExclusionEntity, enabled: Boolean) {
        viewModelScope.launch {
            container.exclusionRepository.toggleExclusion(entity, enabled)
        }
    }

    fun delete(id: Long) {
        viewModelScope.launch {
            container.exclusionRepository.deleteExclusion(id)
        }
    }

    class Factory(private val container: AppContainer) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return ExclusionsViewModel(container) as T
        }
    }
}
