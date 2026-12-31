package com.lectures.features.calendar

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.util.Calendar
import java.util.Locale
import java.util.concurrent.TimeUnit

enum class AcademicPhase(
    val displayName: String,
    val badgeLabel: String,
    val pausePhrase: String,
    val resumePhrase: String
) {
    ORIENTATION("Orientation & Registration", "Orientation", "during orientation", "after orientation"),
    TEACHING("Teaching & Instruction", "Teaching", "between classes", "when classes resume"),
    MID_SEM_TESTS("Mid-Semester Assessments", "Mid-Sem Tests", "during mid-sem tests", "after mid-sem tests"),
    REVISION("Revision & Reading Week", "Revision", "during revision week", "after revision week"),
    EXAMINATIONS("Final University Examinations", "Exams", "during exams", "after exams"),
    RECESS("Semester Recess & Break", "On Break", "during the break", "after the break")
}

enum class ExamScheduleStatus {
    NOT_PUBLISHED,
    DRAFT,
    FINAL
}

data class SemesterPeriod(
    val number: Int,
    val label: String,
    val startYmd: Int,
    val teachingStartYmd: Int,
    val endYmd: Int,
    val examStartYmd: Int? = null,
    val examEndYmd: Int? = null,
    val examStatus: ExamScheduleStatus = ExamScheduleStatus.NOT_PUBLISHED,
    val examVersionLabel: String = ""
)

enum class MilestoneCategory(val badgeLabel: String) {
    ACADEMIC("Academic"),
    HOLIDAY("Holiday"),
    BREAK("On Break"),
    DEADLINE("Deadline"),
    CEREMONY("Ceremony"),
    ASSESSMENT("Assessment")
}

enum class MilestoneStatus(val badgeLabel: String) {
    CONFIRMED("Confirmed"),
    TENTATIVE("Tentative"),
    PROVISIONAL("Provisional")
}

data class AcademicMilestone(
    val id: String,
    val title: String,
    val description: String,
    val dateDisplay: String,
    val startYear: Int,
    val startMonth: Int, // 0-based: 0=Jan, 7=Aug, etc.
    val startDay: Int,
    val endYear: Int,
    val endMonth: Int,
    val endDay: Int,
    val phase: AcademicPhase,
    val isHoliday: Boolean = false,
    val category: MilestoneCategory = when {
        isHoliday -> MilestoneCategory.HOLIDAY
        phase == AcademicPhase.RECESS -> MilestoneCategory.BREAK
        phase == AcademicPhase.MID_SEM_TESTS || phase == AcademicPhase.EXAMINATIONS -> MilestoneCategory.ASSESSMENT
        else -> MilestoneCategory.ACADEMIC
    },
    val status: MilestoneStatus = MilestoneStatus.CONFIRMED,
    val sourceRef: String? = null
) {
    val displayBadgeLabel: String
        get() = when (category) {
            MilestoneCategory.HOLIDAY,
            MilestoneCategory.BREAK,
            MilestoneCategory.DEADLINE,
            MilestoneCategory.CEREMONY -> category.badgeLabel
            MilestoneCategory.ACADEMIC,
            MilestoneCategory.ASSESSMENT -> phase.badgeLabel
        }

    // Zero-allocation YYYYMMDD integers for instant range comparisons
    val startYmd: Int = startYear * 10000 + (startMonth + 1) * 100 + startDay
    val endYmd: Int = endYear * 10000 + (endMonth + 1) * 100 + endDay

    fun contains(year: Int, month: Int, day: Int): Boolean {
        val ymd = year * 10000 + (month + 1) * 100 + day
        return ymd in startYmd..endYmd
    }

    fun isLiveNow(now: Calendar = Calendar.getInstance()): Boolean {
        val nowYmd = now.get(Calendar.YEAR) * 10000 + (now.get(Calendar.MONTH) + 1) * 100 + now.get(Calendar.DAY_OF_MONTH)
        return nowYmd in startYmd..endYmd
    }
}

data class AcademicCountdown(
    val badge: String,
    val title: String,
    val subtitle: String,
    val targetDateLabel: String,
    val daysRemaining: Int,
    val phase: AcademicPhase,
    val memoRef: String? = null,
    val daysLabel: String? = null
)

data class DayAcademicContext(
    val semesterNumber: Int,
    val semesterLabel: String,
    val weekNumber: Int?,
    val weekLabel: String,
    val phase: AcademicPhase,
    val primaryMilestone: AcademicMilestone? = null,
    val isInstructionalDay: Boolean,
    val academicYear: String = AcademicCalendarEngine.DEFAULT_ACADEMIC_YEAR,
    val memoRef: String? = null,
    val examStatus: ExamScheduleStatus = ExamScheduleStatus.NOT_PUBLISHED,
    val countdown: AcademicCountdown? = null
) {
    val isLecturesPaused: Boolean
        get() = !isInstructionalDay

    val shortHeaderLabel: String
        get() = when (phase) {
            AcademicPhase.RECESS -> "Academic Recess"
            AcademicPhase.EXAMINATIONS -> "Exams • Sem $semesterNumber"
            AcademicPhase.REVISION -> "Revision • Sem $semesterNumber"
            AcademicPhase.ORIENTATION -> "Orientation • Sem $semesterNumber"
            AcademicPhase.TEACHING, AcademicPhase.MID_SEM_TESTS ->
                if (weekNumber != null) "Week $weekNumber • Sem $semesterNumber" else "Sem $semesterNumber"
        }

    val compactWeekLabel: String
        get() = when (phase) {
            AcademicPhase.RECESS -> "Recess"
            AcademicPhase.EXAMINATIONS -> "Exams"
            AcademicPhase.REVISION -> "Revision"
            AcademicPhase.ORIENTATION -> "Orientation"
            AcademicPhase.TEACHING, AcademicPhase.MID_SEM_TESTS ->
                if (weekNumber != null) "Week $weekNumber" else "Active"
        }
}

data class AcademicCalendarConfig(
    val academicYear: String,
    val memoRef: String?,
    val source: String,
    val lastUpdated: Long,
    val semesters: List<SemesterPeriod>,
    val milestones: List<AcademicMilestone>
)

object AcademicCalendarEngine {

    private const val TAG = "AcademicCalendarEngine"
    const val ASSET_FILE_NAME = "academic_calendar.json"
    const val DEFAULT_ACADEMIC_YEAR = "2026/2027"
    const val DEFAULT_SEMESTER = "Semester 1"
    private const val PREFS_CALENDAR = "mustime_academic_calendar"
    private const val KEY_CACHED_CALENDAR_JSON = "cached_calendar_json"

    private val DEFAULT_SEMESTERS = listOf(
        SemesterPeriod(
            number = 1,
            label = "Semester 1",
            startYmd = 20260810,
            teachingStartYmd = 20260817,
            endYmd = 20261212,
            examStartYmd = 20261127,
            examEndYmd = 20261212,
            examStatus = ExamScheduleStatus.FINAL,
            examVersionLabel = "MUST-2026/2027 End of Semester I Examinations Timetable"
        ),
        SemesterPeriod(
            number = 2,
            label = "Semester 2",
            startYmd = 20270123,
            teachingStartYmd = 20270125,
            endYmd = 20270528,
            examStartYmd = 20270517,
            examEndYmd = 20270528,
            examStatus = ExamScheduleStatus.NOT_PUBLISHED,
            examVersionLabel = "Semester 2 Examinations (Pending)"
        )
    )

    // Defaults matching app/src/main/assets/academic_calendar.json (Ref: MUST 5/13 & published 2026/2027 calendar)
    private val DEFAULT_MILESTONES = listOf(
        AcademicMilestone(
            id = "sem1_orient",
            title = "Orientation & Registration",
            description = "First-year reporting and registration (Aug 10 – Aug 14); continuing students report Aug 15. Extended first-year orientation continues through Aug 28.",
            dateDisplay = "Aug 10 – Aug 16, 2026",
            startYear = 2026, startMonth = Calendar.AUGUST, startDay = 10,
            endYear = 2026, endMonth = Calendar.AUGUST, endDay = 16,
            phase = AcademicPhase.ORIENTATION,
            category = MilestoneCategory.ACADEMIC,
            status = MilestoneStatus.CONFIRMED,
            sourceRef = "MUST Academic Registrar 2026/2027"
        ),
        AcademicMilestone(
            id = "sem1_commence",
            title = "Semester 1 Lectures Commence",
            description = "Official commencement of Semester I teaching and lab sessions across all departments.",
            dateDisplay = "Aug 17, 2026",
            startYear = 2026, startMonth = Calendar.AUGUST, startDay = 17,
            endYear = 2026, endMonth = Calendar.AUGUST, endDay = 17,
            phase = AcademicPhase.TEACHING,
            category = MilestoneCategory.ACADEMIC,
            status = MilestoneStatus.CONFIRMED,
            sourceRef = "MUST Academic Registrar 2026/2027"
        ),
        AcademicMilestone(
            id = "sem1_add_drop",
            title = "Course Add / Drop Deadline",
            description = "Estimated deadline for students to adjust elective course modules with departmental approval (pending Registrar confirmation).",
            dateDisplay = "Sep 18, 2026",
            startYear = 2026, startMonth = Calendar.SEPTEMBER, startDay = 18,
            endYear = 2026, endMonth = Calendar.SEPTEMBER, endDay = 18,
            phase = AcademicPhase.TEACHING,
            category = MilestoneCategory.DEADLINE,
            status = MilestoneStatus.TENTATIVE
        ),
        AcademicMilestone(
            id = "independence_day",
            title = "Independence Day (Public Holiday)",
            description = "National Public Holiday. University lectures and administrative offices closed.",
            dateDisplay = "Oct 9, 2026",
            startYear = 2026, startMonth = Calendar.OCTOBER, startDay = 9,
            endYear = 2026, endMonth = Calendar.OCTOBER, endDay = 9,
            phase = AcademicPhase.RECESS,
            isHoliday = true,
            category = MilestoneCategory.HOLIDAY,
            status = MilestoneStatus.CONFIRMED,
            sourceRef = "Uganda Public Holidays Act"
        ),
        AcademicMilestone(
            id = "sem1_midsem",
            title = "Mid-Semester Continuous Assessment",
            description = "Estimated window for mid-term tests, practical assessments, and project progress reviews (pending faculty notice).",
            dateDisplay = "Oct 19 – Oct 23, 2026",
            startYear = 2026, startMonth = Calendar.OCTOBER, startDay = 19,
            endYear = 2026, endMonth = Calendar.OCTOBER, endDay = 23,
            phase = AcademicPhase.MID_SEM_TESTS,
            category = MilestoneCategory.ASSESSMENT,
            status = MilestoneStatus.TENTATIVE
        ),
        AcademicMilestone(
            id = "sem1_graduation",
            title = "33rd Graduation Ceremony",
            description = "Kihumuro Main Campus graduation ceremony (moved from Saturday, Oct 31 due to National Cleaning Day).",
            dateDisplay = "Oct 29, 2026",
            startYear = 2026, startMonth = Calendar.OCTOBER, startDay = 29,
            endYear = 2026, endMonth = Calendar.OCTOBER, endDay = 29,
            phase = AcademicPhase.TEACHING,
            category = MilestoneCategory.CEREMONY,
            status = MilestoneStatus.CONFIRMED,
            sourceRef = "MUST 33rd Graduation"
        ),
        AcademicMilestone(
            id = "sem1_exams",
            title = "Semester 1 Final Examinations",
            description = "End of Semester 1 university examinations period (per published Final Timetable).",
            dateDisplay = "Nov 27 – Dec 12, 2026",
            startYear = 2026, startMonth = Calendar.NOVEMBER, startDay = 27,
            endYear = 2026, endMonth = Calendar.DECEMBER, endDay = 12,
            phase = AcademicPhase.EXAMINATIONS,
            category = MilestoneCategory.ASSESSMENT,
            status = MilestoneStatus.CONFIRMED,
            sourceRef = "timetable.must.ac.ug"
        ),
        AcademicMilestone(
            id = "sem1_recess",
            title = "Semester 1 Break & Holidays",
            description = "End of First Semester (Ref: MUST 5/13). Semester II begins Saturday, 23rd January 2027.",
            dateDisplay = "Dec 13, 2026 – Jan 22, 2027",
            startYear = 2026, startMonth = Calendar.DECEMBER, startDay = 13,
            endYear = 2027, endMonth = Calendar.JANUARY, endDay = 22,
            phase = AcademicPhase.RECESS,
            isHoliday = false,
            category = MilestoneCategory.BREAK,
            status = MilestoneStatus.CONFIRMED,
            sourceRef = "MUST 5/13"
        ),
        AcademicMilestone(
            id = "sem2_commence",
            title = "Semester 2 Opens",
            description = "Official opening of Second Semester 2026/2027 (Ref: MUST 5/13). Regular lectures expected to begin Monday, Jan 25, 2027.",
            dateDisplay = "Jan 23, 2027",
            startYear = 2027, startMonth = Calendar.JANUARY, startDay = 23,
            endYear = 2027, endMonth = Calendar.JANUARY, endDay = 23,
            phase = AcademicPhase.ORIENTATION,
            category = MilestoneCategory.ACADEMIC,
            status = MilestoneStatus.CONFIRMED,
            sourceRef = "MUST 5/13"
        ),
        AcademicMilestone(
            id = "nrm_liberation_day",
            title = "NRM Liberation Day (Public Holiday)",
            description = "National Public Holiday. University lectures and administrative offices closed.",
            dateDisplay = "Jan 26, 2027",
            startYear = 2027, startMonth = Calendar.JANUARY, startDay = 26,
            endYear = 2027, endMonth = Calendar.JANUARY, endDay = 26,
            phase = AcademicPhase.RECESS,
            isHoliday = true,
            category = MilestoneCategory.HOLIDAY,
            status = MilestoneStatus.CONFIRMED,
            sourceRef = "Uganda Public Holidays Act"
        ),
        AcademicMilestone(
            id = "janani_luwum_day",
            title = "Archbishop Janani Luwum Day (Public Holiday)",
            description = "National Public Holiday. University lectures and administrative offices closed.",
            dateDisplay = "Feb 16, 2027",
            startYear = 2027, startMonth = Calendar.FEBRUARY, startDay = 16,
            endYear = 2027, endMonth = Calendar.FEBRUARY, endDay = 16,
            phase = AcademicPhase.RECESS,
            isHoliday = true,
            category = MilestoneCategory.HOLIDAY,
            status = MilestoneStatus.CONFIRMED,
            sourceRef = "Uganda Public Holidays Act"
        ),
        AcademicMilestone(
            id = "womens_day",
            title = "International Women's Day (Public Holiday)",
            description = "National Public Holiday. University lectures and administrative offices closed.",
            dateDisplay = "Mar 8, 2027",
            startYear = 2027, startMonth = Calendar.MARCH, startDay = 8,
            endYear = 2027, endMonth = Calendar.MARCH, endDay = 8,
            phase = AcademicPhase.RECESS,
            isHoliday = true,
            category = MilestoneCategory.HOLIDAY,
            status = MilestoneStatus.CONFIRMED,
            sourceRef = "Uganda Public Holidays Act"
        ),
        AcademicMilestone(
            id = "eid_al_fitr_2027",
            title = "Eid al-Fitr (Public Holiday)",
            description = "Estimated public holiday date; subject to official moon-sighting confirmation.",
            dateDisplay = "Mar 10, 2027",
            startYear = 2027, startMonth = Calendar.MARCH, startDay = 10,
            endYear = 2027, endMonth = Calendar.MARCH, endDay = 10,
            phase = AcademicPhase.RECESS,
            isHoliday = true,
            category = MilestoneCategory.HOLIDAY,
            status = MilestoneStatus.PROVISIONAL,
            sourceRef = "Uganda Public Holidays (Lunar Estimate)"
        ),
        AcademicMilestone(
            id = "sem2_midsem",
            title = "Semester 2 Mid-Semester Tests",
            description = "Continuous assessment tests and coursework submission checkpoint (tentative).",
            dateDisplay = "Mar 15 – Mar 19, 2027",
            startYear = 2027, startMonth = Calendar.MARCH, startDay = 15,
            endYear = 2027, endMonth = Calendar.MARCH, endDay = 19,
            phase = AcademicPhase.MID_SEM_TESTS,
            category = MilestoneCategory.ASSESSMENT,
            status = MilestoneStatus.TENTATIVE
        ),
        AcademicMilestone(
            id = "easter_break",
            title = "Easter Recess (Public Holiday)",
            description = "Good Friday through Easter Monday national public holidays.",
            dateDisplay = "Mar 26 – Mar 29, 2027",
            startYear = 2027, startMonth = Calendar.MARCH, startDay = 26,
            endYear = 2027, endMonth = Calendar.MARCH, endDay = 29,
            phase = AcademicPhase.RECESS,
            isHoliday = true,
            category = MilestoneCategory.HOLIDAY,
            status = MilestoneStatus.CONFIRMED,
            sourceRef = "Uganda Public Holidays Act"
        ),
        AcademicMilestone(
            id = "labour_day",
            title = "Labour Day (Public Holiday)",
            description = "National Public Holiday. University lectures and administrative offices closed.",
            dateDisplay = "May 1, 2027",
            startYear = 2027, startMonth = Calendar.MAY, startDay = 1,
            endYear = 2027, endMonth = Calendar.MAY, endDay = 1,
            phase = AcademicPhase.RECESS,
            isHoliday = true,
            category = MilestoneCategory.HOLIDAY,
            status = MilestoneStatus.CONFIRMED,
            sourceRef = "Uganda Public Holidays Act"
        ),
        AcademicMilestone(
            id = "sem2_revision",
            title = "Semester 2 Revision Week",
            description = "Reading week and examination preparation (tentative, pending official calendar).",
            dateDisplay = "May 10 – May 14, 2027",
            startYear = 2027, startMonth = Calendar.MAY, startDay = 10,
            endYear = 2027, endMonth = Calendar.MAY, endDay = 14,
            phase = AcademicPhase.REVISION,
            category = MilestoneCategory.ACADEMIC,
            status = MilestoneStatus.TENTATIVE
        ),
        AcademicMilestone(
            id = "eid_al_adha_2027",
            title = "Eid al-Adha (Public Holiday)",
            description = "Estimated public holiday date subject to moon sighting; currently falls on tentative Semester 2 exam start.",
            dateDisplay = "May 17, 2027",
            startYear = 2027, startMonth = Calendar.MAY, startDay = 17,
            endYear = 2027, endMonth = Calendar.MAY, endDay = 17,
            phase = AcademicPhase.RECESS,
            isHoliday = true,
            category = MilestoneCategory.HOLIDAY,
            status = MilestoneStatus.PROVISIONAL,
            sourceRef = "Uganda Public Holidays (Lunar Estimate)"
        ),
        AcademicMilestone(
            id = "sem2_exams",
            title = "Semester 2 Final Examinations",
            description = "End of academic year examinations (tentative until Final Exam Timetable is published).",
            dateDisplay = "May 17 – May 28, 2027",
            startYear = 2027, startMonth = Calendar.MAY, startDay = 17,
            endYear = 2027, endMonth = Calendar.MAY, endDay = 28,
            phase = AcademicPhase.EXAMINATIONS,
            category = MilestoneCategory.ASSESSMENT,
            status = MilestoneStatus.TENTATIVE
        )
    )

    private val DEFAULT_CONFIG = AcademicCalendarConfig(
        academicYear = DEFAULT_ACADEMIC_YEAR,
        memoRef = "MUST 5/13",
        source = "MUST Academic Registrar & timetable.must.ac.ug",
        lastUpdated = 1798708800000L,
        semesters = DEFAULT_SEMESTERS,
        milestones = DEFAULT_MILESTONES
    )

    private val configLock = Any()

    @Volatile
    private var activeConfig: AcademicCalendarConfig = DEFAULT_CONFIG

    private val _configVersion = MutableStateFlow(0)
    val configVersion: StateFlow<Int> = _configVersion.asStateFlow()

    fun getActiveConfig(): AcademicCalendarConfig = activeConfig

    fun getMilestonesForAcademicYear(): List<AcademicMilestone> = activeConfig.milestones

    fun loadFromAssets(context: Context): Boolean {
        return try {
            val json = context.assets.open(ASSET_FILE_NAME).bufferedReader().use { it.readText() }
            loadFromJson(json)
        } catch (e: Exception) {
            Log.w(TAG, "Falling back to built-in academic calendar defaults: ${e.message}")
            false
        }
    }

    /**
     * Loads a previously synced remote academic calendar from SharedPreferences if it is
     * valid and at least as fresh as the currently active (bundled asset) config.
     * Newer bundled assets inside an APK update automatically supersede older caches.
     */
    fun loadCachedOverride(context: Context): Boolean {
        return try {
            val prefs = context.applicationContext.getSharedPreferences(PREFS_CALENDAR, Context.MODE_PRIVATE)
            val cachedJson = prefs.getString(KEY_CACHED_CALENDAR_JSON, null)?.takeIf { it.isNotBlank() }
                ?: return false
            val parsed = parseConfigJson(cachedJson) ?: return false
            synchronized(configLock) {
                if (parsed.lastUpdated > 0L && parsed.lastUpdated >= activeConfig.lastUpdated) {
                    activeConfig = parsed
                    _configVersion.value += 1
                    Log.d(TAG, "Applied cached academic calendar (${parsed.academicYear}, updated=${parsed.lastUpdated})")
                    true
                } else {
                    Log.d(TAG, "Ignoring older cached academic calendar (cached=${parsed.lastUpdated} < active=${activeConfig.lastUpdated})")
                    false
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to load cached academic calendar: ${e.message}")
            false
        }
    }

    /**
     * Validates a remotely fetched calendar JSON and applies + caches it strictly when
     * it parses cleanly and carries a newer `last_updated` timestamp than the active config.
     * Returns true only when the active calendar was updated.
     */
    fun applyRemoteJsonIfNewer(context: Context, json: String): Boolean {
        val parsed = try {
            parseConfigJson(json)
        } catch (e: Exception) {
            Log.w(TAG, "Rejected malformed remote academic calendar JSON: ${e.message}")
            return false
        } ?: return false

        val (finalConfig, jsonToPersist) = synchronized(configLock) {
            val current = activeConfig
            val isNewer = parsed.lastUpdated > 0L && parsed.lastUpdated > current.lastUpdated
            if (!isNewer) {
                Log.d(TAG, "Remote academic calendar is not newer (remote=${parsed.lastUpdated}, active=${current.lastUpdated})")
                return false
            }

            // Preserve a previously published FINAL exam schedule if remote downgrades it or drops its dates
            val currentByNum = current.semesters.associateBy { it.number }
            var preservedAnyFinal = false
            val guardedSemesters = parsed.semesters.map { remoteSem ->
                val localSem = currentByNum[remoteSem.number]
                if (localSem != null &&
                    parsed.academicYear == current.academicYear &&
                    localSem.examStatus == ExamScheduleStatus.FINAL &&
                    (remoteSem.examStatus != ExamScheduleStatus.FINAL ||
                        remoteSem.examStartYmd == null ||
                        remoteSem.examEndYmd == null)
                ) {
                    preservedAnyFinal = true
                    val keepLocalDates = localSem.examStartYmd != null && localSem.examEndYmd != null
                    remoteSem.copy(
                        examStartYmd = if (keepLocalDates) localSem.examStartYmd else remoteSem.examStartYmd,
                        examEndYmd = if (keepLocalDates) localSem.examEndYmd else remoteSem.examEndYmd,
                        examStatus = ExamScheduleStatus.FINAL,
                        examVersionLabel = localSem.examVersionLabel.ifBlank { remoteSem.examVersionLabel }
                    )
                } else {
                    remoteSem
                }
            }

            val persistJson = if (preservedAnyFinal) {
                runCatching {
                    val root = JSONObject(json)
                    val arr = root.optJSONArray("semesters")
                    val guardedByNum = guardedSemesters.associateBy { it.number }
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            val obj = arr.optJSONObject(i) ?: continue
                            val num = obj.optInt("number", i + 1)
                            val g = guardedByNum[num] ?: continue
                            obj.put("exam_status", g.examStatus.name)
                            if (g.examStartYmd != null) obj.put("exam_start_date", ymdToIso(g.examStartYmd))
                            if (g.examEndYmd != null) obj.put("exam_end_date", ymdToIso(g.examEndYmd))
                            if (g.examVersionLabel.isNotBlank()) obj.put("exam_version_label", g.examVersionLabel)
                        }
                    }
                    root.toString()
                }.getOrDefault(json)
            } else {
                json
            }

            val updatedConfig = parsed.copy(semesters = guardedSemesters)
            activeConfig = updatedConfig
            context.applicationContext.getSharedPreferences(PREFS_CALENDAR, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CACHED_CALENDAR_JSON, persistJson)
                .apply()
            _configVersion.value += 1
            updatedConfig to persistJson
        }

        Log.i(TAG, "Updated academic calendar to ${finalConfig.academicYear} (updated=${finalConfig.lastUpdated}, memo=${finalConfig.memoRef})")
        return true
    }

    private fun ymdToIso(ymd: Int): String {
        val year = ymd / 10000
        val month = (ymd / 100) % 100
        val day = ymd % 100
        return String.format(Locale.US, "%04d-%02d-%02d", year, month, day)
    }

    fun clearCachedOverride(context: Context) {
        context.applicationContext.getSharedPreferences(PREFS_CALENDAR, Context.MODE_PRIVATE)
            .edit()
            .remove(KEY_CACHED_CALENDAR_JSON)
            .apply()
    }

    fun loadFromJson(json: String): Boolean {
        return try {
            val parsed = parseConfigJson(json) ?: return false
            synchronized(configLock) {
                activeConfig = parsed
                _configVersion.value += 1
            }
            true
        } catch (e: Exception) {
            Log.w(TAG, "Failed to parse academic_calendar.json: ${e.message}")
            false
        }
    }

    internal fun resetToDefaultsForTest() {
        synchronized(configLock) {
            activeConfig = DEFAULT_CONFIG
            _configVersion.value += 1
        }
    }

    fun parseConfigJson(json: String): AcademicCalendarConfig? {
        val root = JSONObject(json)
        val academicYear = root.optString("academic_year", "").ifBlank { return null }
        val memoRef = root.optString("memo_ref", "").ifBlank { null }
        val source = root.optString("source", "MUST Academic Registrar")
        val lastUpdated = root.optLong("last_updated", 0L)

        val semestersArray = root.optJSONArray("semesters") ?: return null
        val semesters = buildList {
            for (i in 0 until semestersArray.length()) {
                val obj = semestersArray.optJSONObject(i) ?: continue
                val startYmd = parseIsoToYmd(obj.optString("start_date")) ?: continue
                val endYmd = parseIsoToYmd(obj.optString("end_date")) ?: continue
                if (endYmd < startYmd) continue
                val rawTeachingStart = parseIsoToYmd(obj.optString("teaching_start_date")) ?: startYmd
                val teachingStartYmd = if (rawTeachingStart in startYmd..endYmd) rawTeachingStart else startYmd
                val rawExamStart = parseIsoToYmd(obj.optString("exam_start_date"))
                val rawExamEnd = parseIsoToYmd(obj.optString("exam_end_date"))
                val hasValidExams = rawExamStart != null && rawExamEnd != null && rawExamEnd >= rawExamStart
                val examStartYmd = if (hasValidExams) rawExamStart else null
                val examEndYmd = if (hasValidExams) rawExamEnd else null
                val examStatus = runCatching {
                    ExamScheduleStatus.valueOf(obj.optString("exam_status", "NOT_PUBLISHED").uppercase(Locale.ROOT))
                }.getOrDefault(ExamScheduleStatus.NOT_PUBLISHED)
                add(
                    SemesterPeriod(
                        number = obj.optInt("number", i + 1),
                        label = obj.optString("label", "Semester ${i + 1}"),
                        startYmd = startYmd,
                        teachingStartYmd = teachingStartYmd,
                        endYmd = endYmd,
                        examStartYmd = examStartYmd,
                        examEndYmd = examEndYmd,
                        examStatus = examStatus,
                        examVersionLabel = obj.optString("exam_version_label", "")
                    )
                )
            }
        }
        if (semesters.isEmpty()) return null

        val milestonesArray = root.optJSONArray("milestones")
        val milestones = buildList {
            if (milestonesArray != null) {
                for (i in 0 until milestonesArray.length()) {
                    val obj = milestonesArray.optJSONObject(i) ?: continue
                    val startParts = parseIsoDateParts(obj.optString("start_date")) ?: continue
                    val endParts = parseIsoDateParts(obj.optString("end_date")) ?: startParts
                    val startYmd = startParts.first * 10000 + (startParts.second + 1) * 100 + startParts.third
                    val endYmd = endParts.first * 10000 + (endParts.second + 1) * 100 + endParts.third
                    if (endYmd < startYmd) continue
                    val phase = runCatching {
                        AcademicPhase.valueOf(obj.optString("phase", "TEACHING").uppercase(Locale.ROOT))
                    }.getOrNull() ?: continue
                    val isHoliday = obj.optBoolean("is_holiday", false)
                    val category = obj.optString("category", "")
                        .takeIf { it.isNotBlank() }
                        ?.let { raw -> runCatching { MilestoneCategory.valueOf(raw.uppercase(Locale.ROOT)) }.getOrNull() }
                        ?: when {
                            isHoliday -> MilestoneCategory.HOLIDAY
                            phase == AcademicPhase.RECESS -> MilestoneCategory.BREAK
                            phase == AcademicPhase.MID_SEM_TESTS || phase == AcademicPhase.EXAMINATIONS -> MilestoneCategory.ASSESSMENT
                            else -> MilestoneCategory.ACADEMIC
                        }
                    val status = obj.optString("status", "")
                        .takeIf { it.isNotBlank() }
                        ?.let { raw -> runCatching { MilestoneStatus.valueOf(raw.uppercase(Locale.ROOT)) }.getOrNull() }
                        ?: MilestoneStatus.CONFIRMED
                    val sourceRef = if (obj.has("source_ref") && !obj.isNull("source_ref")) {
                        obj.optString("source_ref").trim().ifBlank { null }
                    } else null
                    add(
                        AcademicMilestone(
                            id = obj.optString("id", "milestone_$i"),
                            title = obj.optString("title", phase.displayName),
                            description = obj.optString("description", ""),
                            dateDisplay = obj.optString("date_display", ""),
                            startYear = startParts.first,
                            startMonth = startParts.second,
                            startDay = startParts.third,
                            endYear = endParts.first,
                            endMonth = endParts.second,
                            endDay = endParts.third,
                            phase = phase,
                            isHoliday = isHoliday,
                            category = category,
                            status = status,
                            sourceRef = sourceRef
                        )
                    )
                }
            }
        }

        return AcademicCalendarConfig(
            academicYear = academicYear,
            memoRef = memoRef,
            source = source,
            lastUpdated = lastUpdated,
            semesters = semesters.sortedBy { it.startYmd },
            milestones = milestones
        )
    }

    fun getCurrentAcademicContext(now: Calendar = Calendar.getInstance()): DayAcademicContext =
        getAcademicContextForDate(
            year = now.get(Calendar.YEAR),
            month = now.get(Calendar.MONTH),
            day = now.get(Calendar.DAY_OF_MONTH)
        )

    /**
     * Computes the authoritative Academic Context for any given calendar date using fast integer arithmetic.
     */
    fun getAcademicContextForDate(year: Int, month: Int, day: Int): DayAcademicContext {
        val cfg = activeConfig
        val targetYmd = year * 10000 + (month + 1) * 100 + day

        val matchingMilestone = cfg.milestones
            .filter { targetYmd in it.startYmd..it.endYmd }
            .maxByOrNull { milestone ->
                when {
                    milestone.isHoliday -> 100
                    milestone.phase == AcademicPhase.RECESS -> 90
                    milestone.phase == AcademicPhase.EXAMINATIONS -> 80
                    milestone.phase == AcademicPhase.REVISION -> 70
                    milestone.phase == AcademicPhase.ORIENTATION -> 60
                    milestone.phase == AcademicPhase.MID_SEM_TESTS -> 40
                    else -> 20
                }
            }
        val activeSemester = cfg.semesters.firstOrNull { targetYmd in it.startYmd..it.endYmd }
        val nextSemester = cfg.semesters.firstOrNull { it.startYmd > targetYmd }
        val previousSemester = cfg.semesters.lastOrNull { it.endYmd < targetYmd }

        val semesterNumber = activeSemester?.number ?: nextSemester?.number ?: previousSemester?.number ?: 1
        val semesterLabel = when {
            activeSemester != null -> activeSemester.label
            else -> "Academic Recess"
        }

        val calculatedWeek = if (activeSemester != null && targetYmd >= activeSemester.teachingStartYmd) {
            val diffDays = daysBetweenYmd(activeSemester.teachingStartYmd, targetYmd)
            if (diffDays >= 0) (diffDays / 7) + 1 else null
        } else {
            null
        }

        val (phase, weekLabel, isInstructional) = when {
            matchingMilestone != null -> {
                val isInst = (matchingMilestone.phase == AcademicPhase.TEACHING ||
                    matchingMilestone.phase == AcademicPhase.MID_SEM_TESTS) &&
                    !matchingMilestone.isHoliday &&
                    activeSemester != null &&
                    targetYmd >= activeSemester.teachingStartYmd
                val label = when {
                    matchingMilestone.phase == AcademicPhase.RECESS -> "Recess / Break"
                    matchingMilestone.phase == AcademicPhase.EXAMINATIONS ->
                        if (calculatedWeek != null) "Exam Period (Week $calculatedWeek)" else "Exam Period"
                    matchingMilestone.phase == AcademicPhase.REVISION ->
                        if (calculatedWeek != null) "Revision Week (Week $calculatedWeek)" else "Revision Week"
                    matchingMilestone.phase == AcademicPhase.ORIENTATION -> "Orientation"
                    calculatedWeek != null -> "Week $calculatedWeek"
                    else -> matchingMilestone.phase.badgeLabel
                }
                Triple(matchingMilestone.phase, label, isInst)
            }
            activeSemester == null -> {
                Triple(AcademicPhase.RECESS, "Recess / Break", false)
            }
            activeSemester.examStartYmd != null && activeSemester.examEndYmd != null &&
                targetYmd in activeSemester.examStartYmd..activeSemester.examEndYmd -> {
                Triple(
                    AcademicPhase.EXAMINATIONS,
                    if (calculatedWeek != null) "Exam Period (Week $calculatedWeek)" else "Exam Period",
                    false
                )
            }
            targetYmd < activeSemester.teachingStartYmd -> {
                Triple(AcademicPhase.ORIENTATION, "Orientation", false)
            }
            else -> {
                Triple(
                    AcademicPhase.TEACHING,
                    if (calculatedWeek != null) "Week $calculatedWeek" else "Teaching",
                    true
                )
            }
        }

        val countdown = buildCountdown(
            targetYmd = targetYmd,
            phase = phase,
            activeSemester = activeSemester,
            nextSemester = nextSemester,
            previousSemester = previousSemester,
            matchingMilestone = matchingMilestone,
            cfg = cfg
        )

        return DayAcademicContext(
            semesterNumber = semesterNumber,
            semesterLabel = semesterLabel,
            weekNumber = calculatedWeek?.takeIf { it in 1..20 },
            weekLabel = weekLabel,
            phase = phase,
            primaryMilestone = matchingMilestone,
            isInstructionalDay = isInstructional,
            academicYear = cfg.academicYear,
            memoRef = cfg.memoRef,
            examStatus = activeSemester?.examStatus ?: ExamScheduleStatus.NOT_PUBLISHED,
            countdown = countdown
        )
    }

    private fun buildCountdown(
        targetYmd: Int,
        phase: AcademicPhase,
        activeSemester: SemesterPeriod?,
        nextSemester: SemesterPeriod?,
        previousSemester: SemesterPeriod?,
        matchingMilestone: AcademicMilestone?,
        cfg: AcademicCalendarConfig
    ): AcademicCountdown? {
        return when (phase) {
            AcademicPhase.RECESS -> {
                if (matchingMilestone?.isHoliday == true && activeSemester != null) {
                    val resumeYmd = addDaysYmd(matchingMilestone.endYmd, 1)
                    val resumeDays = daysBetweenYmd(targetYmd, resumeYmd).coerceAtLeast(1)
                    val resumeLabel = if (resumeDays == 1) "Resumes tomorrow" else "Resumes in ${resumeDays}d"
                    AcademicCountdown(
                        badge = "HOLIDAY BREAK",
                        title = matchingMilestone.title,
                        subtitle = "Lectures are paused for this holiday · Resumes ${formatYmdShort(resumeYmd)}.",
                        targetDateLabel = formatYmdShort(resumeYmd),
                        daysRemaining = resumeDays,
                        phase = phase,
                        memoRef = cfg.memoRef,
                        daysLabel = resumeLabel
                    )
                } else if (nextSemester != null) {
                    val days = daysBetweenYmd(targetYmd, nextSemester.startYmd).coerceAtLeast(0)
                    val closedNote = previousSemester?.let {
                        "${it.label} ended ${formatYmdShort(it.endYmd)}"
                    } ?: "Regular lectures are paused"
                    val refNote = cfg.memoRef?.let { " · Ref: $it" } ?: ""
                    AcademicCountdown(
                        badge = "SEMESTER BREAK",
                        title = "${nextSemester.label} begins ${formatYmdShort(nextSemester.startYmd)}",
                        subtitle = "$closedNote$refNote",
                        targetDateLabel = formatYmdShort(nextSemester.startYmd),
                        daysRemaining = days,
                        phase = phase,
                        memoRef = cfg.memoRef
                    )
                } else {
                    AcademicCountdown(
                        badge = "ACADEMIC RECESS",
                        title = "University on Recess",
                        subtitle = "Awaiting the next official academic calendar release.",
                        targetDateLabel = "TBA",
                        daysRemaining = -1,
                        phase = phase,
                        memoRef = cfg.memoRef
                    )
                }
            }
            AcademicPhase.EXAMINATIONS -> {
                val endYmd = activeSemester?.examEndYmd ?: matchingMilestone?.endYmd ?: activeSemester?.endYmd
                val days = endYmd?.let { daysBetweenYmd(targetYmd, it).coerceAtLeast(0) } ?: -1
                val sub = if (activeSemester?.examStatus == ExamScheduleStatus.FINAL) {
                    "Teaching lectures are paused during Final Examinations."
                } else {
                    "Teaching lectures are paused. Check timetable.must.ac.ug for final exam updates."
                }
                AcademicCountdown(
                    badge = "EXAMINATIONS",
                    title = if (endYmd != null) "Final Exams End ${formatYmdShort(endYmd)}" else "Examination Period",
                    subtitle = sub,
                    targetDateLabel = endYmd?.let { formatYmdShort(it) } ?: "TBA",
                    daysRemaining = days,
                    phase = phase,
                    memoRef = cfg.memoRef
                )
            }
            AcademicPhase.REVISION -> {
                val examStartYmd = activeSemester?.examStartYmd
                val days = examStartYmd?.let { daysBetweenYmd(targetYmd, it).coerceAtLeast(0) } ?: -1
                AcademicCountdown(
                    badge = "REVISION WEEK",
                    title = if (examStartYmd != null) "Exams Begin ${formatYmdShort(examStartYmd)}" else "Revision & Reading Week",
                    subtitle = "Regular lectures are paused for examination preparation.",
                    targetDateLabel = examStartYmd?.let { formatYmdShort(it) } ?: "TBA",
                    daysRemaining = days,
                    phase = phase,
                    memoRef = cfg.memoRef
                )
            }
            AcademicPhase.ORIENTATION -> {
                val teachingStartYmd = activeSemester?.teachingStartYmd
                val days = teachingStartYmd?.let { daysBetweenYmd(targetYmd, it).coerceAtLeast(0) } ?: -1
                AcademicCountdown(
                    badge = "ORIENTATION",
                    title = if (teachingStartYmd != null) "Lectures Begin ${formatYmdShort(teachingStartYmd)}" else "Orientation & Registration",
                    subtitle = "Regular lectures will begin after orientation week.",
                    targetDateLabel = teachingStartYmd?.let { formatYmdShort(it) } ?: "TBA",
                    daysRemaining = days,
                    phase = phase,
                    memoRef = cfg.memoRef
                )
            }
            AcademicPhase.TEACHING, AcademicPhase.MID_SEM_TESTS -> {
                val examStartYmd = activeSemester?.examStartYmd ?: return null
                val days = daysBetweenYmd(targetYmd, examStartYmd)
                if (days in 1..28) {
                    val statusLabel = if (activeSemester.examStatus == ExamScheduleStatus.FINAL) {
                        "Final Exam Timetable published"
                    } else {
                        "Tentative date — pending official exam timetable"
                    }
                    AcademicCountdown(
                        badge = "EXAMS IN ${days}D",
                        title = "Exams begin ${formatYmdShort(examStartYmd)}",
                        subtitle = statusLabel,
                        targetDateLabel = formatYmdShort(examStartYmd),
                        daysRemaining = days,
                        phase = AcademicPhase.EXAMINATIONS,
                        memoRef = cfg.memoRef
                    )
                } else null
            }
        }
    }

    fun todayYmd(now: Calendar = Calendar.getInstance()): Int =
        now.get(Calendar.YEAR) * 10000 +
            (now.get(Calendar.MONTH) + 1) * 100 +
            now.get(Calendar.DAY_OF_MONTH)

    fun isDateInstructional(year: Int, month: Int, day: Int): Boolean =
        getAcademicContextForDate(year, month, day).isInstructionalDay

    fun isTodayInstructional(now: Calendar = Calendar.getInstance()): Boolean =
        getCurrentAcademicContext(now).isInstructionalDay

    fun isYmdInstructional(ymd: Int): Boolean {
        val year = ymd / 10000
        val month = ((ymd / 100) % 100) - 1
        val day = ymd % 100
        return isDateInstructional(year, month, day)
    }

    /**
     * Returns the first YYYYMMDD on or after [fromYmd] (within [maxDaysAhead]) where
     * regular lectures are instructional, or null if no instructional day falls in range.
     */
    fun nextInstructionalYmd(fromYmd: Int, maxDaysAhead: Int = 210): Int? {
        var cursor = fromYmd
        for (offset in 0..maxDaysAhead) {
            if (isYmdInstructional(cursor)) return cursor
            cursor = addDaysYmd(cursor, 1)
        }
        return null
    }

    internal fun parseIsoToYmd(iso: String?): Int? {
        val parts = parseIsoDateParts(iso) ?: return null
        return parts.first * 10000 + (parts.second + 1) * 100 + parts.third
    }

    private fun parseIsoDateParts(iso: String?): Triple<Int, Int, Int>? {
        if (iso.isNullOrBlank()) return null
        val segments = iso.trim().split("-")
        if (segments.size != 3) return null
        val year = segments[0].toIntOrNull()?.takeIf { it in 2000..2100 } ?: return null
        val month1Based = segments[1].toIntOrNull()?.takeIf { it in 1..12 } ?: return null
        val day = segments[2].toIntOrNull()?.takeIf { it in 1..31 } ?: return null
        val check = Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            isLenient = false
            clear()
            set(year, month1Based - 1, day, 12, 0, 0)
        }
        return runCatching {
            check.timeInMillis
            Triple(year, month1Based - 1, day)
        }.getOrNull()
    }

    internal fun daysBetweenYmd(startYmd: Int, endYmd: Int): Int {
        val sCal = ymdToUtcCalendar(startYmd)
        val eCal = ymdToUtcCalendar(endYmd)
        val diffMs = eCal.timeInMillis - sCal.timeInMillis
        return TimeUnit.MILLISECONDS.toDays(diffMs).toInt()
    }

    internal fun addDaysYmd(ymd: Int, days: Int): Int {
        val cal = ymdToUtcCalendar(ymd)
        cal.add(Calendar.DAY_OF_YEAR, days)
        return cal.get(Calendar.YEAR) * 10000 + (cal.get(Calendar.MONTH) + 1) * 100 + cal.get(Calendar.DAY_OF_MONTH)
    }

    private fun ymdToUtcCalendar(ymd: Int): Calendar {
        val year = ymd / 10000
        val month = ((ymd / 100) % 100) - 1
        val day = ymd % 100
        return Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, month, day, 12, 0, 0)
        }
    }

    internal fun formatYmdShort(ymd: Int): String {
        val year = ymd / 10000
        val month = ((ymd / 100) % 100) - 1
        val day = ymd % 100
        val months = arrayOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")
        val mLabel = months.getOrElse(month) { "" }
        return "$mLabel $day, $year"
    }
}
