package dev.vikingsen.runereader.feature.library.impl.ui

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vikingsen.runereader.core.model.ReadingListItem
import dev.vikingsen.runereader.domain.repository.LibraryRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class ReadingListDetailUiState(
    val title: String = "",
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val items: List<ReadingListItem> = emptyList(),
    val hasError: Boolean = false,
)

class ReadingListDetailViewModel(
    private val readingListId: Int,
    private val title: String,
    private val libraryRepository: LibraryRepository,
) : ViewModel() {

    private val itemsFlow = MutableStateFlow<List<ReadingListItem>>(emptyList())
    private val isLoadingFlow = MutableStateFlow(true)
    private val isRefreshingFlow = MutableStateFlow(false)
    private val hasErrorFlow = MutableStateFlow(false)

    val uiState: StateFlow<ReadingListDetailUiState> = combine(
        itemsFlow,
        isLoadingFlow,
        isRefreshingFlow,
        hasErrorFlow,
    ) { items, isLoading, isRefreshing, hasError ->
        ReadingListDetailUiState(
            title = title,
            isLoading = isLoading,
            isRefreshing = isRefreshing,
            items = items,
            hasError = hasError && items.isEmpty(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = ReadingListDetailUiState(title = title),
    )

    init {
        load(isRefresh = false)
    }

    fun refresh() {
        load(isRefresh = true)
    }

    private fun load(isRefresh: Boolean) {
        viewModelScope.launch {
            if (isRefresh) {
                isRefreshingFlow.value = true
            } else {
                isLoadingFlow.value = true
            }
            hasErrorFlow.value = false
            try {
                libraryRepository.getReadingListItems(readingListId)
                    .onSuccess { list ->
                        itemsFlow.value = list
                        hasErrorFlow.value = false
                    }
                    .onFailure {
                        hasErrorFlow.value = true
                    }
            } finally {
                isLoadingFlow.value = false
                isRefreshingFlow.value = false
            }
        }
    }
}
