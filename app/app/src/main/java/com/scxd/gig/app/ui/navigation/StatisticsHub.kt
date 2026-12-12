package com.scxd.gig.app.ui.navigation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.scxd.gig.app.ui.common.GigTopBar
import com.scxd.gig.app.ui.todo.TaskRow

@Composable
internal fun StatisticsHub(onNavigate: (String) -> Unit, bottomBar: @Composable () -> Unit) {
    Scaffold(topBar = { GigTopBar(title = "统计") }, bottomBar = bottomBar) { padding ->
        Column(Modifier.padding(padding).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            TaskRow("调试统计", "查看本车间调试工单与工时") { onNavigate(Routes.statistics("DEBUG")) }
            TaskRow("维修统计", "查看本车间维修工单与工时") { onNavigate(Routes.statistics("REPAIR")) }
        }
    }
}
