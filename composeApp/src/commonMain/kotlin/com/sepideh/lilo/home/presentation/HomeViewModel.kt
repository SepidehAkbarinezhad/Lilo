package com.sepideh.lilo.home.presentation

import com.sepideh.lilo.password.domain.repository.PasswordRepository
import com.sepideh.lilo.password.domain.crypto.UnlockResult
import com.sepideh.lilo.password.domain.crypto.VaultCrypto

import androidx.lifecycle.viewModelScope
import com.sepideh.lilo.app.navigation.AppRoutes
import kotlinx.coroutines.Job
import com.sepideh.lilo.core.presentation.BaseAction
import com.sepideh.lilo.core.presentation.BaseViewModel
import com.sepideh.lilo.home.presentation.model.ReportDetail
import com.sepideh.lilo.note.domain.repository.NoteRepository
import com.sepideh.lilo.password.domain.repository.PasswordNoticeStore
import com.sepideh.lilo.task.domain.repository.TaskRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import com.sepideh.lilo.home.presentation.model.LiloFeature
import com.sepideh.lilo.task.domain.usecase.TaskMutations
import kotlinx.coroutines.launch
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.update

class HomeViewModel(
    private val taskRepository: TaskRepository,
    private val noteRepository: NoteRepository,
    private val taskMutations: TaskMutations,
    private val passwordRepository: PasswordRepository,
    private val crypto: VaultCrypto,
    private val passwordNoticeStore: PasswordNoticeStore,
) : BaseViewModel() {

    private val _state = MutableStateFlow(HomeState())
    val state : StateFlow<HomeState> = _state
    private val observedFeatures = mutableSetOf<LiloFeature>()


    private var passwordOpening: Job? = null
    private var passwordNoticeJob: Job? = null

    override fun onResetState() {
        passwordNoticeJob?.cancel()
        passwordOpening?.cancel()
        if (_state.value.openingPasswordId != null) crypto.lock()
        _state.update { it.copy(pendingPasswordDestination = null, openingPasswordId = null, passwordRequest = null,
            passwordAuthError = null, passwordOpenFailed = false) }
    }

    override fun onAction(action: BaseAction) {
        // A slow notice check must not enqueue a second route while Home is leaving.
        if (action is BaseAction.OnNavigateTo) passwordNoticeJob?.cancel()
        super.onAction(action)
        if (action !is HomeAction) return

        when (action) {
            is HomeAction.OpenFeature -> openFeature(action.destination)
            HomeAction.AcknowledgePasswordNotice -> acknowledgePasswordNotice()
            is HomeAction.CompleteTask -> completeTask(action.id)
            is HomeAction.ObserveFeature -> observeFeature(action.feature)
            is HomeAction.RetryFeature -> if (action.feature in _state.value.failedFeatures) observeFeature(action.feature)
        }
    }

    private fun openFeature(destination: AppRoutes) {
        if (destination != AppRoutes.Passwords.List && destination !is AppRoutes.Passwords.Detail) {
            onAction(BaseAction.OnNavigateTo(destination))
            return
        }
        if (passwordNoticeJob?.isActive == true || state.value.pendingPasswordDestination != null ||
            state.value.openingPasswordId != null) return

        passwordNoticeJob = viewModelScope.launch {
            val acknowledged = try {
                passwordNoticeStore.isPasswordNoticeAcknowledged()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                false
            }
            if (acknowledged) continueToPasswords(destination)
            else _state.update { it.copy(pendingPasswordDestination = destination) }
        }
    }

    private fun acknowledgePasswordNotice() {
        val destination = state.value.pendingPasswordDestination ?: return
        if (passwordNoticeJob?.isActive == true) return
        passwordNoticeJob = viewModelScope.launch {
            try {
                passwordNoticeStore.acknowledgePasswordNotice()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                return@launch
            }
            _state.update { it.copy(pendingPasswordDestination = null) }
            continueToPasswords(destination)
        }
    }

    private fun continueToPasswords(destination: AppRoutes) {
        val recordId = (destination as? AppRoutes.Passwords.Detail)?.passwordId
        if (recordId != null) openPassword(recordId)
        else super.onAction(BaseAction.OnNavigateTo(destination))
    }

    private fun openPassword(id: String) {
        if (id.isBlank() || _state.value.openingPasswordId != null) return
        crypto.lock()
        _state.update { it.copy(openingPasswordId = id, passwordAuthError = null, passwordOpenFailed = false) }
        passwordOpening = viewModelScope.launch {
            try {
                val request = passwordRepository.unlockRequest(id)
                if (_state.value.openingPasswordId == id) _state.update { it.copy(passwordRequest = request) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) {
                _state.update { it.copy(openingPasswordId = null, passwordOpenFailed = true) }
            }
        }
    }

    fun passwordAuthenticated(result: UnlockResult) {
        val id = _state.value.openingPasswordId ?: return
        val session = crypto.session.value
        val authenticated = result == UnlockResult.SUCCESS && _state.value.passwordRequest?.id == id &&
            session.unlocked && session.recordId == id
        if (!authenticated) crypto.lock()
        _state.update { it.copy(openingPasswordId = null, passwordRequest = null,
            passwordAuthError = when {
                authenticated || result == UnlockResult.CANCELLED -> null
                result == UnlockResult.SUCCESS -> UnlockResult.FAILED
                else -> result
            }) }
        if (authenticated) onAction(BaseAction.OnNavigateTo(AppRoutes.Passwords.Detail(id)))
    }

    private fun completeTask(id: Long) {
        if (id in _state.value.completingTaskIds) return
        _state.update { it.copy(completingTaskIds = it.completingTaskIds + id, completionFailed = false) }
        viewModelScope.launch {
            try { taskMutations.setCompleted(id, true) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { _state.update { it.copy(completionFailed = true) } }
            finally { _state.update { it.copy(completingTaskIds = it.completingTaskIds - id) } }
        }
    }

    private fun observeFeature(feature: LiloFeature) {
        if (!observedFeatures.add(feature)) return // already subscribed

        _state.update { it.copy(failedFeatures = it.failedFeatures - feature) }
        val report: Flow<ReportDetail> = when (feature) {
            LiloFeature.TASKS -> combine(
                taskRepository.getAllTasks(), taskRepository.observeTaskCount(),
                taskRepository.observeTaskCount(done = false), ::taskHomeReport,
            )
            LiloFeature.NOTES -> combine(
                noteRepository.getAllNotes(), noteRepository.observeNoteCount(), ::noteHomeReport,
            )
            LiloFeature.PASSWORDS -> combine(
                passwordRepository.observePasswords(), passwordRepository.observePasswordCount(), ::passwordHomeReport,
            )
        }
        report.onEach { detail ->
                _state.update { current ->
                    current.copy(reportDetails = current.reportDetails + (feature to detail))
                }
            }
            .catch {
                observedFeatures.remove(feature)
                _state.update { it.copy(failedFeatures = it.failedFeatures + feature) }
            }
            .launchIn(viewModelScope)
    }



}
