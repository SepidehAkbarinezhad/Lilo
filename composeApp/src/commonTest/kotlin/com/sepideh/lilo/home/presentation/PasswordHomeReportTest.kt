package com.sepideh.lilo.home.presentation

import com.sepideh.lilo.password.domain.model.Password
import kotlin.test.*

class PasswordHomeReportTest {
    @Test fun databaseCountIsIndependentOfPreviewMetadata() {
        val report = passwordHomeReport(listOf(Password(id = "preview", serviceName = "GitHub")), totalCount = 7)
        assertEquals("preview", report.lastAddedPasswordId)
        assertEquals(7, report.totalAccounts)
        assertEquals(7, report.subTitleReportCount)
    }

    @Test fun latestAdditionWinsEvenWhenAnOlderEntryWasRecentlyEdited() {
        val report = passwordHomeReport(listOf(
            Password(id = "older", serviceName = "Google", username = "older@mail.com", createdAt = 1, updatedAt = 100),
            Password(id = "latest", serviceId = "github", serviceName = "GitHub", title = "Personal", username = "sepideh", createdAt = 2)), 2)
        assertEquals("GitHub", report.lastAddedService)
        assertEquals("github", report.lastAddedServiceId)
        assertEquals("latest", report.lastAddedPasswordId)
        assertEquals("sepideh", report.lastAddedIdentifier)
        assertEquals(2, report.totalAccounts)
        assertEquals(2L, report.lastAddedAt)
    }
    @Test fun missingUsernameFallsBackToTitleAndSecretsNeverEnterReport() {
        val report = passwordHomeReport(listOf(Password(serviceName = "GitHub", title = "Projects", username = " ", secret = "private-password", notes = "private-notes")), 1)
        assertEquals("Projects", report.lastAddedIdentifier)
        assertFalse(report.toString().contains("private-password"))
        assertFalse(report.toString().contains("private-notes"))
    }
    @Test fun noEntriesProducesAnEmptyReport() {
        val report = passwordHomeReport(emptyList(), 0)
        assertEquals(0, report.totalAccounts)
        assertNull(report.lastAddedAt)
        assertNull(report.lastAddedPasswordId)
        assertEquals("", report.lastAddedService)
        assertEquals("", report.lastAddedIdentifier)
    }
}
