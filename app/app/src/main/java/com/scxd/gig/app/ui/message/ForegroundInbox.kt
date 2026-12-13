package com.scxd.gig.app.ui.message

import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.scxd.gig.app.AppContainer
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.data.repository.InboxSnapshot
import com.scxd.gig.app.data.repository.checkInbox
import com.scxd.gig.app.ui.navigation.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext

internal class ForegroundInbox {
    var snapshot by mutableStateOf(InboxSnapshot())
    var alert by mutableStateOf<InboxAlert?>(null)
}

/** 只有应用可交互时才注册网络回调和轮询。车间局域网可能没有公网验证标记。 */
private fun Context.defaultNetwork() = callbackFlow<Network?> {
    val manager = getSystemService(ConnectivityManager::class.java)
    val callback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) { trySend(network) }
        override fun onLost(network: Network) { trySend(manager?.activeNetwork) }
    }
    manager?.registerDefaultNetworkCallback(callback)
    trySend(manager?.activeNetwork)
    awaitClose { manager?.unregisterNetworkCallback(callback) }
}.distinctUntilChanged()

private fun SharedPreferences.cursor(name: String): InboxCursor? =
    getString(name, null)?.let { InboxCursor(it, getStringSet("${name}_ids", null).orEmpty()) }

private fun SharedPreferences.Editor.save(name: String, cursor: InboxCursor?) {
    if (cursor != null) {
        putString(name, cursor.time)
        putStringSet("${name}_ids", cursor.ids)
    }
}

@Composable
internal fun rememberForegroundInbox(container: AppContainer, route: String?): ForegroundInbox {
    val store = container.sessionStore
    val user by store.userFlow.collectAsStateWithLifecycle(initialValue = null)
    val owner = user?.userId
    val base = store.baseUrl
    val inbox = remember(base, user) { ForegroundInbox() }
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // 从工单详情返回时立刻复查，防止工作台继续显示刚接过的工单。
    val returning = route == Routes.HOME || route == Routes.TODOS || route == Routes.MESSAGES
    val enabled = route != null && route != Routes.LOGIN
    LaunchedEffect(inbox, lifecycle, enabled, returning) {
        val account = user ?: return@LaunchedEffect
        if (!enabled || owner == null ||
            (!account.hasPermission(Perm.TODO_QUERY) && !account.hasPermission(Perm.MESSAGE_QUERY))) return@LaunchedEffect
        val key = inboxKey(base, owner)
        val prefs = context.getSharedPreferences("inbox_$key", Context.MODE_PRIVATE)
        var history = withContext(Dispatchers.IO) {
            InboxHistory(prefs.cursor("todo"), prefs.cursor("msg"), prefs.cursor("receipt"))
        }
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            try {
                context.defaultNetwork().collectLatest { network ->
                    if (network == null) return@collectLatest
                    while (isActive) {
                        val session = store.sessionId ?: return@collectLatest
                        if (store.baseUrl != base || store.user != account) return@collectLatest
                        val active = inbox.alert
                        val result = container.notificationRepository.checkInbox(account, active?.task, history::isNewReceipt)
                        ensureActive()
                        if (store.baseUrl != base || store.user != account) return@collectLatest
                        if (store.sessionId != session) continue
                        val previous = inbox.snapshot
                        inbox.snapshot = result.copy(
                            todos = result.todos ?: previous.todos,
                            messages = result.messages ?: previous.messages,
                            receiptCount = result.receiptCount ?: previous.receiptCount
                        )
                        val alert = history.alert(result, account.hasPermission(Perm.TODO_QUERY))
                        if (alert != null) inbox.alert = alert
                        else if (result.activeClosed && inbox.alert == active) inbox.alert = null
                        val updated = history.advance(result, account.hasPermission(Perm.TODO_QUERY))
                        if (updated != history) {
                            prefs.edit().apply {
                                save("todo", updated.todos)
                                save("msg", updated.messages)
                                save("receipt", updated.receiptMessages)
                            }.apply()
                            history = updated
                        }
                        delay(30_000)
                    }
                }
            } finally {
                inbox.alert = null
            }
        }
    }
    return inbox
}

@Composable
internal fun InboxBanner(inbox: ForegroundInbox, onOpen: (InboxAlert) -> Unit) {
    val alert = inbox.alert ?: return
    val context = LocalContext.current
    LaunchedEffect(alert) {
        val stop = runCatching { context.signal() }.getOrNull()
        try {
            delay(2_000)
        } finally {
            stop?.invoke()
        }
        delay(6_000)
        inbox.alert = null
    }
    Surface(
        modifier = Modifier.statusBarsPadding().padding(12.dp).fillMaxWidth(),
        color = MaterialTheme.colorScheme.errorContainer,
        shape = MaterialTheme.shapes.medium,
        shadowElevation = 8.dp
    ) {
        Row(Modifier.padding(start = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(listOfNotNull(alert.title, alert.task?.bizNo).joinToString("\n"),
                modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            TextButton(onClick = { inbox.alert = null; onOpen(alert) }) { Text("查看") }
            TextButton(onClick = { inbox.alert = null }) { Text("关闭") }
        }
    }
}

/** 使用系统通知通道音量和震动策略，静音或勿扰时只显示横幅。 */
@Suppress("DEPRECATION")
private fun Context.signal(): (() -> Unit)? {
    val mode = getSystemService(AudioManager::class.java)?.ringerMode ?: return null
    val filter = getSystemService(NotificationManager::class.java)?.currentInterruptionFilter
    val signals = inboxSignals(mode, filter)
    if (!signals.vibrate) return null
    val attributes = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_NOTIFICATION).build()
    runCatching {
        getSystemService(Vibrator::class.java)?.vibrate(
            VibrationEffect.createOneShot(300, VibrationEffect.DEFAULT_AMPLITUDE), attributes
        )
    }
    if (!signals.sound) return null
    val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
    val sound = RingtoneManager.getRingtone(this, uri) ?: return null
    sound.audioAttributes = attributes
    sound.play()
    return { runCatching { sound.stop() } }
}
