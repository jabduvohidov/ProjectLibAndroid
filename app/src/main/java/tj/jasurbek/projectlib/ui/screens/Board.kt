package tj.jasurbek.projectlib.ui.screens

import android.content.ClipData
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import tj.jasurbek.projectlib.data.parseQuick
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import android.content.ClipDescription
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.stateDescription
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tj.jasurbek.projectlib.App
import tj.jasurbek.projectlib.data.Idea
import tj.jasurbek.projectlib.data.DEFAULT_STATUSES
import tj.jasurbek.projectlib.data.Project
import tj.jasurbek.projectlib.data.StatusDef
import tj.jasurbek.projectlib.data.of
import tj.jasurbek.projectlib.ui.common.LocalToast
import tj.jasurbek.projectlib.ui.designsystem.DSTone
import tj.jasurbek.projectlib.data.Priority
import tj.jasurbek.projectlib.data.byPriorityThenOrder
import tj.jasurbek.projectlib.ui.common.PriorityPicker
import tj.jasurbek.projectlib.data.dueState
import tj.jasurbek.projectlib.ui.common.DueBadge
import tj.jasurbek.projectlib.ui.common.StatusDot
import tj.jasurbek.projectlib.ui.designsystem.DS
import tj.jasurbek.projectlib.ui.designsystem.DSBadge
import tj.jasurbek.projectlib.ui.designsystem.DSSpace

data class BoardItem(
    val projectId: String, val idea: Idea, val projectName: String? = null, val readOnly: Boolean = false,
    /** The idea's project columns. */
    val columns: List<StatusDef> = DEFAULT_STATUSES,
)

data class BoardCol(val key: String, val name: String, val tone: DSTone)

/** Which columns the board shows and how cards map to them (port of projectBoard / mergedBoard in Board.tsx). */
class BoardSpec(
    val columns: List<BoardCol>,
    val keyOf: (BoardItem) -> String,
    /** Status id of the item's project for a column, or null if that project has no such column. */
    val statusFor: (BoardItem, String) -> String?,
)

/** One project's board: its own columns, keyed by status id. */
fun projectBoard(p: Project) = BoardSpec(
    p.columns.map { BoardCol(it.id, it.name, it.dsTone) },
    keyOf = { it.columns.of(it.idea.status).id },
    statusFor = { _, key -> key },
)

private fun nameKey(name: String) = name.trim().lowercase()

/** Several projects: columns merged by name, ordered by progress percent; a card only goes to a column its project has. */
fun mergedBoard(projects: List<Project>): BoardSpec {
    val seen = LinkedHashMap<String, Pair<StatusDef, Int>>()
    var seq = 0
    projects.forEach { p -> p.columns.forEach { s -> seen.getOrPut(nameKey(s.name)) { s to seq++ } } }
    val cols = seen.values.sortedWith(compareBy({ if (it.first.excluded == true) 101 else it.first.percent }, { it.second }))
        .map { (s, _) -> BoardCol(nameKey(s.name), s.name, s.dsTone) }
    return BoardSpec(
        cols,
        keyOf = { nameKey(it.columns.of(it.idea.status).name) },
        statusFor = { item, key -> item.columns.firstOrNull { nameKey(it.name) == key }?.id },
    )
}

private const val MIME = "application/x-projectlib-idea"

/**
 * Kanban board: the project's columns (or several projects' columns merged by name), scrolling sideways. Long-press a card and drag it to another
 * column or between cards; dropping saves {status, order} — synced like any edit (port of Board.tsx).
 * Screen readers get "Переместить в …" actions on every card instead of dragging.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IdeaBoard(
    items: List<BoardItem>, spec: BoardSpec, onEdit: (BoardItem) -> Unit, onAdd: ((String) -> Unit)? = null, onConfigure: (() -> Unit)? = null,
    /** With it, "+" opens a one-line field at the top of the column (quick capture, data/QuickAdd.kt) instead of [onAdd]. */
    onQuickAdd: ((key: String, text: String) -> Unit)? = null,
) {
    val repo = App.instance.repo
    val toast = LocalToast.current
    val byId = items.associateBy { it.idea.id }
    val keys = spec.columns.map { it.key }.toSet()
    val columns = spec.columns.associate { c ->
        c.key to items.filter { val k = spec.keyOf(it); k == c.key || (k !in keys && c == spec.columns.first()) }
            .sortedWith(compareBy(byPriorityThenOrder) { it.idea })
    }
    // Card positions in root coordinates, to find where between the cards a drop lands.
    val cardBounds = remember { mutableStateMapOf<String, ClosedFloatingPointRange<Float>>() }

    fun move(id: String, to: String, dropY: Float?) {
        val item = byId[id] ?: return
        if (item.readOnly) return
        val status = spec.statusFor(item, to) ?: run {
            toast("В проекте «${item.projectName ?: "этой идеи"}» нет колонки «${spec.columns.firstOrNull { it.key == to }?.name ?: ""}»")
            return
        }
        val target = columns.getValue(to).filter { it.idea.id != id }
        val index = if (dropY == null) target.size
        else target.indexOfFirst { t -> cardBounds[t.idea.id]?.let { dropY < (it.start + it.endInclusive) / 2 } ?: false }.let { if (it < 0) target.size else it }
        // Columns sort by priority first, so only neighbours of the same priority define the manual position.
        val same = { t: BoardItem? -> t?.takeIf { it.idea.priority.rank == item.idea.priority.rank } }
        val prev = if (dropY == null) target.lastOrNull { same(it) != null } else same(target.getOrNull(index - 1))
        val next = if (dropY == null) null else same(target.getOrNull(index))
        val order = if (prev == null && next == null) item.idea.sortOrder else between(prev?.idea?.sortOrder, next?.idea?.sortOrder)
        repo.updateIdea(item.projectId, id) { it.copy(status = status, order = order) }
    }

    // Linear-style "hidden columns": empty columns fold into a compact list after the board (web: projectlib.board.hideEmpty).
    val settings by App.instance.settings.state.collectAsStateWithLifecycle()
    val hidden = if (settings.hideEmptyColumns) spec.columns.filter { columns.getValue(it.key).isEmpty() } else emptyList()

    Column(verticalArrangement = Arrangement.spacedBy(DSSpace.sm)) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(DSSpace.md),
    ) {
        spec.columns.filter { it !in hidden }.forEach { col ->
            BoardColumn(
                col, spec.columns, columns.getValue(col.key), cardBounds, onEdit, onAdd, onQuickAdd,
                onDrop = { id, y -> move(id, col.key, y) },
                onMove = { id, to -> move(id, to, null) },
            )
        }
        if (hidden.isNotEmpty()) HiddenColumns(hidden, onAdd, onDrop = { id, to -> move(id, to, null) })
        // Trailing tile (web: "Колонки и проценты…" after the last column) — only for editors of one project.
        if (onConfigure != null) {
            val shape = MaterialTheme.shapes.large
            Column(
                Modifier.width(160.dp).heightIn(min = 160.dp).clip(shape).border(1.dp, DS.colors.border, shape)
                    .clickable(onClick = onConfigure).padding(DSSpace.lg),
                verticalArrangement = Arrangement.spacedBy(DSSpace.sm, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Icon(Icons.Rounded.ViewColumn, null, tint = DS.colors.textTertiary)
                Text("Колонки и проценты…", style = MaterialTheme.typography.labelLarge, color = DS.colors.textSecondary,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
    }
    }
}

/** Collapsible "Скрытые колонки" panel; each row is still a drop target, so a card can be moved into an empty column. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HiddenColumns(cols: List<BoardCol>, onAdd: ((String) -> Unit)?, onDrop: (id: String, to: String) -> Unit) {
    var open by remember { mutableStateOf(true) }
    Column(Modifier.width(232.dp), verticalArrangement = Arrangement.spacedBy(DSSpace.xxs)) {
        Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { open = !open }
                .semantics { stateDescription = if (open) "Развёрнуто" else "Свёрнуто" }
                .padding(horizontal = DSSpace.sm, vertical = DSSpace.sm),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DSSpace.xs),
        ) {
            Text("Скрытые колонки", style = MaterialTheme.typography.labelLarge, color = DS.colors.textSecondary, modifier = Modifier.weight(1f))
            Icon(Icons.Rounded.KeyboardArrowDown, null, tint = DS.colors.textTertiary,
                modifier = Modifier.size(18.dp).graphicsLayer { rotationZ = if (open) 0f else -90f })
        }
        if (open) cols.forEach { col -> androidx.compose.runtime.key(col.key) { HiddenRow(col, onAdd, onDrop) } }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HiddenRow(col: BoardCol, onAdd: ((String) -> Unit)?, onDrop: (id: String, to: String) -> Unit) {
    var over by remember { mutableStateOf(false) }
    val drop by rememberUpdatedState(onDrop) // the target is remembered, the board's data is not
    val target = remember(col.key) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { over = true }
            override fun onExited(event: DragAndDropEvent) { over = false }
            override fun onEnded(event: DragAndDropEvent) { over = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                over = false
                val id = event.toAndroidDragEvent().clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString() ?: return false
                drop(id, col.key)
                return true
            }
        }
    }
    val shape = MaterialTheme.shapes.small
    Row(
        Modifier.fillMaxWidth().heightIn(min = 44.dp).clip(shape)
            .background(if (over) DS.colors.accentSubtle else DS.colors.fill.copy(alpha = 0.5f))
            .border(1.dp, if (over) DS.colors.accent else androidx.compose.ui.graphics.Color.Transparent, shape)
            .dragAndDropTarget(shouldStartDragAndDrop = { it.mimeTypes().contains(MIME) }, target = target)
            .padding(start = DSSpace.md),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DSSpace.sm),
    ) {
        StatusDot(col.tone)
        Text(col.name, style = MaterialTheme.typography.bodyMedium, color = DS.colors.textPrimary, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        Text("0", style = MaterialTheme.typography.labelLarge, color = DS.colors.textTertiary)
        if (onAdd != null) {
            tj.jasurbek.projectlib.ui.common.ContentIconButton(Icons.Rounded.Add, "Добавить идею в «${col.name}»") { onAdd(col.key) }
        } else Box(Modifier.size(DSSpace.sm))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BoardColumn(
    status: BoardCol,
    all: List<BoardCol>,
    cards: List<BoardItem>,
    cardBounds: MutableMap<String, ClosedFloatingPointRange<Float>>,
    onEdit: (BoardItem) -> Unit,
    onAdd: ((String) -> Unit)?,
    onQuickAdd: ((String, String) -> Unit)?,
    onDrop: (id: String, y: Float) -> Unit,
    onMove: (id: String, to: String) -> Unit,
) {
    var over by remember { mutableStateOf(false) }
    var adding by remember { mutableStateOf(false) }
    val drop by rememberUpdatedState(onDrop) // the target is remembered, the board's data is not
    val target = remember(status.key) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) { over = true }
            override fun onExited(event: DragAndDropEvent) { over = false }
            override fun onEnded(event: DragAndDropEvent) { over = false }
            override fun onDrop(event: DragAndDropEvent): Boolean {
                over = false
                val e = event.toAndroidDragEvent()
                val id = e.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.text?.toString() ?: return false
                drop(id, e.y)
                return true
            }
        }
    }
    val shape = MaterialTheme.shapes.large
    Column(
        Modifier.width(272.dp).heightIn(min = 160.dp).clip(shape)
            .background(if (over) DS.colors.accentSubtle else DS.colors.fill.copy(alpha = 0.5f))
            .border(1.dp, if (over) DS.colors.accent else DS.colors.border, shape)
            .dragAndDropTarget(shouldStartDragAndDrop = { it.mimeTypes().contains(MIME) }, target = target)
            .padding(DSSpace.sm),
        verticalArrangement = Arrangement.spacedBy(DSSpace.sm),
    ) {
        Row(Modifier.fillMaxWidth().padding(start = DSSpace.sm), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(DSSpace.sm)) {
            StatusDot(status.tone)
            Text(status.name, style = MaterialTheme.typography.labelLarge, color = DS.colors.textPrimary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${cards.size}", style = MaterialTheme.typography.labelLarge, color = DS.colors.textTertiary, modifier = Modifier.weight(1f))
            if (onAdd != null || onQuickAdd != null) {
                tj.jasurbek.projectlib.ui.common.ContentIconButton(Icons.Rounded.Add, "Добавить идею в «${status.name}»") {
                    if (onQuickAdd != null) adding = true else onAdd!!(status.key)
                }
            } else Box(Modifier.size(36.dp))
        }
        if (adding && onQuickAdd != null) QuickAddField("Новая идея в «${status.name}»", { onQuickAdd(status.key, it) }, { adding = false })
        if (cards.isEmpty()) {
            Text(
                "Перетащите сюда", style = MaterialTheme.typography.bodySmall, color = DS.colors.textTertiary,
                modifier = Modifier.fillMaxWidth().padding(vertical = DSSpace.xl), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
        }
        cards.forEach { item -> androidx.compose.runtime.key(item.projectId, item.idea.id) {
            BoardCard(item, all.filter { it.key != status.key }, onClick = { onEdit(item) }, onMove = { to -> onMove(item.idea.id, to) },
                modifier = Modifier.onGloballyPositioned { c ->
                    // Not boundsInRoot(): it is clipped, cards scrolled off screen would all report 0.
                    val top = c.positionInRoot().y
                    cardBounds[item.idea.id] = top..(top + c.size.height)
                })
        } }
    }
}

/** One-line field at the top of a column: Done adds and stays open for the next idea; leaving it empty closes it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickAddField(label: String, onAdd: (String) -> Unit, onClose: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val q = parseQuick(text)
    fun submit() { if (q.title.isNotEmpty()) { onAdd(text); text = "" } else onClose() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Column(verticalArrangement = Arrangement.spacedBy(DSSpace.xs)) {
        OutlinedTextField(
            value = text, onValueChange = { if (it.length <= 300) text = it }, singleLine = true,
            placeholder = { Text("Идея… !высокий завтра", color = DS.colors.textTertiary) },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { submit() }),
            shape = MaterialTheme.shapes.medium, textStyle = MaterialTheme.typography.bodyMedium,
            colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = DS.colors.surface, unfocusedContainerColor = DS.colors.surface,
                focusedBorderColor = DS.colors.accent, unfocusedBorderColor = DS.colors.borderStrong),
            modifier = Modifier.fillMaxWidth().focusRequester(focus).semantics { contentDescription = label }
                // Hardware keyboard Enter (emulator, Chromebook) — the IME action alone doesn't fire for it.
                .onPreviewKeyEvent { if (it.key == Key.Enter && it.type == KeyEventType.KeyUp) { submit(); true } else it.key == Key.Enter }
                .onFocusChanged { if (focused && !it.isFocused && text.isBlank()) onClose(); focused = it.isFocused },
        )
        if (q.priority != null || q.dueDate != null) FlowRow(horizontalArrangement = Arrangement.spacedBy(DSSpace.xs)) {
            q.priority?.let { DSBadge(it.label, it.tone) }
            q.dueDate?.let { DSBadge("Срок: ${tj.jasurbek.projectlib.ui.common.formatDue(it)}", DSTone.Neutral) }
        }
    }
}

@Suppress("DEPRECATION")
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
private fun BoardCard(item: BoardItem, others: List<BoardCol>, onClick: () -> Unit, onMove: (String) -> Unit, modifier: Modifier = Modifier) {
    val idea = item.idea
    val haptics = LocalHapticFeedback.current
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier.fillMaxWidth().clip(shape).background(DS.colors.surface).border(1.dp, DS.colors.border, shape)
            // One gesture detector for both: tap opens the idea, long press starts dragging it.
            // (A separate .clickable consumes the press and the long press never fires.)
            // View-only projects: the card opens for reading and can't be moved.
            .then(if (item.readOnly) Modifier.clickable(onClick = onClick) else Modifier.dragAndDropSource(block = {
                detectTapGestures(
                    onTap = { onClick() },
                    onLongPress = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        startTransfer(DragAndDropTransferData(ClipData(ClipDescription(idea.title, arrayOf(MIME)), ClipData.Item(idea.id))))
                    },
                )
            }))
            .semantics {
                if (item.readOnly) return@semantics
                role = Role.Button
                onClick(label = "Изменить") { onClick(); true }
                customActions = others.map { s ->
                    CustomAccessibilityAction("Переместить в «${s.name}»") { onMove(s.key); true }
                }
            }
            .padding(DSSpace.md),
        verticalArrangement = Arrangement.spacedBy(DSSpace.xs),
    ) {
        if (item.projectName != null) Text(item.projectName, style = MaterialTheme.typography.labelMedium, color = DS.colors.accentText, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(idea.title, style = MaterialTheme.typography.bodyMedium, color = DS.colors.textPrimary, maxLines = 4, overflow = TextOverflow.Ellipsis)
        val atts = idea.attachments?.size ?: 0
        if (idea.dueState(item.columns) != null || idea.priority != Priority.None || !item.readOnly || atts > 0) {
            FlowRow(Modifier.padding(top = DSSpace.xs), horizontalArrangement = Arrangement.spacedBy(DSSpace.xs), verticalArrangement = Arrangement.spacedBy(DSSpace.xs),
                itemVerticalAlignment = Alignment.CenterVertically) {
                PriorityPicker(idea.priority, onChange = if (item.readOnly) null else { p -> App.instance.repo.updateIdea(item.projectId, idea.id) { it.copy(priority = p) } })
                DueBadge(idea, item.columns)
                if (atts > 0) Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.AttachFile, "Вложения", tint = DS.colors.textTertiary, modifier = Modifier.size(14.dp))
                    Text("$atts", style = MaterialTheme.typography.labelMedium, color = DS.colors.textTertiary)
                }
            }
        }
    }
}

