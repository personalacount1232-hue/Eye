package com.example.data.repository

import com.example.model.CivicDepartmentContact
import com.example.model.CivicReport
import com.example.model.ReportCategory
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class CivicDirectoryRepository {

    private val contacts = listOf(
        CivicDepartmentContact(
            id = "city_311",
            departmentName = "Municipal 311 Constituent Services",
            jurisdiction = "Citywide General Intake",
            email = "311services@citygov.example.org",
            phone = "311",
            categories = listOf(ReportCategory.OTHER, ReportCategory.SANITATION, ReportCategory.INFRASTRUCTURE),
            escalationNote = "Primary intake desk that routes tickets to municipal maintenance crews."
        ),
        CivicDepartmentContact(
            id = "sanitation_dept",
            departmentName = "Department of Sanitation & Solid Waste",
            jurisdiction = "Public Cleanliness Division",
            email = "sanitation.dispatch@citygov.example.org",
            phone = "(555) 014-2200",
            categories = listOf(ReportCategory.SANITATION),
            escalationNote = "Handles illegal dumping, overflowing bins, and hazardous street debris."
        ),
        CivicDepartmentContact(
            id = "public_works",
            departmentName = "Public Works & Street Repair",
            jurisdiction = "Roadway & Sidewalk Maintenance",
            email = "potholes.dpw@citygov.example.org",
            phone = "(555) 014-3100",
            categories = listOf(ReportCategory.INFRASTRUCTURE),
            escalationNote = "Responds to potholes, cracked sidewalks, and storm drain obstructions."
        ),
        CivicDepartmentContact(
            id = "utilities_lighting",
            departmentName = "Street Lighting & Electrical Utilities",
            jurisdiction = "Public Infrastructure Safety",
            email = "streetlights@citygov.example.org",
            phone = "(555) 014-4800",
            categories = listOf(ReportCategory.LIGHTING),
            escalationNote = "Repairs dark crosswalks, flickering lamps, and damaged utility poles."
        ),
        CivicDepartmentContact(
            id = "graffiti_abatement",
            departmentName = "Parks & Graffiti Abatement Team",
            jurisdiction = "Neighborhood Beautification",
            email = "abatement@citygov.example.org",
            phone = "(555) 014-5100",
            categories = listOf(ReportCategory.GRAFFITI),
            escalationNote = "Schedules paint-over and cleanup on public walls and transit shelters."
        ),
        CivicDepartmentContact(
            id = "police_non_emergency",
            departmentName = "Police Non-Emergency & Community Liaison",
            jurisdiction = "Neighborhood Safety Desk",
            email = "communitydesk@police.example.org",
            phone = "(555) 019-9000",
            categories = listOf(ReportCategory.CRIME),
            escalationNote = "For non-emergency property damage or recurring safety reports. Dial 911 for active emergencies."
        )
    )

    fun getAllDepartments(): List<CivicDepartmentContact> = contacts

    fun getSuggestedDepartments(category: ReportCategory): List<CivicDepartmentContact> {
        val matched = contacts.filter { category in it.categories }
        val others = contacts.filter { category !in it.categories }
        return matched + others
    }

    fun buildFormalEmailBody(
        report: CivicReport,
        department: CivicDepartmentContact,
        senderName: String
    ): String {
        val timestampText = SimpleDateFormat("MMM dd, yyyy 'at' HH:mm z", Locale.US)
            .format(report.createdAt?.toDate() ?: Date())
        return buildString {
            appendLine("Dear ${department.departmentName},")
            appendLine()
            appendLine("I am writing to submit a formal civic service request documented via CommunityEye.")
            appendLine()
            appendLine("Issue Summary: ${report.headline}")
            appendLine("Category: ${report.categoryEnum.label}")
            appendLine("Severity: ${report.severityEnum.label}")
            appendLine("Location: ${report.locationLabel}")
            appendLine(
                String.format(
                    Locale.US,
                    "GPS Coordinates: %.5f, %.5f%s",
                    report.latitude,
                    report.longitude,
                    if (report.locationFuzzed) " (approximate neighborhood block)" else ""
                )
            )
            appendLine("Observed At: $timestampText")
            appendLine("Community Verification: ${report.upvoteCount} neighbor(s) seconded this report.")
            appendLine()
            if (report.description.isNotBlank()) {
                appendLine("Details:")
                appendLine(report.description)
                appendLine()
            }
            appendLine("Please find the attached PDF complaint packet including privacy-redacted photographic evidence.")
            appendLine()
            appendLine("Respectfully,")
            appendLine(senderName)
        }
    }
}
