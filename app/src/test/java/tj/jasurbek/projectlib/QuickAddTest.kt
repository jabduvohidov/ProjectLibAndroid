package tj.jasurbek.projectlib

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test
import tj.jasurbek.projectlib.data.Priority
import tj.jasurbek.projectlib.data.Quick
import tj.jasurbek.projectlib.data.parseQuick

/** Same cases as the web server/quickAdd.test.ts. */
class QuickAddTest {
    private val projects = listOf("a" to "ProjectLib", "b" to "Сайт-визитка", "c" to "Трекер привычек")
    private val wed = LocalDate.of(2026, 12, 9)

    @Test fun wordsLeaveTheTitle() {
        assertEquals(Quick("Тёмная тема", "b", Priority.High, "2026-12-10"), parseQuick("Тёмная тема #Сайт !высокий завтра", projects, wed))
        assertEquals("c", parseQuick("x #трекерпривычек", projects, wed).projectId)
        assertEquals(Priority.Urgent, parseQuick("!сроч починить", projects, wed).priority)
    }

    @Test fun dates() {
        assertEquals("2026-12-09", parseQuick("a сегодня", today = wed).dueDate)
        assertEquals("2026-12-11", parseQuick("a пт", today = wed).dueDate)
        assertEquals("2026-12-16", parseQuick("a ср", today = wed).dueDate)
        assertEquals("2027-01-15", parseQuick("a 15.01", today = wed).dueDate)
        assertEquals("2026-12-20", parseQuick("a 20.12", today = wed).dueDate)
        assertEquals("a 31.02", parseQuick("a 31.02", today = wed).title)
        assertEquals("2028-02-29", parseQuick("a 29.02", today = wed).dueDate)
        assertEquals("2032-02-29", parseQuick("a 29.02", today = LocalDate.of(2028, 3, 1)).dueDate)
        assertEquals(null, parseQuick("a 29.02.2027", today = wed).dueDate)
    }

    @Test fun unknownWordsStay() {
        assertEquals(Quick("#нетакого !ок версия 2.0"), parseQuick("#нетакого !ок версия 2.0", projects, wed))
        assertEquals("a сегодня", parseQuick("a завтра сегодня", today = wed).title)
    }
}
