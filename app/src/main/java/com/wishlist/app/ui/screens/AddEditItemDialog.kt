package com.wishlist.app.ui.screens

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.AddTask
import androidx.compose.material.icons.filled.PersonAddAlt
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.wishlist.app.data.ArcItem
import com.wishlist.app.data.CategoryColorPref
import com.wishlist.app.data.SubItem
import com.wishlist.app.share.addToCalendar
import com.wishlist.app.share.rememberContactEmailPicker
import com.wishlist.app.share.sendToTaskApp
import com.wishlist.app.tasks.GoogleTasksSender
import com.wishlist.app.tasks.TasksUnavailable
import com.wishlist.app.ui.ArcViewModel
import com.wishlist.app.ui.components.DateField
import com.wishlist.app.ui.components.DateOnlyPicker
import com.wishlist.app.ui.components.MonthEndChips
import com.wishlist.app.ui.theme.CATEGORY_PALETTE
import com.wishlist.app.ui.theme.categoryColor
import com.wishlist.app.ui.theme.paletteIndexFor
import com.wishlist.app.util.formatDate
import com.wishlist.app.util.todayStartOfDayMillis
import kotlinx.coroutines.launch

/**
 * 세부항목 text, two points smaller than the 16sp a text field normally uses: a dialog holds a whole
 * list of them, and the extra room per row is worth more than the size.
 */
private val SUB_ITEM_TEXT_STYLE = TextStyle(fontSize = 14.sp)

/**
 * The 항목 editor, and the only place completion and deletion happen. Field order follows the way an
 * item is actually filled in: 할 일 → 우선순위 → 최종 종료일 → 세부항목 → 분류 → 메모, with 시작일 and
 * 완료 at the end where they're rarely touched.
 */
@Composable
fun AddEditItemDialog(
    viewModel: ArcViewModel,
    majorCategorySuggestions: List<String>,
    categoryColors: List<CategoryColorPref>,
    /** Every 할 일, offered when a 세부항목 is linked to one instead of being typed out. */
    linkCandidates: List<ArcItem>,
    /** What 완료항목 숨기기 is set to for the table; the editor's own toggle starts there. */
    hideCompletedSubItems: Boolean,
    /** The signed-in account, which decides whether a shared 할 일 is this user's to administer. */
    myUid: String,
    editingItem: ArcItem?,
    onDismiss: () -> Unit,
    onSave: (ArcItem) -> Unit,
    onDelete: (ArcItem) -> Unit,
    /**
     * Shares the 할 일 as edited with another account. The item is passed rather than read back from
     * the list because sharing writes the whole document: going through the form means edits made
     * in this sitting are saved by the same write instead of being left behind.
     */
    onShare: (ArcItem, String) -> Unit,
    onUnshare: (ArcItem) -> Unit,
    /** Sends one 세부항목 of the 할 일 as edited to another account, by index into its steps. */
    onSendSubItem: (ArcItem, Int, String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val googleTasks = remember(context) { GoogleTasksSender(context) }

    /**
     * Writes straight into the signed-in account's own Google Tasks, where the 할 일 앱으로 보내기
     * button next to it opens the share sheet. One tap, no chooser, and nothing to install.
     */
    val sendToGoogleTasks: (String, String?, Long?) -> Unit = { taskTitle, notes, due ->
        scope.launch {
            val result = googleTasks.send(taskTitle, notes, due)
            val failure = result.exceptionOrNull()
            val message = when {
                failure == null -> "Google Tasks에 추가했습니다."
                failure is TasksUnavailable -> failure.message.orEmpty()
                else -> "Google Tasks에 추가하지 못했습니다: ${failure.message}"
            }
            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        }
    }

    var title by remember { mutableStateOf(editingItem?.title.orEmpty()) }
    var memo by remember { mutableStateOf(editingItem?.memo.orEmpty()) }
    var majorCategory by remember { mutableStateOf(editingItem?.majorCategory.orEmpty()) }
    var minorCategory by remember { mutableStateOf(editingItem?.minorCategory.orEmpty()) }
    var startedAt by remember { mutableStateOf(editingItem?.startedAt ?: todayStartOfDayMillis()) }
    var endDate by remember { mutableStateOf(editingItem?.endDate) }
    var isDone by remember { mutableStateOf(editingItem?.isDone ?: false) }
    var priority by remember { mutableIntStateOf(editingItem?.priority ?: ArcItem.DEFAULT_PRIORITY) }
    // A 세부항목 with no date of its own starts from its parent 항목's 최종 종료일, so the table has a
    // real 완료예정일 to sort by instead of an empty cell. It stays editable per 세부항목.
    val subItems = remember {
        mutableStateListOf<SubItem>().apply {
            addAll(
                editingItem?.subItems.orEmpty().map { sub ->
                    if (sub.endDate == null) sub.copy(endDate = editingItem?.endDate) else sub
                },
            )
        }
    }
    var newSubItemTitle by remember { mutableStateOf("") }
    var showLinkPicker by remember { mutableStateOf(false) }
    var showSharePicker by remember { mutableStateOf(false) }
    var sendingSubItem by remember { mutableStateOf<Int?>(null) }
    // Opens wherever 완료항목 숨기기 is set for the table, so the editor shows what the person is
    // already looking at — and can be flipped for this one edit without changing that setting.
    var hideDoneSubItems by remember { mutableStateOf(hideCompletedSubItems) }

    /** Remove-then-insert, which is how a snapshot list is reordered in place. */
    val moveSubItem: (Int, Int) -> Unit = { from, to -> subItems.add(to, subItems.removeAt(from)) }

    /** Setting the 항목's date also fills in any 세부항목 that still has none. */
    val setItemEndDate: (Long?) -> Unit = { value ->
        endDate = value
        if (value != null) {
            // Indices rather than forEach: writing back into the list while iterating it would trip
            // the snapshot list's concurrent-modification check.
            for (index in subItems.indices) {
                val sub = subItems[index]
                if (sub.endDate == null) subItems[index] = sub.copy(endDate = value)
            }
        }
    }

    val minorSuggestions by if (majorCategory.isNotBlank()) {
        viewModel.observeMinorCategories(majorCategory).collectAsStateWithLifecycle(initialValue = emptyList())
    } else {
        remember { mutableStateOf(emptyList<String>()) }
    }

    val isNewItem = editingItem?.id.isNullOrBlank()

    // Fixed once: a new item's rank is its creation time, and re-reading the clock would make the
    // item look edited every time the form is compared against its starting state.
    val position = remember { editingItem?.position?.takeIf { it > 0 } ?: System.currentTimeMillis() }

    fun edited() = ArcItem(
        id = editingItem?.id ?: "",
        title = title.trim(),
        memo = memo.trim().ifBlank { null },
        subItems = subItems.filter { it.title.isNotBlank() },
        majorCategory = majorCategory.trim().ifBlank { null },
        minorCategory = minorCategory.trim().ifBlank { null },
        startedAt = startedAt,
        endDate = endDate,
        isDone = isDone,
        priority = priority,
        position = position,
        // Carried through untouched: this map is written as the whole document, so dropping them
        // would move a shared 할 일 back into this account's own subtree and end the share.
        ownerUid = editingItem?.ownerUid ?: "",
        members = editingItem?.members ?: emptyList(),
    )

    // The form as it stood when it opened. Comparing against this — rather than against the stored
    // item — means the 세부항목 date prefill above doesn't count as an edit the user made.
    val opened = remember { edited() }
    var askBeforeLeaving by remember { mutableStateOf(false) }

    /** Back, 취소 and tapping outside all come through here so nothing is lost silently. */
    val requestDismiss = {
        if (edited() == opened) onDismiss() else askBeforeLeaving = true
    }

    Dialog(onDismissRequest = requestDismiss) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(
                modifier = Modifier
                    .padding(20.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        // A draft from another app's share arrives as an item with no id yet, so
                        // it's the id — not the presence of an item — that says whether this is new.
                        text = if (isNewItem) "새 할 일" else "할 일 수정",
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
                    // Hands the 항목 to a to-do app. Up here rather than beside 캘린더 등록 because
                    // that button belongs to 최종 종료일 and only appears once a date is set, while a
                    // 할 일 needs nothing but its name to be worth sending.
                    IconButton(
                        enabled = title.isNotBlank(),
                        onClick = {
                            context.sendToTaskApp(
                                title = title.trim(),
                                memo = memo.trim().ifBlank { null },
                                dateMillis = endDate,
                            )
                        },
                    ) {
                        Icon(Icons.Filled.Share, contentDescription = "할 일 앱으로 보내기")
                    }
                    IconButton(
                        enabled = title.isNotBlank(),
                        onClick = {
                            sendToGoogleTasks(title.trim(), memo.trim().ifBlank { null }, endDate)
                        },
                    ) {
                        Icon(Icons.Filled.AddTask, contentDescription = "Google Tasks에 추가")
                    }
                }
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("할 일") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                )
                Spacer(Modifier.height(12.dp))

                Text("우선순위", style = MaterialTheme.typography.labelSmall)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ArcItem.PRIORITIES.forEach { value ->
                        FilterChip(
                            selected = priority == value,
                            onClick = { priority = value },
                            // Words, not P1/P2/P3 — the same labels the list shows.
                            label = { Text(priorityLabel(value)) },
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))

                // 최종 종료일 is the date the whole item is meant to be finished by, which is what
                // 남은날짜 counts down to. Whether it's actually finished is the 완료 checkbox below.
                DateField(
                    label = "최종 종료일 (목표일)",
                    epochMillis = endDate,
                    emptyLabel = "지정 안 됨 (탭하여 선택)",
                    onValueChange = setItemEndDate,
                    trailingContent = {
                        if (endDate != null) {
                            TextButton(onClick = { endDate = null }) { Text("지우기") }
                            // Opens the calendar app's new-event screen filled in; the user picks
                            // which calendar and confirms, so Arc needs no calendar permission.
                            TextButton(
                                enabled = title.isNotBlank(),
                                onClick = {
                                    context.addToCalendar(
                                        title = title.trim(),
                                        description = memo.trim(),
                                        dateMillis = endDate!!,
                                    )
                                },
                            ) { Text("캘린더 등록") }
                        }
                    },
                )
                MonthEndChips(selected = endDate, onSelect = setItemEndDate)
                Spacer(Modifier.height(16.dp))

                // Hiding only changes what is drawn here. Every row keeps its real index into
                // subItems, so a hidden step is still saved, and the arrows step between visible
                // neighbours — moving past a hidden step would otherwise look like nothing happened.
                val shown = subItems.indices.filter { !hideDoneSubItems || !subItems[it].done }
                val buried = subItems.size - shown.size

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("세부항목", style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.width(8.dp))
                    if (buried > 0) {
                        Text(
                            text = "완료 ${buried}개 숨김",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = "완료 숨기기",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Checkbox(
                        checked = hideDoneSubItems,
                        onCheckedChange = { hideDoneSubItems = it },
                    )
                }

                shown.forEachIndexed { position, index ->
                    SubItemEditor(
                        subItem = subItems[index],
                        parentTitle = title,
                        // A linked step shows the 완료 of the 할 일 it stands for; its own flag is
                        // not what the table reads either.
                        linkedDone = subItems[index].linkedItemId
                            ?.let { id -> linkCandidates.firstOrNull { it.id == id }?.isDone },
                        // Sending needs a 할 일 that exists to hang the link on, and a step that is
                        // not already standing for one.
                        onSend = if (!isNewItem && subItems[index].linkedItemId == null) {
                            ({ sendingSubItem = index })
                        } else {
                            null
                        },
                        onGoogleTasks = sendToGoogleTasks,
                        onChange = { subItems[index] = it },
                        onRemove = { subItems.removeAt(index) },
                        // Stored order is the order the table shows these under their 항목, so
                        // moving one here moves it everywhere. Null at the ends greys the arrow.
                        onMoveUp = if (position > 0) ({ moveSubItem(index, shown[position - 1]) }) else null,
                        onMoveDown = if (position < shown.lastIndex) {
                            ({ moveSubItem(index, shown[position + 1]) })
                        } else {
                            null
                        },
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = newSubItemTitle,
                        onValueChange = { newSubItemTitle = it },
                        // Label style left alone so it still shrinks when the field is focused.
                        label = { Text("세부항목 추가") },
                        modifier = Modifier.weight(1f),
                        singleLine = true,
                        textStyle = SUB_ITEM_TEXT_STYLE,
                    )
                    IconButton(
                        enabled = newSubItemTitle.isNotBlank(),
                        onClick = {
                            // Starts from the 항목's 최종 종료일 and appears with its own 월말 chips
                            // right above this field, so a different date is one more tap away.
                            subItems.add(SubItem(title = newSubItemTitle.trim(), endDate = endDate))
                            newSubItemTitle = ""
                        },
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "세부항목 추가")
                    }
                    // Links the step to a 할 일 that already exists instead of naming a new step.
                    IconButton(onClick = { showLinkPicker = true }) {
                        Icon(Icons.Filled.Link, contentDescription = "할 일 연결")
                    }
                }
                Spacer(Modifier.height(16.dp))

                // 대분류 | 중분류 on one line: both are free text, with everything already used
                // available from the dropdown.
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CategoryField(
                        label = "대분류",
                        value = majorCategory,
                        options = majorCategorySuggestions,
                        colorFor = { categoryColor(it, null, categoryColors) },
                        onValueChange = { majorCategory = it },
                        modifier = Modifier.weight(1f),
                    )
                    CategoryField(
                        label = "중분류",
                        value = minorCategory,
                        options = minorSuggestions,
                        colorFor = { categoryColor(majorCategory, it, categoryColors) },
                        onValueChange = { minorCategory = it },
                        modifier = Modifier.weight(1f),
                    )
                }

                // Colors belong to the category, not to this item, so they're applied the moment
                // they're tapped rather than waiting for 저장 — the same 대분류 in every other item
                // changes with it.
                if (majorCategory.isNotBlank()) {
                    ColorPickerRow(
                        label = "대분류 색",
                        selectedIndex = categoryColors.paletteIndexFor(majorCategory.trim(), null),
                        onSelect = { viewModel.setCategoryColor(majorCategory.trim(), null, it) },
                    )
                }
                if (majorCategory.isNotBlank() && minorCategory.isNotBlank()) {
                    ColorPickerRow(
                        label = "중분류 색",
                        selectedIndex = categoryColors.paletteIndexFor(
                            majorCategory.trim(),
                            minorCategory.trim(),
                        ),
                        onSelect = {
                            viewModel.setCategoryColor(majorCategory.trim(), minorCategory.trim(), it)
                        },
                    )
                }
                Spacer(Modifier.height(12.dp))

                OutlinedTextField(
                    value = memo,
                    onValueChange = { memo = it },
                    label = { Text("메모") },
                    modifier = Modifier.fillMaxWidth(),
                    minLines = 2,
                    maxLines = 5,
                )
                Spacer(Modifier.height(16.dp))

                DateField(
                    label = "시작일",
                    epochMillis = startedAt,
                    onValueChange = { startedAt = it },
                )
                Spacer(Modifier.height(8.dp))

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = isDone, onCheckedChange = { isDone = it })
                    Text("완료")
                }

                // Sharing needs a document to share, so it waits until the 할 일 has been saved once.
                if (editingItem != null && !isNewItem) {
                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(12.dp))

                    val others = editingItem.members.filter { it != myUid }
                    val mine = editingItem.isOwnedBy(myUid)
                    Text("공유", style = MaterialTheme.typography.titleSmall)
                    Text(
                        text = when {
                            !editingItem.isShared -> "나만 보는 할 일입니다."
                            !mine -> "다른 사람이 나와 공유한 할 일입니다. 내용은 함께 고칠 수 있습니다."
                            others.isEmpty() -> "공유 중이지만 상대가 모두 나갔습니다."
                            else -> "다른 ${others.size}명과 공유 중입니다. 서로의 체크가 바로 반영됩니다."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    // Enough of each uid to recognise, since that is all the owner has to go on when
                    // checking they shared with the person they meant to.
                    if (mine) {
                        others.forEach { member ->
                            Text(
                                text = "· ${member.take(12)}…",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (mine) {
                            TextButton(onClick = { showSharePicker = true }) { Text("사람 추가") }
                        }
                        if (editingItem.isShared) {
                            TextButton(onClick = { onUnshare(edited()) }) {
                                Text(if (mine) "공유 중단" else "공유에서 나가기")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End,
                ) {
                    // A guest can edit a shared 할 일 but not delete it: it is not theirs to take
                    // away from everyone, and Firestore would reject the write anyway.
                    if (editingItem != null && !isNewItem && editingItem.isOwnedBy(myUid)) {
                        TextButton(onClick = { onDelete(editingItem) }) { Text("삭제") }
                        Spacer(Modifier.width(8.dp))
                    }
                    TextButton(onClick = requestDismiss) { Text("취소") }
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        enabled = title.isNotBlank(),
                        onClick = { onSave(edited()) },
                    ) { Text("저장") }
                }
            }
        }
    }

    if (showLinkPicker) {
        LinkPicker(
            // Linking an item to itself would make a loop with nowhere to go back to.
            candidates = linkCandidates.filter { it.id != editingItem?.id },
            onPick = { picked ->
                // The name is copied so the row still reads sensibly before the target loads, or
                // after it is deleted; the id is what actually opens it.
                subItems.add(
                    SubItem(title = picked.title, endDate = picked.endDate ?: endDate, linkedItemId = picked.id),
                )
                showLinkPicker = false
            },
            onDismiss = { showLinkPicker = false },
        )
    }

    if (showSharePicker && editingItem != null) {
        SharePicker(
            heading = "공유할 사람",
            myUid = myUid,
            onShare = { withUid ->
                showSharePicker = false
                onShare(edited(), withUid)
            },
            onDismiss = { showSharePicker = false },
        )
    }

    sendingSubItem?.let { index ->
        SharePicker(
            heading = "이 세부항목을 보낼 사람",
            myUid = myUid,
            onShare = { withUid ->
                sendingSubItem = null
                // Closes with it: the write replaces this 할 일's document, so an editor left open
                // would save a copy with no link in it the next time 저장 was pressed.
                onSendSubItem(edited(), index, withUid)
            },
            onDismiss = { sendingSubItem = null },
        )
    }

    // Declared after the editor so this window sits on top of it.
    if (askBeforeLeaving) {
        AlertDialog(
            // Dismissing the question itself means "keep editing".
            onDismissRequest = { askBeforeLeaving = false },
            title = { Text("변경사항을 저장할까요?") },
            text = { Text("저장하지 않으면 수정한 내용이 사라집니다.") },
            confirmButton = {
                TextButton(
                    enabled = title.isNotBlank(),
                    onClick = { onSave(edited()) },
                ) { Text("저장") }
            },
            dismissButton = {
                TextButton(onClick = onDismiss) { Text("저장 안 함") }
            },
        )
    }
}

/** "생일 준비 - 장보기": a 세부항목 handed to another app carries its 항목 along for context. */
private fun handoffTitle(parentTitle: String, subItemTitle: String): String =
    listOf(parentTitle.trim(), subItemTitle.trim())
        .filter { it.isNotBlank() }
        .joinToString(" - ")

/**
 * One 세부항목, kept to two lines however many of them the 항목 has:
 *
 *     [✓] 항목이름                       [✕]
 *     26.08.31  월말  8말  9말  A말  B말  [✕]
 *
 * The second line scrolls sideways, so the date button, the 월말 shortcuts and the clear button
 * share it instead of stacking into a block per 세부항목.
 */
@Composable
private fun SubItemEditor(
    subItem: SubItem,
    /** Prefixes what gets handed off, so "장보기" from "생일 준비" doesn't lose its context. */
    parentTitle: String,
    /** For a step standing for another 할 일: that 할 일's 완료, which is the state this shows. */
    linkedDone: Boolean?,
    /** Hands this one step to another account; null when there is nothing to hang a link on. */
    onSend: (() -> Unit)?,
    /** Writes this one step into the signed-in account's own Google Tasks. */
    onGoogleTasks: (String, String?, Long?) -> Unit,
    onChange: (SubItem) -> Unit,
    onRemove: () -> Unit,
    onMoveUp: (() -> Unit)?,
    onMoveDown: (() -> Unit)?,
) {
    val context = LocalContext.current
    var showPicker by remember { mutableStateOf(false) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // A linked step is a view of the 할 일 it names, so its 완료 belongs to that 할 일 and
            // is ticked there — on its own row in the table, or by whoever it was sent to.
            Checkbox(
                checked = linkedDone ?: subItem.done,
                enabled = subItem.linkedItemId == null,
                onCheckedChange = { onChange(subItem.copy(done = it)) },
            )
            OutlinedTextField(
                value = subItem.title,
                onValueChange = { onChange(subItem.copy(title = it)) },
                modifier = Modifier.weight(1f),
                singleLine = true,
                textStyle = SUB_ITEM_TEXT_STYLE,
            )
            IconButton(onClick = onRemove) {
                Icon(Icons.Filled.Close, contentDescription = "세부항목 삭제")
            }
        }
        // Each 세부항목 carries its own 완료예정일; the main table sorts lines by it.
        MonthEndChips(
            selected = subItem.endDate,
            onSelect = { onChange(subItem.copy(endDate = it)) },
            leadingContent = {
                MoveButton(Icons.Filled.KeyboardArrowUp, "위로", onMoveUp)
                MoveButton(Icons.Filled.KeyboardArrowDown, "아래로", onMoveDown)
                TextButton(onClick = { showPicker = true }) {
                    Text(
                        text = subItem.endDate?.let(::formatDate) ?: "날짜",
                        style = SUB_ITEM_TEXT_STYLE,
                    )
                }
            },
            trailingContent = {
                val due = subItem.endDate
                // Unlike the calendar, a to-do app takes an item with no date at all, so this one
                // isn't gated on 완료예정일 the way the two below are.
                IconButton(
                    enabled = subItem.title.isNotBlank(),
                    onClick = {
                        context.sendToTaskApp(
                            title = handoffTitle(parentTitle, subItem.title),
                            memo = null,
                            dateMillis = due,
                        )
                    },
                ) {
                    Icon(Icons.Filled.Share, contentDescription = "할 일 앱으로 보내기")
                }
                IconButton(
                    enabled = subItem.title.isNotBlank(),
                    onClick = { onGoogleTasks(handoffTitle(parentTitle, subItem.title), null, due) },
                ) {
                    Icon(Icons.Filled.AddTask, contentDescription = "Google Tasks에 추가")
                }
                // Hands this one step to a person rather than to an app: it becomes a 할 일 of its
                // own, shared with them, and this row is left pointing at it.
                onSend?.let { send ->
                    IconButton(enabled = subItem.title.isNotBlank(), onClick = send) {
                        Icon(Icons.Filled.PersonAddAlt, contentDescription = "사람에게 보내기")
                    }
                }
                if (due != null) {
                    IconButton(
                        enabled = subItem.title.isNotBlank(),
                        onClick = {
                            context.addToCalendar(
                                title = handoffTitle(parentTitle, subItem.title),
                                description = null,
                                dateMillis = due,
                            )
                        },
                    ) {
                        Icon(Icons.Filled.Event, contentDescription = "캘린더에 등록")
                    }
                    IconButton(onClick = { onChange(subItem.copy(endDate = null)) }) {
                        Icon(Icons.Filled.Close, contentDescription = "완료예정일 지우기")
                    }
                }
            },
        )
        Spacer(Modifier.height(8.dp))
    }

    if (showPicker) {
        DateOnlyPicker(
            epochMillis = subItem.endDate,
            onPicked = { onChange(subItem.copy(endDate = it)) },
            onDismiss = { showPicker = false },
        )
    }
}

/**
 * The palette, plus 자동 to go back to the color derived from the name. Scrolls sideways so it
 * doesn't force the dialog wider on a small phone.
 */
@Composable
private fun ColorPickerRow(
    label: String,
    selectedIndex: Int?,
    onSelect: (Int?) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(top = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelMedium)
        CATEGORY_PALETTE.forEachIndexed { index, color ->
            val selected = selectedIndex == index
            Box(
                modifier = Modifier
                    .size(if (selected) 26.dp else 22.dp)
                    .background(color, CircleShape)
                    .border(
                        width = if (selected) 2.dp else 0.dp,
                        color = MaterialTheme.colorScheme.onSurface,
                        shape = CircleShape,
                    )
                    .clickable { onSelect(index) },
            )
        }
        TextButton(onClick = { onSelect(null) }) {
            Text(
                text = "자동",
                style = if (selectedIndex == null) {
                    MaterialTheme.typography.labelLarge
                } else {
                    MaterialTheme.typography.labelMedium
                },
            )
        }
    }
}

/**
 * A 분류 field: type anything, or pick one of the values already in use from the dropdown. New
 * categories still have to be typeable, so the text field stays editable rather than read-only.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CategoryField(
    label: String,
    value: String,
    options: List<String>,
    /** The color the main table paints this category with, shown as a dot next to each option. */
    colorFor: (String) -> Color?,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(
        expanded = expanded && options.isNotEmpty(),
        onExpandedChange = { expanded = it },
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text(label) },
            singleLine = true,
            trailingIcon = {
                if (options.isNotEmpty()) {
                    ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded)
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .menuAnchor(MenuAnchorType.PrimaryEditable),
        )
        ExposedDropdownMenu(expanded = expanded && options.isNotEmpty(), onDismissRequest = { expanded = false }) {
            options.forEach { option ->
                val tint = colorFor(option)
                DropdownMenuItem(
                    text = { Text(option) },
                    leadingIcon = tint?.let {
                        {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .background(it, CircleShape),
                            )
                        }
                    },
                    onClick = {
                        onValueChange(option)
                        expanded = false
                    },
                )
            }
        }
    }
}

/**
 * Picks the 할 일 a 세부항목 will stand for.
 *
 * A flat list rather than a search box: the point is to reach something already on the main table,
 * and that table is short enough to scan. Each line carries its (대/중분류) so two 할 일 with
 * similar names are still told apart.
 */
@Composable
private fun LinkPicker(
    candidates: List<ArcItem>,
    onPick: (ArcItem) -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("연결할 할 일") },
        text = {
            if (candidates.isEmpty()) {
                Text("연결할 다른 할 일이 없습니다.")
            } else {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    candidates.forEach { candidate ->
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onPick(candidate) }
                                .padding(vertical = 10.dp),
                        ) {
                            Text(candidate.title, style = MaterialTheme.typography.bodyLarge)
                            val category = listOfNotNull(candidate.majorCategory, candidate.minorCategory)
                                .filter { it.isNotBlank() }
                                .joinToString(" › ")
                            if (category.isNotBlank()) {
                                Text(
                                    text = category,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("닫기") }
        },
    )
}

/**
 * Asks who to share with: a Google email address, or a uid for someone the directory doesn't know.
 *
 * Firebase Auth cannot be asked for an account by email from a client, so the address is resolved
 * through email_index, which each account writes itself at sign-in. Anyone who has not opened Arc
 * since is not in there yet, and the uid they read from 설정 → 내 UID 복사 still works.
 */
@Composable
private fun SharePicker(
    heading: String,
    myUid: String,
    onShare: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    var entered by remember { mutableStateOf("") }
    val recipient = entered.trim()
    val looksLikeEmail = recipient.contains('@') && recipient.substringAfterLast('@').contains('.')
    // Arc gets used inside a family or a group, so the person is already a contact. Typing the
    // address is the step most likely to go wrong, and a wrong one reaches nobody silently.
    val pickContact = rememberContactEmailPicker { entered = it }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(heading) },
        text = {
            Column {
                Text(
                    "상대방의 Google 계정 이메일을 넣어주세요.",
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = entered,
                    onValueChange = { entered = it },
                    label = { Text("이메일 또는 UID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                TextButton(onClick = pickContact) { Text("주소록에서 고르기") }
                Spacer(Modifier.height(12.dp))
                Text(
                    "상대가 Arc에 한 번도 로그인한 적이 없으면 이메일로는 찾을 수 없습니다. " +
                        "그때는 상대의 설정 화면에 있는 「내 UID 복사」 값을 받아 넣어주세요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = recipient != myUid &&
                    recipient.none { it.isWhitespace() } &&
                    (looksLikeEmail || recipient.length >= 8),
                onClick = { onShare(recipient) },
            ) { Text("공유") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

/** One of the reorder arrows, shown greyed rather than missing at the ends so the row doesn't jump. */
@Composable
private fun MoveButton(icon: ImageVector, label: String, onClick: (() -> Unit)?) {
    IconButton(
        onClick = { onClick?.invoke() },
        enabled = onClick != null,
        modifier = Modifier.size(32.dp),
    ) {
        Icon(icon, contentDescription = label, modifier = Modifier.size(18.dp))
    }
}
