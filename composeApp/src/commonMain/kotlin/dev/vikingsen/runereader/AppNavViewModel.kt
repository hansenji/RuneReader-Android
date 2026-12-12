package dev.vikingsen.runereader

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.vikingsen.runereader.composeapp.resources.Res
import dev.vikingsen.runereader.composeapp.resources.error_open_cbz_failed
import dev.vikingsen.runereader.core.model.AuthState
import dev.vikingsen.runereader.domain.repository.AuthRepository
import dev.vikingsen.runereader.domain.repository.LocalComicRepository
import dev.vikingsen.runereader.feature.reader.api.ReaderRoute
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource

sealed interface AppNavEvent {
    data class OpenLocalComic(val route: ReaderRoute.LocalComic) : AppNavEvent
    data class ShowError(val messageRes: StringResource) : AppNavEvent
}

class AppNavViewModel(
    authRepository: AuthRepository,
    private val localComicRepository: LocalComicRepository,
) : ViewModel() {

    val authState: StateFlow<AuthState> = authRepository.authState
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = AuthState.Loading,
        )

    val sessionExpiredEvents: Flow<String> = authRepository.sessionExpiredEvents

    private val _navEvents = Channel<AppNavEvent>(Channel.BUFFERED)
    val navEvents: Flow<AppNavEvent> = _navEvents.receiveAsFlow()

    fun handleActionViewUri(uri: String) {
        if (uri.isBlank()) return
        viewModelScope.launch {
            localComicRepository.importFromUri(uri = uri, isActionView = true).fold(
                onSuccess = { comic ->
                    _navEvents.send(AppNavEvent.OpenLocalComic(ReaderRoute.LocalComic(comic.id)))
                },
                onFailure = {
                    _navEvents.send(AppNavEvent.ShowError(Res.string.error_open_cbz_failed))
                },
            )
        }
    }
}
