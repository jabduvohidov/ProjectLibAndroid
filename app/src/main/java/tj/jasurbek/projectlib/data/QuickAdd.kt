package tj.jasurbek.projectlib.data

import java.time.DateTimeException
import java.time.LocalDate

/**
 * Quick capture: one line of text → an idea (port of web lib/quickAdd.ts — keep the two in step). Recognised words leave the title:
 *   #проект   the project whose name (spaces ignored) equals or starts with the word
 *   !срочно !высокий !средний !низкий   priority (any prefix of 3+ letters)
 *   сегодня завтра послезавтра · пн вт ср чт пт сб вс (the next such day) · 15.12 or 15.12.2027   due date
 */
data class Quick(val title: String, val projectId: String? = null, val priority: Priority? = null, val dueDate: String? = null)

private val PRIORITY_WORDS = listOf("срочно" to Priority.Urgent, "срочный" to Priority.Urgent, "высокий" to Priority.High,
    "средний" to Priority.Medium, "низкий" to Priority.Low)
private val WEEKDAYS = listOf("пн", "вт", "ср", "чт", "пт", "сб", "вс") // ISO order, Monday = 1
private val DATE = Regex("""^(\d{1,2})\.(\d{1,2})(?:\.(\d{4}))?$""")

private fun squash(s: String) = s.lowercase().replace(Regex("\\s+"), "")

private fun dateOf(word: String, today: LocalDate): String? {
    val w = word.lowercase()
    when (w) {
        "сегодня" -> return today.toString()
        "завтра" -> return today.plusDays(1).toString()
        "послезавтра" -> return today.plusDays(2).toString()
    }
    val wd = WEEKDAYS.indexOf(w)
    if (wd >= 0) {
        val ahead = ((wd + 1 - today.dayOfWeek.value + 7) % 7).let { if (it == 0) 7 else it }
        return today.plusDays(ahead.toLong()).toString()
    }
    val m = DATE.matchEntire(w) ?: return null
    val (d, mo, y) = m.destructured
    // No year: the next such day ("15.01" in December → next year; "29.02" → the next leap year, at most 8 years away).
    val years = if (y.isEmpty()) today.year..today.year + 8 else y.toInt()..y.toInt()
    return years.firstNotNullOfOrNull { year ->
        try { LocalDate.of(year, mo.toInt(), d.toInt()) } catch (_: DateTimeException) { null } // 31.02
            ?.takeIf { y.isNotEmpty() || it >= today }
    }?.toString()
}

fun parseQuick(text: String, projects: List<Pair<String, String>> = emptyList(), today: LocalDate = LocalDate.now()): Quick {
    var projectId: String? = null
    var priority: Priority? = null
    var due: String? = null
    val keep = mutableListOf<String>()
    for (word in text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }) {
        if (projectId == null && word.startsWith("#") && word.length > 1) {
            val q = squash(word.drop(1))
            val p = projects.firstOrNull { squash(it.second) == q } ?: projects.firstOrNull { squash(it.second).startsWith(q) }
            if (p != null) { projectId = p.first; continue }
        }
        if (priority == null && word.startsWith("!") && word.length >= 4) {
            val q = word.drop(1).lowercase()
            val hit = PRIORITY_WORDS.firstOrNull { it.first.startsWith(q) }
            if (hit != null) { priority = hit.second; continue }
        }
        if (due == null) {
            val d = dateOf(word, today)
            if (d != null) { due = d; continue }
        }
        keep += word
    }
    return Quick(keep.joinToString(" "), projectId, priority, due)
}
