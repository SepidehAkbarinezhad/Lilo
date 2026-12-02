package com.sepideh.lilo.home.presentation

import com.sepideh.lilo.app.navigation.AppRoutes
import com.sepideh.lilo.app.navigation.detailRoute
import com.sepideh.lilo.note.domain.model.Note
import com.sepideh.lilo.password.domain.model.Password
import com.sepideh.lilo.task.domain.model.Task
import kotlin.test.*

class HomeDetailNavigationTest {
    @Test fun previewRoutesUseItemIdsRatherThanServiceOrGroupIds() {
        assertEquals(AppRoutes.Tasks.Detail(42), taskHomeReport(listOf(Task(id = 42, title = "Task")), 1, 1).detailRoute())
        assertEquals(AppRoutes.Notes.View(17), noteHomeReport(listOf(Note(id = 17, title = "Note", groupId = 3)), 1).detailRoute())
        assertEquals(AppRoutes.Passwords.Detail("entry"), passwordHomeReport(listOf(
            Password(id = "entry", serviceId = "github")), 1).detailRoute())
    }

    @Test fun emptyReportsCannotOpenNewItemForms() {
        assertNull(taskHomeReport(emptyList(), 0, 0).detailRoute())
        assertNull(noteHomeReport(emptyList(), 0).detailRoute())
        assertNull(passwordHomeReport(emptyList(), 0).detailRoute())
        assertNull(passwordHomeReport(listOf(Password(id = " ")), 1).detailRoute())
    }
}
