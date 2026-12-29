package com.lectures.features.tasks

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lectures.core.alarm.TaskAlarmScheduler
import com.lectures.features.timetable.data.TimetableRepository
import com.lectures.features.timetable.domain.Assignment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TasksUiState(
    val isLoading: Boolean = true,
    val assignments: List<Assignment> = emptyList(),
    val searchQuery: String = "",
    val selectedFilter: String = "All", // "All", "Pending", "Completed"
    val messageSnackbar: String? = null
)

class TasksViewModel(
    private val repository: TimetableRepository,
    private val alarmScheduler: TaskAlarmScheduler? = null
) : ViewModel() {

    private val _uiState = MutableStateFlow(TasksUiState(isLoading = true))
    val uiState: StateFlow<TasksUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            repository.getAssignments().collect { list ->
                _uiState.update {
                    it.copy(
                        assignments = list,
                        isLoading = false
                    )
                }
            }
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun setFilter(filter: String) {
        _uiState.update { it.copy(selectedFilter = filter) }
    }

    fun clearMessage() {
        _uiState.update { it.copy(messageSnackbar = null) }
    }

    fun toggleComplete(task: Assignment) {
        val newCompleted = !task.completed
        val previousTasks = _uiState.value.assignments
        // Instant optimistic in-memory update for 0ms UI response
        _uiState.update { state ->
            state.copy(
                assignments = state.assignments.map {
                    if (it.id == task.id) it.copy(completed = newCompleted) else it
                }
            )
        }

        viewModelScope.launch {
            try {
                repository.updateAssignmentCompletion(task.id, newCompleted)
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) throw e
                _uiState.update {
                    it.copy(
                        assignments = previousTasks,
                        messageSnackbar = "Could not update task. Please try again."
                    )
                }
                return@launch
            }
            if (newCompleted) {
                alarmScheduler?.cancelTaskReminder(task.id)
                _uiState.update { it.copy(messageSnackbar = "Task completed • Reminder removed") }
            } else if (task.reminderMinutes != null) {
                if (repository.etagStore.isNotificationsEnabled()) {
                    val scheduled = alarmScheduler?.scheduleTaskReminder(task.copy(completed = false)) == true
                    _uiState.update {
                        it.copy(
                            messageSnackbar = if (scheduled) {
                                "Task reactivated • Reminder restored"
                            } else {
                                "Task reactivated • Due time has already passed"
                            }
                        )
                    }
                } else {
                    _uiState.update { it.copy(messageSnackbar = "Task reactivated (Quiet Mode active — alert paused)") }
                }
            }
        }
    }

    fun deleteAssignment(id: Long) {
        viewModelScope.launch {
            alarmScheduler?.cancelTaskReminder(id)
            repository.deleteAssignment(id)
            _uiState.update { it.copy(messageSnackbar = "Task deleted • Alarm cancelled") }
        }
    }

    fun saveAssignment(
        title: String,
        courseCode: String,
        dueDate: String,
        priority: String,
        reminderMinutes: Int?,
        notes: String = ""
    ) {
        viewModelScope.launch {
            val task = Assignment(
                title = title,
                courseCode = courseCode,
                dueDate = dueDate,
                reminderMinutes = reminderMinutes,
                priority = priority,
                notes = notes,
                completed = false
            )
            val generatedId = repository.saveAssignment(task)
            if (reminderMinutes != null && generatedId > 0) {
                if (!repository.etagStore.isNotificationsEnabled()) {
                    _uiState.update { it.copy(messageSnackbar = "Task saved (Quiet Mode active — alerts paused)") }
                } else {
                    val savedTask = task.copy(id = generatedId)
                    val scheduled = alarmScheduler?.scheduleTaskReminder(savedTask) == true
                    _uiState.update {
                        it.copy(
                            messageSnackbar = if (scheduled) "Task saved • Alarm reminder scheduled" else "Task saved"
                        )
                    }
                }
            } else {
                _uiState.update { it.copy(messageSnackbar = "Task saved") }
            }
        }
    }

    fun updateAssignment(task: Assignment) {
        viewModelScope.launch {
            repository.saveAssignment(task)
            alarmScheduler?.cancelTaskReminder(task.id)
            if (task.reminderMinutes != null && !task.completed) {
                if (!repository.etagStore.isNotificationsEnabled()) {
                    _uiState.update { it.copy(messageSnackbar = "Task updated (Quiet Mode active — alerts paused)") }
                } else {
                    val scheduled = alarmScheduler?.scheduleTaskReminder(task) == true
                    _uiState.update {
                        it.copy(
                            messageSnackbar = if (scheduled) "Task updated • Alarm rescheduled" else "Task updated"
                        )
                    }
                }
            } else {
                _uiState.update { it.copy(messageSnackbar = "Task updated") }
            }
        }
    }

    fun triggerTestReminder(task: Assignment, delaySeconds: Int = 3) {
        alarmScheduler?.scheduleTestReminder(task, delaySeconds)
        _uiState.update {
            it.copy(
                messageSnackbar = "Test reminder scheduled for ${delaySeconds}s from now!"
            )
        }
    }

    companion object {
        fun provideFactory(
            repository: TimetableRepository,
            alarmScheduler: TaskAlarmScheduler? = null
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    require(modelClass.isAssignableFrom(TasksViewModel::class.java)) {
                        "Unknown ViewModel class: ${modelClass.name}"
                    }
                    return TasksViewModel(repository, alarmScheduler) as T
                }
            }
    }
}
