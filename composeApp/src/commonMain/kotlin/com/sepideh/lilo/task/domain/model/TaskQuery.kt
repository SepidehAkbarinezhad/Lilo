package com.sepideh.lilo.task.domain.model

import com.sepideh.lilo.core.domain.format.normalizedForTextComparison

enum class TaskSort { PRIORITY, REMINDER_DATE }

data class TaskQuery(
    val text: String = "",
    val groupId: Long? = null,
    val completed: Set<Boolean> = emptySet(),
    val priorities: Set<TaskPriority> = emptySet(),
    val sort: TaskSort = TaskSort.PRIORITY,
)

/** An empty selection means no restriction, including after Reset. */
fun List<Task>.matching(query: TaskQuery): List<Task> {
    val text = query.text.trim().normalizedForTextComparison()
    val filtered = filter { task ->
        (query.groupId == null || task.groupId == query.groupId) &&
            (query.completed.isEmpty() || task.done in query.completed) &&
            (query.priorities.isEmpty() || TaskPriority.fromId(task.priority) in query.priorities) &&
            (text.isEmpty() || task.title.normalizedForTextComparison().contains(text, ignoreCase = true) ||
                task.description.normalizedForTextComparison().contains(text, ignoreCase = true))
    }
    return when (query.sort) {
        TaskSort.PRIORITY -> filtered.sortedWith(compareBy<Task> { TaskPriority.fromId(it.priority).rank }.thenByDescending { it.createdAt }.thenBy { it.id })
        TaskSort.REMINDER_DATE -> filtered.sortedWith(compareBy<Task> { it.reminderAt ?: Long.MAX_VALUE }.thenBy { it.id })
    }
}
