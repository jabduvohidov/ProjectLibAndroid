package tj.jasurbek.projectlib.ui.forms

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Event
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import tj.jasurbek.projectlib.App
import androidx.compose.runtime.getValue
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import tj.jasurbek.projectlib.data.Attachment
import tj.jasurbek.projectlib.data.Idea
import tj.jasurbek.projectlib.data.DEFAULT_STATUSES
import tj.jasurbek.projectlib.data.StatusDef
import tj.jasurbek.projectlib.data.of
import tj.jasurbek.projectlib.data.Priority
import tj.jasurbek.projectlib.data.Repository.IdeaInput
import tj.jasurbek.projectlib.data.addDaysISO
import tj.jasurbek.projectlib.ui.common.StatusDot
import tj.jasurbek.projectlib.ui.common.formatDue
import tj.jasurbek.projectlib.ui.designsystem.DS
import tj.jasurbek.projectlib.ui.designsystem.DSBadge
import tj.jasurbek.projectlib.ui.designsystem.DSTone
import tj.jasurbek.projectlib.ui.designsystem.DSButton
import tj.jasurbek.projectlib.ui.designsystem.DSButtonVariant
import tj.jasurbek.projectlib.ui.designsystem.DSChip
import tj.jasurbek.projectlib.ui.designsystem.DSSpace
import tj.jasurbek.projectlib.ui.designsystem.DSTextField
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

private val DUE_PRESETS = listOf("Сегодня" to 0L, "Завтра" to 1L, "Через неделю" to 7L)

@Composable
fun IdeaFormSheet(
    initial: Idea?,
    onDismiss: () -> Unit,
    onSubmit: (IdeaInput) -> Unit,
    /** Status for a new idea (e.g. the kanban column it was added from). null = first column. */
    defaultStatus: String? = null,
    /** The project's columns. */
    columns: List<StatusDef> = DEFAULT_STATUSES,
) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var description by remember { mutableStateOf(initial?.description ?: "") }
    var status by remember { mutableStateOf(initial?.let { columns.of(it.status).id } ?: defaultStatus ?: columns.first().id) }
    var priority by remember { mutableStateOf(initial?.priority ?: Priority.None) }
    var dueDate by remember { mutableStateOf(initial?.dueDate ?: "") }
    var attachments by remember { mutableStateOf<List<Attachment>>(initial?.attachments ?: emptyList()) }
    var error by remember { mutableStateOf<String?>(null) }
    val uploads = remember { mutableIntStateOf(0) }

    FormSheet(
        title = if (initial != null) "Изменить идею" else "Новая идея",
        submitLabel = if (initial != null) "Сохранить" else "Добавить",
        onDismiss = onDismiss,
        submitEnabled = uploads.intValue == 0, // an image still on its way would be lost
        onSubmit = {
            if (title.isBlank()) { error = "Опишите идею в двух словах"; false }
            else { onSubmit(IdeaInput(title.trim(), description.trim(), status, priority, dueDate, attachments)); true }
        },
    ) {
        IdeaFields(
            title, { title = it; error = null }, error, description, { description = it },
            status, { status = it }, priority, { priority = it }, dueDate, { dueDate = it }, attachments, { attachments = it(attachments) }, columns, uploads,
        )
    }
}

/**
 * An existing idea, edited in place (web: IdeaPanel): every change is saved as you make it — text shortly after
 * typing stops and when the sheet closes, the rest at once. An empty title is never saved. [readOnly]: shown, not saved.
 */
@Composable
fun IdeaEditSheet(projectId: String, ideaId: String, columns: List<StatusDef>, readOnly: Boolean, onDismiss: () -> Unit, onDelete: ((Idea) -> Unit)? = null) {
    val repo = App.instance.repo
    val projects by repo.shownProjects.collectAsStateWithLifecycle()
    val idea = projects.find { it.id == projectId }?.ideas?.find { it.id == ideaId }
    var title by remember { mutableStateOf(idea?.title ?: "") }
    var description by remember { mutableStateOf(idea?.description ?: "") }
    val save = { change: (Idea) -> Idea -> if (!readOnly) repo.updateIdea(projectId, ideaId, change) }
    // Only a field typed in here is saved; the other one follows changes that arrive from other devices.
    var titleDirty by remember { mutableStateOf(false) }
    var descriptionDirty by remember { mutableStateOf(false) }
    val flush by rememberUpdatedState {
        val t = title.trim()
        val saveTitle = titleDirty && t.isNotEmpty()
        val saveDescription = descriptionDirty
        if (saveTitle) titleDirty = false
        if (saveDescription) descriptionDirty = false
        if (saveTitle || saveDescription) save {
            it.copy(title = if (saveTitle) t else it.title, description = if (saveDescription) description.trim() else it.description)
        }
    }
    LaunchedEffect(idea?.title) { idea?.title?.let { if (!titleDirty && it != title.trim()) title = it } }
    LaunchedEffect(idea?.description) { idea?.description?.let { if (!descriptionDirty && it != description.trim()) description = it } }
    LaunchedEffect(title, description) { delay(600); flush() }
    DisposableEffect(Unit) { onDispose { flush() } }
    LaunchedEffect(idea == null) { if (idea == null) onDismiss() } // deleted meanwhile (another device)
    if (idea == null) return

    FormSheet(title = if (readOnly) "Идея · только просмотр" else "Идея", submitLabel = null, onDismiss = onDismiss) {
        if (readOnly) IdeaDetails(idea, columns)
        else IdeaFields(
            title, { title = it; titleDirty = true }, null, description, { description = it; descriptionDirty = true },
            columns.of(idea.status).id, { s -> save { it.copy(status = s) } },
            idea.priority, { p -> save { it.copy(priority = p) } },
            idea.dueDate ?: "", { d -> save { it.copy(dueDate = d) } },
            idea.attachments ?: emptyList(), { change -> save { it.copy(attachments = change(it.attachments.orEmpty())) } }, columns,
        )
        if (!readOnly) Text("Изменения сохраняются автоматически", style = MaterialTheme.typography.bodySmall, color = DS.colors.textTertiary)
        if (!readOnly && onDelete != null) {
            tj.jasurbek.projectlib.ui.designsystem.DSButton("Удалить идею", { onDelete(idea) },
                variant = tj.jasurbek.projectlib.ui.designsystem.DSButtonVariant.Ghost, size = tj.jasurbek.projectlib.ui.designsystem.DSButtonSize.Sm,
                leadingIcon = Icons.Rounded.Delete)
        }
    }
}

/** View-only project: the whole idea, nothing to edit. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IdeaDetails(idea: Idea, columns: List<StatusDef>) {
    val col = columns.of(idea.status)
    Text(idea.title, style = MaterialTheme.typography.titleMedium, color = DS.colors.textPrimary)
    if (idea.description.isNotEmpty()) Text(idea.description, style = MaterialTheme.typography.bodyLarge, color = DS.colors.textSecondary)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(DSSpace.xs), verticalArrangement = Arrangement.spacedBy(DSSpace.xs)) {
        DSBadge(col.label, col.dsTone, dot = true)
        if (idea.priority != Priority.None) DSBadge("Приоритет: ${idea.priority.label}", idea.priority.tone)
        idea.dueDate?.takeIf { it.isNotEmpty() }?.let { DSBadge("Срок: ${formatDue(it)}", DSTone.Neutral) }
    }
    idea.attachments?.takeIf { it.isNotEmpty() }?.let { AttachmentThumbs(it) }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
private fun IdeaFields(
    title: String, onTitle: (String) -> Unit, titleError: String?,
    description: String, onDescription: (String) -> Unit,
    status: String, onStatus: (String) -> Unit,
    priority: Priority, onPriority: (Priority) -> Unit,
    dueDate: String, onDue: (String) -> Unit,
    attachments: List<Attachment>, onAttachments: ((List<Attachment>) -> List<Attachment>) -> Unit,
    columns: List<StatusDef>, uploads: MutableIntState = remember { mutableIntStateOf(0) },
) {
    var picking by remember { mutableStateOf(false) }
    DSTextField("Идея", title, { onTitle(it.take(300)) }, placeholder = "Например, тёмная тема", error = titleError)
    TextArea("Подробности", description, onDescription, placeholder = "Необязательно", maxLength = 1000)
    SelectField(
        "Статус", columns.of(status), columns,
        { if (it.excluded == true) "${it.label} · вне прогресса" else "${it.label} · ${it.percent}%" },
        { onStatus(it.id) }, leading = { StatusDot(it.dsTone) },
    )
    Column(verticalArrangement = Arrangement.spacedBy(DSSpace.sm)) {
        Text("Приоритет", style = MaterialTheme.typography.labelLarge, color = DS.colors.textSecondary)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(DSSpace.xs), verticalArrangement = Arrangement.spacedBy(DSSpace.xs)) {
            Priority.entries.forEach { p -> DSChip(p.label, selected = priority == p, soft = true, onClick = { onPriority(p) }) }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(DSSpace.sm)) {
        Text("Срок", style = MaterialTheme.typography.labelLarge, color = DS.colors.textSecondary)
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(MaterialTheme.shapes.medium).background(DS.colors.surface)
                .border(1.dp, DS.colors.borderStrong, MaterialTheme.shapes.medium).clickable { picking = true }.padding(horizontal = DSSpace.lg),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DSSpace.sm),
        ) {
            Icon(Icons.Rounded.Event, null, tint = DS.colors.textTertiary)
            Text(
                if (dueDate.isEmpty()) "Без срока" else formatDue(dueDate),
                style = MaterialTheme.typography.bodyLarge, color = if (dueDate.isEmpty()) DS.colors.textTertiary else DS.colors.textPrimary,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(DSSpace.xs), verticalArrangement = Arrangement.spacedBy(DSSpace.xs)) {
            DUE_PRESETS.forEach { (label, days) ->
                val d = addDaysISO(days)
                DSChip(label, selected = dueDate == d, soft = true, onClick = { onDue(d) })
            }
            if (dueDate.isNotEmpty()) DSChip("Без срока", selected = false, onClick = { onDue("") })
        }
    }
    AttachmentEditor(attachments, onAttachments, uploads)

    if (picking) {
        val initialMillis = runCatching { LocalDate.parse(dueDate).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli() }.getOrNull()
        val state = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                DSButton("Готово", {
                    state.selectedDateMillis?.let { onDue(Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()) }
                    picking = false
                }, variant = DSButtonVariant.Ghost)
            },
            dismissButton = { DSButton("Отмена", { picking = false }, variant = DSButtonVariant.Ghost) },
            shape = MaterialTheme.shapes.extraLarge,
            colors = DatePickerDefaults.colors(containerColor = DS.colors.surface),
        ) {
            DatePicker(state, colors = DatePickerDefaults.colors(containerColor = DS.colors.surface))
        }
    }
}
