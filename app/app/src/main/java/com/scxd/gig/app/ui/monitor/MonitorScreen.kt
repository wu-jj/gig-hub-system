package com.scxd.gig.app.ui.monitor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.scxd.gig.app.core.constant.Labels
import com.scxd.gig.app.core.util.TimeUtil
import com.scxd.gig.app.data.model.*
import com.scxd.gig.app.ui.common.*

private enum class Page(val label: String) { ISSUES("异常工单"), PEOPLE("人员实时状态"), RULES("流程规则") }

/** 仅当前台管理页面可交互时轮询，进入详情或切到后台即停止。 */
@Composable
internal fun MonitorScreen(
    viewModel: MonitorViewModel,
    user: UserVo,
    onBack: () -> Unit,
    onOpen: (String, String) -> Unit,
    bottomBar: @Composable () -> Unit
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, viewModel, user) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { viewModel.observe() }
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    var page by rememberSaveable { mutableStateOf(Page.ISSUES) }
    var choosing by remember { mutableStateOf(false) }
    var query by rememberSaveable(user.userId) { mutableStateOf("") }
    var category by rememberSaveable(user.userId) { mutableStateOf("") }
    var attention by rememberSaveable(user.userId) { mutableStateOf(Attention.ALL) }
    var filterWorkshop by rememberSaveable(user.userId) { mutableStateOf<Long?>(null) }
    fun reset() {
        query = ""
        category = ""
        attention = Attention.ALL
    }

    // 临时授权过期也会触发车间变化，不能将旧车间的人员关键词带入新车间。
    LaunchedEffect(state.selected?.id, state.accessDenied) {
        val current = state.selected?.id
        if (state.accessDenied || (current != null && current != filterWorkshop)) {
            filterWorkshop = current
            reset()
            choosing = false
        }
    }
    if (choosing && state.workshops.isNotEmpty()) {
        ChoiceDialog("选择车间", state.workshops, state.selected,
            label = { "${it.name} · 工厂 #${it.factoryId} · 车间 #${it.id}" },
            onSelect = { choosing = false; viewModel.select(it) },
            onDismiss = { choosing = false })
    }
    Scaffold(
        topBar = { GigTopBar("领导管理", onBack, viewModel::refresh) },
        bottomBar = bottomBar
    ) { insets ->
        Column(Modifier.fillMaxSize().padding(insets)) {
            val snapshot = state.snapshot
            val workshop = state.selected
            if (workshop == null) {
                when {
                    state.loading -> LoadingBlock()
                    state.error != null -> ErrorBlock(state.error.orEmpty(), viewModel::refresh)
                    else -> EmptyBlock("暂无可查看的车间")
                }
                return@Column
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { choosing = true }, modifier = Modifier.weight(1f)) {
                    val duplicate = state.workshops.any { it.name == workshop.name && it.id != workshop.id }
                    Text(if (duplicate) "${workshop.name} #${workshop.id}" else workshop.name,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                    Text(" ▾")
                }
                Text(if (state.loading) "刷新中…" else snapshot?.let {
                    "${TimeUtil.display(it.asOf).substringAfter(' ')} · 每 30 秒刷新"
                }.orEmpty(), style = MaterialTheme.typography.bodySmall)
            }
            TabRow(selectedTabIndex = page.ordinal) {
                Page.entries.forEach { option ->
                    Tab(selected = page == option, onClick = {
                        if (page != option) { page = option; reset() }
                    }, text = { Text(option.label) })
                }
            }
            val list = rememberLazyListState()
            LaunchedEffect(page, workshop.id, query, category, attention) { list.scrollToItem(0) }
            val error = if (page == Page.RULES) state.rulesError else state.error
            val config = state.rules
            when {
                error != null -> ErrorBlock(error, viewModel::refresh)
                (page != Page.RULES && snapshot == null) || (page == Page.RULES && config == null) -> LoadingBlock()
                else -> LazyColumn(
                    state = list, modifier = Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (page == Page.RULES) {
                        item { RulesCard(requireNotNull(config)) }
                        return@LazyColumn
                    }
                    val data = requireNotNull(snapshot)
                    val issues = if (page != Page.ISSUES) emptyList() else data.issues.filter { it.matches(query, category, attention, user.userId) }
                        .sortedWith(compareByDescending<MonitorIssue> { it.overdue }.thenByDescending { it.level })
                    val people = if (page != Page.PEOPLE) emptyList() else data.people.filter { it.matches(query, category) }
                    val showIssues = page == Page.ISSUES
                    item {
                        val summary = if (showIssues) {
                            "共 ${data.issues.size} 项 · 逾期 ${data.issues.count { it.overdue }} · 已上报 ${data.issues.count { it.level > 0 }}"
                        } else {
                            "共 ${data.people.size} 人 · 当班 ${data.people.count { it.onShift }} · 在处理 ${data.people.count { it.state == "WORKING" }}"
                        }
                        Text(summary, style = MaterialTheme.typography.titleMedium)
                        if (!showIssues) Caption("根据排班和工单推算，不代表打卡、定位或在线状态。")
                    }
                    item {
                        FilterPanel(showIssues, query, category, attention, { query = it }, { category = it }, { attention = it })
                    }
                    if (showIssues) {
                        if (issues.isEmpty()) item { EmptyBlock(if (data.issues.isEmpty()) "暂无需关注的事项" else "没有符合筛选条件的事项") }
                        items(issues, key = { it.key }) { IssueCard(it, data.asOf, user, onOpen) }
                    } else {
                        if (people.isEmpty()) item { EmptyBlock(if (data.people.isEmpty()) "暂无人员记录" else "没有符合筛选条件的人员") }
                        items(people, key = { it.userId }) { PersonCard(it, user, onOpen) }
                    }
                }
            }
        }
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun FilterPanel(
    issues: Boolean, query: String, category: String, attention: Attention,
    onQuery: (String) -> Unit, onCategory: (String) -> Unit, onAttention: (Attention) -> Unit
) {
    var choosing by remember { mutableStateOf(false) }
    val options = mapOf("" to if (issues) "全部类型" else "全部状态") + if (issues) issueTypes else personStates
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(query, onQuery, modifier = Modifier.weight(1f), singleLine = true,
            label = { Text(if (issues) "单号、机台、人员" else "姓名、岗位、工单") })
        TextButton(onClick = { choosing = true }) { Text("${options[category]} ▾") }
    }
    if (choosing) {
        ChoiceDialog(if (issues) "事项类型" else "人员状态", options.keys.toList(), category,
            label = { options.getValue(it) }, onSelect = { choosing = false; onCategory(it) },
            onDismiss = { choosing = false })
    }
    if (issues) {
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Attention.entries.forEach { filter ->
                FilterChip(attention == filter, { onAttention(filter) }, { Text(filter.label) })
            }
        }
    }
}

@Composable
private fun IssueCard(issue: MonitorIssue, asOf: String, user: UserVo, onOpen: (String, String) -> Unit) {
    SectionCard(issueTypes[issue.type] ?: issue.type, trailing = {
        if (issue.overdue) StatusChip("已逾期", Tone.DANGER)
        else StatusChip("需关注", Tone.WARNING)
    }) {
        Text(issue.summary, style = MaterialTheme.typography.titleMedium)
        Caption("${issue.repairNo} · ${Labels.repairStatus(issue.status)}")
        SectionDivider()
        issue.employeeName?.let { Text("关联人员  $it") }
        if (issue.handlerId == null) StatusChip("缺经办人", Tone.DANGER)
        else Text("经办人  ${issue.handlerName ?: "#${issue.handlerId}"}")
        if (issue.level > 0) StatusChip("已上报 · 第 ${issue.level} 级", Tone.WARNING)
        else Caption("未升级")
        elapsed(issue.since, asOf)?.let { Text("已等待 $it", style = MaterialTheme.typography.titleSmall) }
        issue.since?.let { Caption("开始时间  ${TimeUtil.displayShort(it)}") }
        issue.deadline?.let { Caption("下次触发  ${TimeUtil.displayShort(it)}") }
        if (user.canOpenOrder("REPAIR", issue.repairNo, issue.canOpen)) {
            TextButton({ onOpen("REPAIR", issue.repairNo) }, Modifier.align(Alignment.End)) { Text("查看维修单 ›") }
        }
    }
}

@Composable
private fun PersonCard(person: MonitorPerson, user: UserVo, onOpen: (String, String) -> Unit) {
    SectionCard(person.name, trailing = {
        StatusChip(personStates[person.state] ?: person.state, when (person.state) {
            "BLOCKED" -> Tone.DANGER
            "WAITING" -> Tone.WARNING
            "WORKING" -> Tone.SUCCESS
            "IDLE" -> Tone.INFO
            else -> Tone.NEUTRAL
        })
    }) {
        Text(person.shiftDescription())
        if (person.shiftStart != null || person.shiftEnd != null) {
            Caption("${TimeUtil.displayShort(person.shiftStart)} 至 ${TimeUtil.displayShort(person.shiftEnd)}")
        }
        if (person.tasks.isEmpty()) Caption("暂无关联任务")
        person.tasks.forEach { task ->
            SectionDivider()
            Text("${task.role} · ${task.status}", style = MaterialTheme.typography.titleSmall)
            task.summary?.let { Text(it) }
            Caption(task.description())
            if (user.canOpenOrder(task.bizType, task.bizNo, task.canOpen)) {
                TextButton({ onOpen(task.bizType, task.bizNo.orEmpty()) }, Modifier.align(Alignment.End)) { Text("查看详情 ›") }
            }
        }
    }
}

@Composable
private fun RulesCard(rules: WorkflowRules) {
    SectionCard("车间流程规则", trailing = { StatusChip("只读", Tone.INFO) }) {
        LabeledValue("班前提醒", "提前 ${rules.beforeShiftMinutes} 分钟")
        LabeledValue("接单催办", "${rules.receiptReminderMinutes} 分钟")
        LabeledValue("未回应上报", "${rules.receiptTimeoutMinutes} 分钟")
        LabeledValue("验收超时", "${rules.confirmationTimeoutMinutes} 分钟")
        LabeledValue("逐级上报间隔", "${rules.escalationMinutes} 分钟")
        LabeledValue("班末交接", "提前 ${rules.handoverMinutes} 分钟")
        SectionDivider()
        Caption(rules.revision())
        Caption("逐级上报适用于协调、增援审批及后续各级。授权人员可在 Web 端修改，已安排的计时保持不变。")
    }
}

@Composable
private fun Caption(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
