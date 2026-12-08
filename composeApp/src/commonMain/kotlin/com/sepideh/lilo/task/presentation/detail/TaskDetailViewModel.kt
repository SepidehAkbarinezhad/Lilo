package com.sepideh.lilo.task.presentation.detail

import com.sepideh.lilo.core.domain.validation.DuplicateNameException
import androidx.lifecycle.viewModelScope
import com.sepideh.lilo.task.domain.TaskGroupFactory
import com.sepideh.lilo.task.domain.repository.TaskGroupRepository
import com.sepideh.lilo.task.presentation.toPresentationList
import com.sepideh.lilo.core.domain.model.AppLanguage
import com.sepideh.lilo.core.presentation.BaseAction
import com.sepideh.lilo.core.presentation.BaseViewModel
import com.sepideh.lilo.task.domain.reminder.ReminderPermissions
import com.sepideh.lilo.settings.domain.usecase.LanguageProvider
import com.sepideh.lilo.task.domain.model.Task
import com.sepideh.lilo.task.domain.repository.TaskRepository
import com.sepideh.lilo.task.domain.usecase.ExpiredReminderException
import com.sepideh.lilo.task.domain.usecase.TaskMutations
import com.sepideh.lilo.task.presentation.model.Priority
import com.sepideh.lilo.task.domain.model.RepeatRule
import com.sepideh.lilo.task.domain.model.ReminderSoundType
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import lilo.composeapp.generated.resources.Res
import lilo.composeapp.generated.resources.error_empty_field_label

@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class TaskDetailViewModel(
    private val taskGroupFactory: TaskGroupFactory,
    private val languageProvider: LanguageProvider,
    private val taskRepository: TaskRepository,
    private val taskGroupRepository: TaskGroupRepository,
    private val mutations: TaskMutations,
    private val permissions: ReminderPermissions,
) : BaseViewModel() {
    private val local = MutableStateFlow(TaskDetailState(monthlyRemindersSupported = mutations.supportsMonthlyReminders))
    private var loadedTaskId: Long? = null
    private var original = local.value.task
    private val refresh = MutableStateFlow(0)
    private val groups = refresh.flatMapLatest {
        taskGroupRepository.getAllGroups()
            .catch { local.update { it.copy(hasError = true) }; emit(emptyList()) }
    }
    val stateValue = combine(local, groups, languageProvider.languageFlow) { state, groups, language ->
        val items = groups.toPresentationList(language)
        state.copy(groups = items, selectedGroup = items.find { it.id == state.task.groupId })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), local.value)

    override fun onAction(action: BaseAction) {
        super.onAction(action)
        when (action) {
            TaskDetailAction.Retry -> {
                if (local.value.isSaving || local.value.isLoading) return
                local.update { it.copy(hasError = false) }
                refresh.update { it + 1 }
                if (local.value.loadFailed) loadedTaskId?.let { id ->
                    loadedTaskId = null
                    onAction(TaskDetailAction.OnGetSelectedTaskInfo(id))
                }
            }
            TaskDetailAction.Back -> if (!local.value.isSaving && !local.value.isLoading && !local.value.isAddingGroup) {
                val draft = local.value
                if (draft.task != original || draft.selectedImages.orEmpty().isNotEmpty() || draft.removedImageNames.isNotEmpty()) {
                    local.update { it.copy(confirmDiscard = true) }
                } else super.onAction(BaseAction.OnNavigateTo(null))
            }
            TaskDetailAction.KeepEditing -> local.update { it.copy(confirmDiscard = false) }
            TaskDetailAction.Discard -> if (!local.value.isSaving) {
                local.update { it.copy(confirmDiscard = false) }
                super.onAction(BaseAction.OnNavigateTo(null))
            }
            is TaskDetailAction.OnImagesSelected -> if (!local.value.isSaving) {
                try { local.update { it.copy(selectedImages = com.sepideh.lilo.core.presentation.images.appendImageSelection(it.selectedImages, action.sources, it.task.imageNames.count { name -> name !in it.removedImageNames })) } }
                catch (_: IllegalArgumentException) { local.update { it.copy(hasError = true) } }
            }
            is TaskDetailAction.OnRemoveImage -> if (!local.value.isSaving) local.update {
                if (action.image.stored) it.copy(removedImageNames = it.removedImageNames + action.image.location)
                else it.copy(selectedImages = it.selectedImages.orEmpty().filterNot { source -> source.location == action.image.location })
            }
            TaskDetailAction.OnClearImages -> if (!local.value.isSaving) local.update { it.copy(selectedImages = emptyList(), removedImageNames = it.task.imageNames.toSet()) }
            TaskDetailAction.OnImagePickerFailure -> local.update { it.copy(hasError = true) }
            is TaskDetailAction.OnTitleChanged -> local.update { it.copy(task = it.task.copy(title = action.title), titleError = it.titleError.copy(isSuccessful = true, messageId = null)) }
            is TaskDetailAction.OnDescriptionChanged -> local.update { it.copy(task = it.task.copy(description = action.description)) }
            TaskDetailAction.OnGroupIcon -> local.update { it.copy(groupDialogOpen = true, draftGroupId = it.task.groupId.takeIf { id -> id != 0L }) }
            TaskDetailAction.OnDismissGroupDialog -> closeGroups()
            is TaskDetailAction.OnGroupSelected -> local.update { it.copy(draftGroupId = action.group.id) }
            is TaskDetailAction.OnGroupDraftSelected -> local.update { it.copy(draftGroupId = action.id) }
            TaskDetailAction.OnConfirmGroup -> local.update { it.copy(task = it.task.copy(groupId = it.draftGroupId ?: 0), groupDialogOpen = false) }
            is TaskDetailAction.OnPriorityIdSelected -> {
                val priority = Priority.getById(action.id)
                local.update { it.copy(selectedPriority = priority, task = it.task.copy(priority = priority.id),) }
            }
            is TaskDetailAction.OnPrioritySelected -> {
                val priority = Priority.getByTitle(action.title)
                local.update { it.copy(selectedPriority = priority, task = it.task.copy(priority = priority.id),) }
            }
            TaskDetailAction.OnDateReminderIcon -> local.update { it.copy(reminderEditorOpen = true) }
            TaskDetailAction.OnDismissReminder -> local.update { it.copy(reminderEditorOpen = false) }
            is TaskDetailAction.OnReminderConfirmed -> local.update {
                it.copy(task = it.task.copy(reminderAt = action.at, repeatRule = action.repeat, reminderTimeZoneId = action.zoneId,
                    monthlyAnchor = action.monthlyAnchor.takeIf { action.repeat == RepeatRule.MONTHLY },
                    reminderSoundType = action.reminderSoundType),
                    reminderEditorOpen = false, reminderExpired = false)
            }
            TaskDetailAction.OnClearReminder -> local.update {
                it.copy(task = it.task.copy(reminderAt = null, repeatRule = RepeatRule.NONE, reminderTimeZoneId = null, monthlyAnchor = null,
                    reminderSoundType = ReminderSoundType.SHORT), reminderExpired = false)
            }
            is TaskDetailAction.OnAddTaskButton -> save()
            TaskDetailAction.OnAskSaveWithoutReminder -> local.update {
                it.copy(missingPermission = null, awaitingPermissionReturn = false, confirmSaveWithoutReminder = true)
            }
            TaskDetailAction.OnSaveWithoutReminder -> {
                local.update { it.copy(task = it.task.copy(reminderAt = null, repeatRule = RepeatRule.NONE, reminderTimeZoneId = null, monthlyAnchor = null,
                    reminderSoundType = ReminderSoundType.SHORT),
                    reminderExpired = false, missingPermission = null, awaitingPermissionReturn = false, confirmSaveWithoutReminder = false) }
                save()
            }
            is TaskDetailAction.OnGrantPermissionButton -> launchOperation {
                val permission = local.value.missingPermission ?: return@launchOperation
                local.update { it.copy(missingPermission = null, awaitingPermissionReturn = true) }
                permissions.request(permission)
                // iOS authorization can finish without another lifecycle resume.
                if (local.value.awaitingPermissionReturn) {
                    val missing = permissions.missingPermission()
                    if (missing != permission) resumePermissionSave()
                    else local.update { it.copy(missingPermission = missing) }
                }
            }
            TaskDetailAction.OnPermissionReturn -> if (local.value.awaitingPermissionReturn) resumePermissionSave()
            is TaskDetailAction.OnAddNewGroup -> addGroup(action.groupTitle)
            is TaskDetailAction.OnRenameGroup -> renameGroup(action.groupId, action.title)
            is TaskDetailAction.OnGetSelectedTaskInfo -> {
                if (loadedTaskId == action.taskId) return
                loadedTaskId = action.taskId
                local.update { it.copy(isLoading = true, loadFailed = false) }
                launchOperation {
                    val task = taskRepository.getTaskById(action.taskId) ?: error("Task not found")
                    original = task
                    local.update { it.copy(task = task, selectedPriority = Priority.getById(task.priority), isLoading = false, reminderExpired = false) }
                }
            }

            TaskDetailAction.OnCancelPermissionDialog -> local.update { it.copy(missingPermission = null, awaitingPermissionReturn = false, confirmSaveWithoutReminder = false) }
            TaskDetailAction.OnManageGroups -> local.update { it.copy(groupManagementOpen = true, duplicateGroupName = false) }
            TaskDetailAction.OnCloseManageGroups -> closeGroups()
            is TaskDetailAction.OnDeleteGroup -> deleteGroup(action.groupId)
        }
    }

    private fun closeGroups() {
        if (!local.value.isAddingGroup) local.update {
            it.copy(groupDialogOpen = false, groupManagementOpen = false, draftGroupId = null, duplicateGroupName = false)
        }
    }

    private fun deleteGroup(id: Long) {
        if (local.value.isAddingGroup || stateValue.value.groups.none { it.id == id && it.isDeletable }) return
        local.update { it.copy(isAddingGroup = true, hasError = false, duplicateGroupName = false) }
        launchOperation {
            taskGroupRepository.deleteGroup(id)
            if (original.groupId == id) original = original.copy(groupId = 0)
            local.update { it.copy(isAddingGroup = false,
                task = if (it.task.groupId == id) it.task.copy(groupId = 0) else it.task,
                draftGroupId = it.draftGroupId.takeUnless { groupId -> groupId == id },
            ) }
        }
    }

    private fun addGroup(title: String) {
        if (title.isBlank() || local.value.isAddingGroup) return
        local.update { it.copy(isAddingGroup = true, hasError = false, duplicateGroupName = false) }
        launchOperation {
            val normalized = title.trim()
            val id = taskGroupRepository.addGroup(taskGroupFactory.create(normalized))
            local.update { it.copy(task = it.task.copy(groupId = id), draftGroupId = id,
                groupDialogOpen = false, groupManagementOpen = false,
                isAddingGroup = false, groupAddedVersion = it.groupAddedVersion + 1) }
        }
    }

    private fun renameGroup(id: Long, title: String) {
        val normalized = title.trim()
        if (normalized.isEmpty() || local.value.isAddingGroup) return
        if (stateValue.value.groups.none { it.id == id && it.isEditable }) return
        local.update { it.copy(isAddingGroup = true, hasError = false, duplicateGroupName = false) }
        launchOperation {
            val existing = taskGroupRepository.getGroupById(id) ?: error("Group not found")
            if (existing.isDefault) {
                local.update { it.copy(isAddingGroup = false) }
                return@launchOperation
            }
            val renamed = when (languageProvider.currentLanguage) {
                AppLanguage.FA -> existing.copy(titleFa = normalized)
                AppLanguage.EN -> existing.copy(titleEn = normalized)
            }
            taskGroupRepository.addGroup(renamed)
            local.update { it.copy(isAddingGroup = false, groupAddedVersion = it.groupAddedVersion + 1) }
        }
    }

    private fun save() {
        if (local.value.isSaving || local.value.isLoading || local.value.loadFailed) return
        if (local.value.task.title.isBlank()) {
            local.update { it.copy(titleError = it.titleError.copy(isSuccessful = false, messageId = Res.string.error_empty_field_label)) }
            return
        }
        local.update { it.copy(isSaving = true, hasError = false, duplicateGroupName = false) }
        launchOperation {
            val state = local.value
            val missing = permissions.missingPermission()
            val nextReminderAt = mutations.nextReminderAtForSave(state.task, original)
            val allowed = missing == null
            if (nextReminderAt != null && missing != null) {
                local.update { it.copy(isSaving = false, missingPermission = missing) }
                return@launchOperation
            }
            val task = state.task.copy(
                imageNames = state.task.imageNames.filterNot { it in state.removedImageNames },
                groupId = state.task.groupId.takeIf { id -> taskGroupRepository.getGroupById(id) != null } ?: 0,
            )
            val result = mutations.save(task, scheduleReminder = allowed, selectedImages = state.selectedImages)
            original = task.copy(id = result.id, imageNames = result.imageNames)
            local.update { it.copy(task = original,
                selectedImages = null, removedImageNames = emptySet(), isSaving = false,
                missingPermission = null, hasError = result.reminderFailed) }
            if (!result.reminderFailed) onAction(BaseAction.OnNavigateTo(null))
        }
    }

    private fun resumePermissionSave() {
        local.update { it.copy(awaitingPermissionReturn = false) }
        save()
    }

    private fun launchOperation(block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() } catch (e: CancellationException) { throw e }
            catch (_: ExpiredReminderException) {
                local.update { it.copy(reminderExpired = true, isSaving = false, missingPermission = null, awaitingPermissionReturn = false) }
            }
            catch (_: DuplicateNameException) { local.update { it.copy(duplicateGroupName = true, isAddingGroup = false) } }
            catch (_: Exception) { local.update { it.copy(hasError = true, loadFailed = it.loadFailed || it.isLoading, isSaving = false, isLoading = false, isAddingGroup = false, awaitingPermissionReturn = false) } }
        }
    }
    override fun onResetState() = Unit
}
