package com.lectures.features.calendar

import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.lectures.core.alarm.AlarmScheduler
import com.lectures.core.alarm.TaskAlarmScheduler
import com.lectures.core.alarm.TaskDateTimeParser
import com.lectures.core.util.TimeUtil
import com.lectures.features.timetable.data.TimetableRepository
import com.lectures.features.timetable.domain.Assignment
import com.lectures.features.timetable.domain.CustomEvent
import com.lectures.features.timetable.domain.LectureNote
import com.lectures.features.timetable.domain.TimetableEntry
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class CalendarTabMode {
    MONTH_PLANNER,
    SEMESTER_MILESTONES
}

enum class CalendarFilter(val label: String) {
    ALL("All"),
    LECTURES("Classes"),
    EVENTS("Events"),
    TASKS("Tasks"),
    ACTIVITIES("Personal")
}

@Immutable
data class DayWorkload(
    val totalLectureMinutes: Int = 0,
    val lectureCount: Int = 0,
    val deadlineCount: Int = 0,
    val activityCount: Int = 0,
    val primaryMilestone: AcademicMilestone? = null
) {
    val totalHoursText: String
        get() {
            val hours = totalLectureMinutes / 60
            val mins = totalLectureMinutes % 60
            return when {
                hours > 0 && mins > 0 -> "${hours}h ${mins}m"
                hours > 0 -> "${hours}h"
                mins > 0 -> "${mins}m"
                else -> "0h"
            }
        }
}

@Immutable
data class CalendarUiState(
    val isLoading: Boolean = true,
    val currentProgramme: String = "",
    val entries: List<TimetableEntry> = emptyList(),
    val assignments: List<Assignment> = emptyList(),
    val customEvents: List<CustomEvent> = emptyList(),
    val notes: Map<String, LectureNote> = emptyMap(),
    val selectedFilter: CalendarFilter = CalendarFilter.ALL,
    val activeTabMode: CalendarTabMode = CalendarTabMode.MONTH_PLANNER,
    val yearMonthText: String = "",
    val currentYear: Int = 2026,
    val currentMonth: Int = 0,
    val daysInMonth: Int = 30,
    val firstDayOfWeekOffset: Int = 0,
    val selectedDay: Int = 1,
    val selectedDayOfWeek: String = "Monday",
    val todayDay: Int? = null,
    val academicContext: DayAcademicContext = AcademicCalendarEngine.getAcademicContextForDate(2026, 0, 1),
    val monthAcademicContexts: Map<Int, DayAcademicContext> = emptyMap(),
    val milestones: List<AcademicMilestone> = AcademicCalendarEngine.getMilestonesForAcademicYear()
)

class CalendarViewModel(
    private val repository: TimetableRepository,
    private val classAlarmScheduler: AlarmScheduler? = null,
    private val taskAlarmScheduler: TaskAlarmScheduler? = null
) : ViewModel() {

    private val _userMessage = MutableStateFlow<String?>(null)
    val userMessage = _userMessage.asStateFlow()

    fun clearUserMessage() {
        _userMessage.value = null
    }

    private val calendar = Calendar.getInstance()

    private val initialProg = repository.getInitialProgramme() ?: ""
    private val _uiState = MutableStateFlow(
        CalendarUiState(
            currentProgramme = initialProg,
            isLoading = true
        )
    )
    val uiState: StateFlow<CalendarUiState> = _uiState.asStateFlow()

    private var scheduleJob: Job? = null

    init {
        // Initialize calendar state to current day
        val initialDay = calendar.get(Calendar.DAY_OF_MONTH)
        recalculateMonth(selectedDay = initialDay)

        // Observe saved programme and load data
        viewModelScope.launch {
            repository.programmePref.collect { pref ->
                val prog = pref?.trim()?.ifEmpty { null }
                val current = _uiState.value.currentProgramme
                if (prog != null && prog != current) {
                    _uiState.update { it.copy(currentProgramme = prog) }
                    loadSchedule(prog)
                } else if (prog != null && _uiState.value.entries.isEmpty() && scheduleJob == null) {
                    loadSchedule(prog)
                }
            }
        }

        // Observe assignments
        viewModelScope.launch {
            repository.getAssignments().collect { list ->
                _uiState.update { it.copy(assignments = list) }
            }
        }

        // Observe custom activities / events
        viewModelScope.launch {
            repository.getCustomEvents().collect { events ->
                _uiState.update { it.copy(customEvents = events) }
            }
        }

        // Observe lecture notes and class alarms scoped to active schedule entries
        viewModelScope.launch {
            val activeKeysFlow = _uiState
                .map { it.entries }
                .distinctUntilChanged { a, b -> a === b }
                .map { entries -> entries.mapTo(HashSet()) { it.naturalKey } }
                .distinctUntilChanged()
            combine(activeKeysFlow, repository.getAllNotes()) { activeKeys, notesList ->
                if (activeKeys.isEmpty()) {
                    emptyMap()
                } else {
                    notesList
                        .filter { !it.isDeleted && it.naturalKey in activeKeys }
                        .associateBy { it.naturalKey }
                }
            }
                .distinctUntilChanged { oldMap, newMap ->
                    oldMap.size == newMap.size && oldMap.all { (key, oldNote) ->
                        val newNote = newMap[key] ?: return@all false
                        oldNote.content == newNote.content &&
                            oldNote.alarmMinutes == newNote.alarmMinutes &&
                            oldNote.colourTag == newNote.colourTag &&
                            oldNote.title == newNote.title &&
                            oldNote.tag == newNote.tag &&
                            oldNote.attachedClass == newNote.attachedClass
                    }
                }
                .collect { relevantNotes ->
                    _uiState.update { it.copy(notes = relevantNotes) }
                }
        }

        // Refresh academic contexts and milestones whenever remote calendar updates apply
        viewModelScope.launch {
            AcademicCalendarEngine.configVersion.drop(1).collect {
                recalculateMonth(selectedDay = _uiState.value.selectedDay)
            }
        }
    }

    fun setTabMode(mode: CalendarTabMode) {
        _uiState.update { it.copy(activeTabMode = mode) }
    }

    fun addCustomEvent(event: CustomEvent) {
        viewModelScope.launch {
            val savedId = repository.saveCustomEvent(event)
            val resolvedId = if (event.id > 0L) event.id else savedId
            val savedEvent = event.copy(id = resolvedId)
            val alarmMins = savedEvent.alarmMinutes
            if (alarmMins != null && resolvedId > 0L) {
                if (repository.etagStore.isNotificationsEnabled()) {
                    val ok = classAlarmScheduler?.scheduleCustomEventAlarm(savedEvent) ?: false
                    _userMessage.value = if (ok) {
                        "Activity saved • Reminder set (${alarmMins}m before)"
                    } else {
                        "Activity saved"
                    }
                } else {
                    classAlarmScheduler?.cancelCustomEventAlarm(resolvedId)
                    _userMessage.value = "Activity saved (Quiet Mode active — reminder paused)"
                }
            } else if (resolvedId > 0L) {
                classAlarmScheduler?.cancelCustomEventAlarm(resolvedId)
                _userMessage.value = if (event.id > 0L) "Activity updated" else "Activity added"
            }
        }
    }

    fun deleteCustomEvent(id: Long) {
        viewModelScope.launch {
            classAlarmScheduler?.cancelCustomEventAlarm(id)
            repository.deleteCustomEvent(id)
            _userMessage.value = "Activity removed"
        }
    }

    fun setFilter(filter: CalendarFilter) {
        _uiState.update { it.copy(selectedFilter = filter) }
    }

    private fun loadSchedule(programme: String) {
        scheduleJob?.cancel()
        scheduleJob = viewModelScope.launch {
            repository.getLocalSchedule(programme).collect { entriesList ->
                _uiState.update {
                    it.copy(
                        entries = entriesList,
                        isLoading = false
                    )
                }
            }
        }
    }

    private fun recalculateMonth(selectedDay: Int = 1) {
        val daysInMonth = calendar.getActualMaximum(Calendar.DAY_OF_MONTH)
        val validSelectedDay = selectedDay.coerceIn(1, daysInMonth)

        val temp = calendar.clone() as Calendar
        temp.set(Calendar.DAY_OF_MONTH, 1)
        val dow = temp.get(Calendar.DAY_OF_WEEK) // 1=Sunday, 2=Monday...
        val firstDayOfWeekOffset = (dow + 5) % 7 // Monday = 0, Sunday = 6

        val monthFormat = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
        val yearMonthText = monthFormat.format(calendar.time)
        val currentYear = calendar.get(Calendar.YEAR)
        val currentMonth = calendar.get(Calendar.MONTH)

        temp.set(Calendar.DAY_OF_MONTH, validSelectedDay)
        val dayOfWeekFormat = SimpleDateFormat("EEEE", Locale.US)
        val selectedDayOfWeek = dayOfWeekFormat.format(temp.time)

        // Determine if viewed month contains today
        val realNow = Calendar.getInstance()
        val todayDay = if (realNow.get(Calendar.YEAR) == currentYear && realNow.get(Calendar.MONTH) == currentMonth) {
            realNow.get(Calendar.DAY_OF_MONTH)
        } else {
            null
        }

        // Precompute day academic context for all days in the month once (zero UI-thread allocations)
        val monthContexts = HashMap<Int, DayAcademicContext>(daysInMonth)
        for (d in 1..daysInMonth) {
            monthContexts[d] = AcademicCalendarEngine.getAcademicContextForDate(currentYear, currentMonth, d)
        }

        val academicContext = monthContexts[validSelectedDay] ?: AcademicCalendarEngine.getAcademicContextForDate(
            currentYear,
            currentMonth,
            validSelectedDay
        )

        _uiState.update {
            it.copy(
                yearMonthText = yearMonthText,
                currentYear = currentYear,
                currentMonth = currentMonth,
                daysInMonth = daysInMonth,
                firstDayOfWeekOffset = firstDayOfWeekOffset,
                selectedDay = validSelectedDay,
                selectedDayOfWeek = selectedDayOfWeek,
                todayDay = todayDay,
                academicContext = academicContext,
                monthAcademicContexts = monthContexts,
                milestones = AcademicCalendarEngine.getMilestonesForAcademicYear()
            )
        }
    }

    fun isTaskDueOnDay(assignment: Assignment, day: Int): Boolean {
        val dueMillis = TaskDateTimeParser.calculateDueMillis(assignment.dueDate)
        if (dueMillis != null) {
            val dueCal = Calendar.getInstance().apply { timeInMillis = dueMillis }
            return dueCal.get(Calendar.YEAR) == _uiState.value.currentYear &&
                    dueCal.get(Calendar.MONTH) == _uiState.value.currentMonth &&
                    dueCal.get(Calendar.DAY_OF_MONTH) == day
        }
        return false
    }

    fun getDayWorkload(
        day: Int,
        dayOfWeek: String,
        dayLectures: List<TimetableEntry>,
        activities: List<CustomEvent>,
        assignments: List<Assignment>
    ): DayWorkload {
        val academic = _uiState.value.monthAcademicContexts[day] ?: AcademicCalendarEngine.getAcademicContextForDate(
            _uiState.value.currentYear,
            _uiState.value.currentMonth,
            day
        )

        val totalMins = dayLectures.sumOf { entry ->
            val start = TimeUtil.toMinutes(entry.startTime)
            val end = TimeUtil.toMinutes(entry.endTime)
            if (end > start) end - start else 60
        }

        val dayActivities = activities.filter { it.dayOfWeek.equals(dayOfWeek, ignoreCase = true) }
        val dueTasks = assignments.filter { !it.completed && isTaskDueOnDay(it, day) }

        return DayWorkload(
            totalLectureMinutes = totalMins,
            lectureCount = dayLectures.size,
            deadlineCount = dueTasks.size,
            activityCount = dayActivities.size,
            primaryMilestone = academic.primaryMilestone
        )
    }

    fun toggleTaskComplete(task: Assignment) {
        viewModelScope.launch {
            val updated = task.copy(completed = !task.completed)
            repository.saveAssignment(updated)
            if (updated.completed) {
                taskAlarmScheduler?.cancelTaskReminder(task.id)
                _userMessage.value = "Task completed • Alarm cancelled"
            } else if (task.reminderMinutes != null) {
                if (repository.etagStore.isNotificationsEnabled()) {
                    taskAlarmScheduler?.scheduleTaskReminder(updated)
                    _userMessage.value = "Task reactivated • Alarm restored"
                } else {
                    _userMessage.value = "Task reactivated (Quiet Mode active — alert paused)"
                }
            }
        }
    }

    fun deleteTask(task: Assignment) {
        viewModelScope.launch {
            taskAlarmScheduler?.cancelTaskReminder(task.id)
            repository.deleteAssignment(task.id)
            _userMessage.value = "Task deleted • Reminder cancelled"
        }
    }

    fun saveTask(task: Assignment) {
        viewModelScope.launch {
            val generatedId = repository.saveAssignment(task)
            if (task.reminderMinutes != null && generatedId > 0) {
                if (repository.etagStore.isNotificationsEnabled()) {
                    taskAlarmScheduler?.scheduleTaskReminder(task.copy(id = generatedId))
                    _userMessage.value = "Task saved • Reminder scheduled"
                } else {
                    _userMessage.value = "Task saved (Quiet Mode active — alerts paused)"
                }
            } else {
                _userMessage.value = "Task saved"
            }
        }
    }

    fun previousMonth() {
        // Anchor to day 1 before adding/subtracting months to eliminate day-31 drift
        calendar.set(Calendar.DAY_OF_MONTH, 1)
        calendar.add(Calendar.MONTH, -1)
        recalculateMonth(selectedDay = 1)
    }

    fun nextMonth() {
        // Anchor to day 1 before adding/subtracting months to eliminate day-31 drift
        calendar.set(Calendar.DAY_OF_MONTH, 1)
        calendar.add(Calendar.MONTH, 1)
        recalculateMonth(selectedDay = 1)
    }

    /**
     * Navigates directly to an exact target date (year, month, day), ensuring
     * full synchronization across month boundaries when jumping from milestones.
     */
    fun navigateToDate(year: Int, month: Int, day: Int) {
        calendar.set(Calendar.YEAR, year)
        calendar.set(Calendar.MONTH, month)
        calendar.set(Calendar.DAY_OF_MONTH, 1)
        val maxDays = calendar.getActualMaximum(Calendar.DAY_OF_MONTH)
        val validDay = day.coerceIn(1, maxDays)
        calendar.set(Calendar.DAY_OF_MONTH, validDay)
        recalculateMonth(selectedDay = validDay)
    }

    fun selectDay(day: Int) {
        val daysInMonth = _uiState.value.daysInMonth
        val validDay = day.coerceIn(1, daysInMonth)
        val temp = calendar.clone() as Calendar
        temp.set(Calendar.DAY_OF_MONTH, validDay)
        val dayOfWeekFormat = SimpleDateFormat("EEEE", Locale.US)
        val selectedDayOfWeek = dayOfWeekFormat.format(temp.time)

        val academicContext = _uiState.value.monthAcademicContexts[validDay] ?: AcademicCalendarEngine.getAcademicContextForDate(
            _uiState.value.currentYear,
            _uiState.value.currentMonth,
            validDay
        )

        _uiState.update {
            it.copy(
                selectedDay = validDay,
                selectedDayOfWeek = selectedDayOfWeek,
                academicContext = academicContext
            )
        }
    }

    fun previousDay() {
        if (_uiState.value.selectedDay > 1) {
            selectDay(_uiState.value.selectedDay - 1)
        } else {
            calendar.set(Calendar.DAY_OF_MONTH, 1)
            calendar.add(Calendar.MONTH, -1)
            val prevDays = calendar.getActualMaximum(Calendar.DAY_OF_MONTH)
            calendar.set(Calendar.DAY_OF_MONTH, prevDays)
            recalculateMonth(selectedDay = prevDays)
        }
    }

    fun nextDay() {
        if (_uiState.value.selectedDay < _uiState.value.daysInMonth) {
            selectDay(_uiState.value.selectedDay + 1)
        } else {
            calendar.set(Calendar.DAY_OF_MONTH, 1)
            calendar.add(Calendar.MONTH, 1)
            calendar.set(Calendar.DAY_OF_MONTH, 1)
            recalculateMonth(selectedDay = 1)
        }
    }

    fun getDayOfWeekNameForDay(day: Int): String {
        val temp = calendar.clone() as Calendar
        temp.set(Calendar.DAY_OF_MONTH, day.coerceIn(1, _uiState.value.daysInMonth))
        return SimpleDateFormat("EEEE", Locale.US).format(temp.time)
    }

    fun isToday(day: Int): Boolean {
        return _uiState.value.todayDay == day
    }

    fun selectToday() {
        val now = Calendar.getInstance()
        calendar.timeInMillis = now.timeInMillis
        recalculateMonth(selectedDay = now.get(Calendar.DAY_OF_MONTH))
    }

    fun refreshTodayIfNeeded() {
        val realNow = Calendar.getInstance()
        val expectedTodayDay = if (
            realNow.get(Calendar.YEAR) == _uiState.value.currentYear &&
            realNow.get(Calendar.MONTH) == _uiState.value.currentMonth
        ) {
            realNow.get(Calendar.DAY_OF_MONTH)
        } else {
            null
        }
        if (expectedTodayDay != _uiState.value.todayDay) {
            _uiState.update { it.copy(todayDay = expectedTodayDay) }
        }
    }

    fun saveNote(entry: TimetableEntry, noteText: String, reminderMinutes: Int?) {
        viewModelScope.launch {
            val hadAlertBefore = _uiState.value.notes[entry.naturalKey]?.alarmMinutes != null
            val isExplicitAlarm = reminderMinutes != null && repository.etagStore.isExplicitClassAlarm(entry.naturalKey)
            val wasExplicitAlarm = repository.etagStore.isExplicitClassAlarm(entry.naturalKey)
            if (reminderMinutes == null) {
                repository.etagStore.setExplicitClassAlarm(entry.naturalKey, false)
            }
            repository.saveQuickClassNote(entry.naturalKey, noteText, reminderMinutes)
            val kind = if (isExplicitAlarm) "Alarm" else "Reminder"
            if (reminderMinutes != null) {
                if (!repository.etagStore.isNotificationsEnabled()) {
                    classAlarmScheduler?.cancelClassAlarm(entry.naturalKey)
                    _userMessage.value = "Note saved (Quiet Mode active — ${kind.lowercase()} paused)"
                } else {
                    val ok = classAlarmScheduler?.scheduleClassAlarm(
                        entry = entry,
                        minutesBefore = reminderMinutes,
                        isAlarm = isExplicitAlarm
                    ) ?: true
                    val academicContext = com.lectures.features.calendar.AcademicCalendarEngine.getCurrentAcademicContext()
                    _userMessage.value = when {
                        !ok -> "$kind saved for ${entry.courseCode} (awaiting next semester calendar)"
                        academicContext.isLecturesPaused -> "$kind queued for ${entry.courseCode} (${reminderMinutes}m before, resumes ${academicContext.phase.resumePhrase})"
                        else -> "$kind scheduled for ${entry.courseCode} (${reminderMinutes}m before)"
                    }
                }
            } else {
                classAlarmScheduler?.cancelClassAlarm(entry.naturalKey)
                val previousKind = if (wasExplicitAlarm) "Alarm" else "Reminder"
                _userMessage.value = when {
                    hadAlertBefore -> "$previousKind turned off for ${entry.courseCode}"
                    noteText.isNotBlank() -> "Note saved for ${entry.courseCode}"
                    else -> "Updated ${entry.courseCode}"
                }
            }
        }
    }

    companion object {
        fun provideFactory(
            repository: TimetableRepository,
            classAlarmScheduler: AlarmScheduler? = null,
            taskAlarmScheduler: TaskAlarmScheduler? = null
        ): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return CalendarViewModel(repository, classAlarmScheduler, taskAlarmScheduler) as T
                }
            }
    }
}
