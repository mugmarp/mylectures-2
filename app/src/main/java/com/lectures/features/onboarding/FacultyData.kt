package com.lectures.features.onboarding

data class Faculty(
    val id: String,
    val name: String,
    val subtitle: String? = null,
    val icon: String,
    val programmes: List<Programme>
) {
    val iconName: String get() = icon
}

data class Programme(
    val code: String,
    val name: String,
    val years: Int,
    val tracks: Map<String, List<String>> = emptyMap(),
    val customYears: List<String>? = null
) {
    val defaultYears: List<String>
        get() = customYears ?: when (years) {
            5 -> listOf("I", "II", "III", "IV", "V")
            4 -> listOf("I", "II", "III", "IV")
            3 -> listOf("I", "II", "III")
            2 -> listOf("I", "II")
            1 -> listOf("I")
            else -> listOf("I", "II", "III")
        }

    val allGroups: List<String>
        get() {
            val list = mutableListOf<String>()
            for (yr in defaultYears) {
                val yearTracks = tracks[yr]
                if (yearTracks.isNullOrEmpty()) {
                    list.add("$code $yr")
                } else {
                    // Include each specific track group.
                    // For years with specialized tracks (e.g. BS, BBA III, DLT II, BPCD III, HEAP),
                    // avoid creating generic parent groups that have no real dedicated schedule
                    // and cause false schedule conflicts.
                    yearTracks.forEach { track ->
                        if (code == "HEAP") {
                            list.add("$code $track")
                        } else {
                            list.add("$code $track $yr")
                        }
                    }
                }
            }
            return list
        }
}

val CLINICAL_PROGRAMMES = setOf("MBR", "PHA", "BNS", "MLS", "BSP", "PHS", "DCM", "DEM", "DCAM")

val FACULTIES = listOf(
    Faculty("medicine", "Medicine", "Health Sciences", "Stethoscope", listOf(
        Programme("MBR", "MBChB (Medicine & Surgery)", 5),
        Programme("PHA", "B. Pharmacy (BPharm)", 4),
        Programme("BNS", "BSc Nursing Science", 4),
        Programme("MLS", "BSc Medical Lab Science", 4),
        Programme("BSP", "BSc Physiotherapy", 4),
        Programme("PHS", "BSc Pharmaceutical Sciences", 3),
        Programme("DCM", "Dip. Community HIV/AIDS Care & Mgt", 2),
        Programme("DEM", "Dip. Emergency Medicine", 2),
        Programme("DCAM", "Adv. Dip. Child & Adolescent Mental Health", 2)
    )),
    Faculty("science", "Science", null, "FlaskConical", listOf(
        Programme(
            "BS",
            "BSc Education (BSc.Ed)",
            3,
            tracks = mapOf(
                "I" to listOf("BIOLOGICAL", "CHEM MATHS", "PHYSICAL"),
                "II" to listOf("BIOLOGICAL", "CHEM MATHS", "PHYSICAL"),
                "III" to listOf("BIOLOGICAL", "CHEMISTRY", "MATHEMATICS", "PHYSICS")
            )
        ),
        Programme(
            "DLT",
            "Dip. Science Laboratory Technology",
            2,
            tracks = mapOf(
                "II" to listOf("BIOLOGY", "CHEMISTRY", "PHYSICS")
            )
        ),
        Programme(
            "HEAP",
            "Higher Education Access Cert.",
            1,
            tracks = mapOf(
                "I" to listOf("Biology-Chemistry", "Chemistry- Maths", "Physics-Maths")
            )
        )
    )),
    Faculty("fast", "Applied Sciences & Technology", "FAST", "Cog", listOf(
        Programme("BME", "BEng Biomedical Engineering", 4),
        Programme("EEE", "BEng Electrical & Electronics Engineering", 4),
        Programme("PEEM", "BSc Petroleum Engineering & Env. Mgt", 4),
        Programme("CVE", "BSc Civil Engineering", 4),
        Programme("MIE", "BSc Mechanical & Industrial Engineering", 4)
    )),
    Faculty("computing", "Computing & Informatics", null, "Cpu", listOf(
        Programme("BCS", "BSc Computer Science", 3),
        Programme("BIT", "B. Information Technology", 3),
        Programme("BSE", "B. Software Engineering", 4)
    )),
    Faculty("business", "Business & Management Sciences", null, "Briefcase", listOf(
        Programme(
            "BBA",
            "B. Business Administration",
            3,
            tracks = mapOf(
                "III" to listOf("ACCOUNTING", "BANKING AND FINANCE", "HUMAN RESOURCE", "MARKETING", "PROCUREMENT")
            )
        ),
        Programme("BSAF", "BSc Accounting & Finance", 3),
        Programme("ECO", "BSc Economics", 3),
        Programme("BPSM", "BSc Procurement & Supply Chain Mgt", 3)
    )),
    Faculty("interdisciplinary", "Interdisciplinary Studies", null, "Users", listOf(
        Programme("BSAL", "BSc Agriculture & Livelihoods", 4),
        Programme(
            code = "BGWH",
            name = "BSc Gender & Applied Women Health",
            years = 3,
            customYears = listOf("III")
        ),
        Programme(
            "BPCD",
            "BSc Planning & Community Dev.",
            3,
            tracks = mapOf(
                "III" to listOf("SUSTAINABLE RURAL DEVELOPMENT", "URBAN POLICY")
            )
        )
    ))
)

object FacultyCatalog {
    val faculties = FACULTIES
}

data class AcademicSearchMatch(
    val faculty: Faculty,
    val programme: Programme,
    val matchedGroups: List<String> = emptyList()
)

fun formatTrackDisplayName(rawTrack: String): String {
    return when (rawTrack.trim().uppercase(java.util.Locale.ROOT)) {
        "BIOLOGICAL", "BIOLOGY" -> "Biological"
        "CHEM MATHS" -> "Chemistry - Maths"
        "PHYSICAL" -> "Physical"
        "MATHEMATICS" -> "Mathematics"
        "CHEMISTRY" -> "Chemistry"
        "PHYSICS" -> "Physics"
        "ACCOUNTING" -> "Accounting"
        "BANKING AND FINANCE" -> "Banking & Finance"
        "HUMAN RESOURCE" -> "Human Resource"
        "MARKETING" -> "Marketing"
        "PROCUREMENT" -> "Procurement"
        "SUSTAINABLE RURAL DEVELOPMENT" -> "Rural Development"
        "URBAN POLICY" -> "Urban Policy"
        "BIOLOGY-CHEMISTRY" -> "Biology - Chemistry"
        "CHEMISTRY- MATHS", "CHEMISTRY-MATHS" -> "Chemistry - Maths"
        "PHYSICS-MATHS" -> "Physics - Maths"
        else -> rawTrack.trim()
    }
}

fun extractGroupYear(programme: Programme, rawGroup: String): String {
    if (programme.code == "HEAP") return "I"
    val tokens = rawGroup.trim().split(" ").filter { it.isNotBlank() }
    val last = tokens.lastOrNull().orEmpty()
    return if (last in programme.defaultYears) last else programme.defaultYears.firstOrNull() ?: "I"
}

fun extractGroupTrackDisplay(programme: Programme, rawGroup: String): String? {
    val trimmed = rawGroup.trim()
    val withoutCode = trimmed.removePrefix(programme.code).trim()
    if (withoutCode.isBlank()) return null
    if (programme.code == "HEAP") {
        return formatTrackDisplayName(withoutCode)
    }
    val tokens = withoutCode.split(" ").filter { it.isNotBlank() }
    if (tokens.size <= 1) return null
    val withoutYear = tokens.dropLast(1).joinToString(" ")
    return withoutYear.takeIf { it.isNotBlank() }?.let(::formatTrackDisplayName)
}

fun findFacultyAndProgramme(groupOrCode: String): Pair<Faculty, Programme>? {
    val code = groupOrCode.trim().substringBefore(" ").trim()
    if (code.isBlank()) return null
    for (faculty in FACULTIES) {
        val programme = faculty.programmes.firstOrNull { it.code.equals(code, ignoreCase = true) }
        if (programme != null) return faculty to programme
    }
    return null
}

fun searchAcademicCatalog(query: String): List<AcademicSearchMatch> {
    val normalized = query.trim().lowercase(java.util.Locale.ROOT)
    if (normalized.isBlank()) return emptyList()
    val tokens = normalized.split(Regex("\\s+")).filter { it.isNotBlank() }

    return FACULTIES.flatMap { faculty ->
        faculty.programmes.mapNotNull { programme ->
            val matchedGroups = programme.allGroups.filter { group ->
                val lowerGroup = group.lowercase(java.util.Locale.ROOT)
                val formattedGroup = extractGroupTrackDisplay(programme, group)
                    ?.lowercase(java.util.Locale.ROOT).orEmpty()
                tokens.all { tok ->
                    lowerGroup.contains(tok) ||
                        formattedGroup.contains(tok) ||
                        programme.name.lowercase(java.util.Locale.ROOT).contains(tok)
                }
            }
            val haystack = buildString {
                append(faculty.name.lowercase(java.util.Locale.ROOT))
                append(' ')
                append(faculty.subtitle?.lowercase(java.util.Locale.ROOT).orEmpty())
                append(' ')
                append(programme.code.lowercase(java.util.Locale.ROOT))
                append(' ')
                append(programme.name.lowercase(java.util.Locale.ROOT))
                append(' ')
                programme.allGroups.forEach { g ->
                    append(g.lowercase(java.util.Locale.ROOT))
                    append(' ')
                }
            }
            if (tokens.all { haystack.contains(it) }) {
                AcademicSearchMatch(
                    faculty = faculty,
                    programme = programme,
                    matchedGroups = if (matchedGroups.isNotEmpty()) matchedGroups else programme.allGroups.take(4)
                )
            } else {
                null
            }
        }
    }
}
