package com.scxd.gig.app.ui.navigation

import android.widget.Toast
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.withResumed
import androidx.navigation.NavHostController
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.scxd.gig.app.AppContainer
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.core.constant.Roles
import com.scxd.gig.app.data.model.UserVo
import com.scxd.gig.app.data.repository.InboxSnapshot
import com.scxd.gig.app.data.repository.receiptType
import com.scxd.gig.app.ui.camera.CaptureScreen
import com.scxd.gig.app.ui.common.WorkerOrderListMode
import com.scxd.gig.app.ui.common.completeCapture
import com.scxd.gig.app.ui.common.containerFactory
import com.scxd.gig.app.ui.debug.DebugCreateScreen
import com.scxd.gig.app.ui.debug.DebugCreateViewModel
import com.scxd.gig.app.ui.debug.DebugDetailScreen
import com.scxd.gig.app.ui.debug.DebugDetailViewModel
import com.scxd.gig.app.ui.debug.DebugListScreen
import com.scxd.gig.app.ui.debug.DebugListViewModel
import com.scxd.gig.app.ui.home.HomeScreen
import com.scxd.gig.app.ui.home.HomeViewModel
import com.scxd.gig.app.ui.common.LocalWorkshopHeader
import com.scxd.gig.app.ui.common.WorkshopHeader
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.scxd.gig.app.ui.home.WorkbenchScreen
import com.scxd.gig.app.ui.home.WorkbenchViewModel
import com.scxd.gig.app.ui.inspection.InspectionHistoryScreen
import com.scxd.gig.app.ui.inspection.InspectionHistoryViewModel
import com.scxd.gig.app.ui.inspection.InspectionPoolScreen
import com.scxd.gig.app.ui.inspection.InspectionPoolViewModel
import com.scxd.gig.app.ui.login.LoginScreen
import com.scxd.gig.app.ui.login.LoginViewModel
import com.scxd.gig.app.ui.message.ForegroundInbox
import com.scxd.gig.app.ui.message.InboxBanner
import com.scxd.gig.app.ui.message.messageOpenHint
import com.scxd.gig.app.ui.message.readTarget
import com.scxd.gig.app.ui.message.MessageListScreen
import com.scxd.gig.app.ui.message.MessageListViewModel
import com.scxd.gig.app.ui.message.rememberForegroundInbox
import com.scxd.gig.app.ui.pending.PendingPhotosScreen
import com.scxd.gig.app.ui.pending.PendingPhotosViewModel
import com.scxd.gig.app.ui.profile.ProfileScreen
import com.scxd.gig.app.ui.profile.ProfileViewModel
import com.scxd.gig.app.ui.purchase.PurchaseApplyScreen
import com.scxd.gig.app.ui.purchase.PurchaseApplyViewModel
import com.scxd.gig.app.ui.purchase.PurchaseDetailScreen
import com.scxd.gig.app.ui.purchase.PurchaseDetailViewModel
import com.scxd.gig.app.ui.purchase.PurchaseListScreen
import com.scxd.gig.app.ui.purchase.PurchaseListViewModel
import com.scxd.gig.app.ui.repair.RepairCreateScreen
import com.scxd.gig.app.ui.repair.RepairCreateViewModel
import com.scxd.gig.app.ui.repair.RepairDetailScreen
import com.scxd.gig.app.ui.repair.RepairDetailViewModel
import com.scxd.gig.app.ui.repair.RepairListScreen
import com.scxd.gig.app.ui.repair.RepairListViewModel
import com.scxd.gig.app.ui.repair.canOpenRepair
import com.scxd.gig.app.ui.statistics.StatisticsScreen
import com.scxd.gig.app.ui.statistics.StatisticsViewModel
import com.scxd.gig.app.ui.monitor.MonitorScreen
import com.scxd.gig.app.ui.monitor.MonitorViewModel
import com.scxd.gig.app.ui.todo.DirectorTasksScreen
import com.scxd.gig.app.ui.todo.DirectorTasksViewModel
import com.scxd.gig.app.ui.todo.TodoListScreen
import com.scxd.gig.app.ui.todo.TodoListViewModel
import com.scxd.gig.app.work.PhotoSyncWorker
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first

/** 只向实际来源列表传回本次失效的维修单号，避免清空其他入口的筛选和分页。 */
private const val HANDED_OVER_REPAIR = "handed_over_repair"
private val repairLists = listOf(Routes.REPAIR_LIST, Routes.REPAIR_INBOX, Routes.REPAIR_ASSIGNED)

/**
 * 导航图。
 *
 * 会话失效（任意请求返回 401）时统一回登录页并清空返回栈，
 * 避免用户按返回键又回到一个已经没有会话的页面。
 */
@Composable
fun AppNavHost(container: AppContainer) {
    val navController = rememberNavController()
    val currentEntry by navController.currentBackStackEntryAsState()
    val route = currentEntry?.destination?.route
    val inbox = rememberForegroundInbox(container, route)
    val startDestination = remember {
        if (container.authRepository.isLoggedIn) Routes.HOME else Routes.LOGIN
    }

    LaunchedEffect(navController) {
        container.sessionStore.unauthorized.collect {
            navController.resetToLogin()
        }
    }

    val currentUser by container.sessionStore.userFlow.collectAsStateWithLifecycle(container.sessionStore.user)
    val header = workshopHeader(currentUser, currentEntry?.tabRoute(), inbox.snapshot, navController)
    CompositionLocalProvider(LocalWorkshopHeader provides header) {
        WorkshopDestinations(container, navController, startDestination, inbox)
    }
}

/** 所有入口使用同一会话和消息快照，切换账号不会复用上一位员工的姓名或角标。 */
@Composable
private fun WorkshopDestinations(
    container: AppContainer,
    navController: NavHostController,
    startDestination: String,
    inbox: ForegroundInbox
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    fun openMessage(bizType: String?, bizNo: String?) {
        val hint = messageOpenHint(container.sessionStore.user, bizType, bizNo)
        if (hint == null) navController.openBiz(bizType, bizNo)
        else Toast.makeText(context, hint, Toast.LENGTH_SHORT).show()
    }
    NavHost(navController = navController, startDestination = startDestination) {

        composable(Routes.LOGIN) {
            val viewModel: LoginViewModel = viewModel(
                factory = containerFactory(container) {
                    LoginViewModel(it.authRepository, it.sessionStore)
                }
            )
            LoginScreen(
                viewModel = viewModel,
                onLoggedIn = {
                    // 登录后立即补传一次本账号名下的暂存照片；周期任务只是兜底。
                    PhotoSyncWorker.syncNow(context)
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.LOGIN) { inclusive = true }
                    }
                }
            )
        }

        composable(Routes.HOME) { entry ->
            val viewModel = homeViewModel(container, entry)
            val notices = inbox.snapshot
            ApplyInboxCounts(inbox, viewModel)
            val user = container.sessionStore.user
            if (user != null && user.hasDirectorWorkbench()) {
                val workbench = directorViewModel(container, entry, user)
                RefreshDirector(inbox, viewModel, workbench, workbench::refresh)
                WorkbenchScreen(
                    receiptCount = notices.receiptCount ?: 0L,
                    user = user,
                    viewModel = workbench,
                    homeViewModel = viewModel,
                    onNavigate = { route ->
                        if (user.isNavigationTab(route)) navController.switchTab(route)
                        else navController.navigate(route) { launchSingleTop = true }
                    }
                )
            } else {
                // 首次进入直达本岗位任务列表。返回工作台后仍能使用其他已授权入口。
                val initial = user?.initialTaskRoute()
                var entered by rememberSaveable(user?.userId) { mutableStateOf(false) }
                if (!entered && initial != null) {
                    LaunchedEffect(initial) {
                        entered = true
                        navController.navigate(initial) { launchSingleTop = true }
                    }
                    return@composable
                }
                HomeScreen(
                    receiptCount = notices.receiptCount ?: 0L,
                    viewModel = viewModel,
                    onNavigate = { route -> navController.navigate(route) },
                    bottomBar = { RoleTabs(container, navController, Routes.HOME) }
                )
            }
        }

        composable(Routes.MONITOR) {
            val current by container.sessionStore.userFlow.collectAsStateWithLifecycle(container.sessionStore.user)
            val user = current
            if (user != null && user.canMonitor()) {
                val monitor: MonitorViewModel = viewModel(
                    key = "monitor-${user.userId}",
                    factory = containerFactory(container) { MonitorViewModel(it.workflowRepository, user.workshopId) }
                )
                MonitorScreen(monitor, user, { navController.popBackStack() }, navController::openBiz) {
                    RoleTabs(container, navController, Routes.MONITOR)
                }
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
        }

        composable(Routes.PROFILE) {
            val viewModel: ProfileViewModel = viewModel(
                factory = containerFactory(container) {
                    ProfileViewModel(
                        it.authRepository,
                        it.sessionStore,
                        it.attachmentRepository
                    )
                }
            )
            ProfileScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onPendingPhotos = { navController.navigate(Routes.PENDING_PHOTOS) },
                onLoggedOut = { navController.resetToLogin() }
            )
        }

        // ------------------------------------------------------------------
        // 消息、待办与本机待同步照片
        // ------------------------------------------------------------------

        composable(Routes.MESSAGES) {
            val viewModel: MessageListViewModel = viewModel(
                factory = containerFactory(container) {
                    MessageListViewModel(it.notificationRepository)
                }
            )
            RefreshOnChange(viewModel.state, { inbox.snapshot.messages },
                { it.list.loading || it.list.loadingMore }, viewModel::refresh)
            val pendingPhotos by remember(container) { container.attachmentRepository.observePendingCount() }
                .collectAsStateWithLifecycle(0)
            MessageListScreen(
                pendingPhotos = pendingPhotos,
                unreadCount = inbox.snapshot.messages?.totalElements,
                onPendingPhotos = { navController.navigate(Routes.PENDING_PHOTOS) },
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onOpen = ::openMessage,
                bottomBar = {
                    DirectorTabs(container, navController, inbox, Routes.MESSAGES)
                    RoleTabs(container, navController, Routes.MESSAGES)
                }
            )
        }

        composable(Routes.DIRECTOR_TODOS) {
            val user = container.sessionStore.user
            if (user != null && user.hasDirectorWorkbench()) {
                val viewModel: DirectorTasksViewModel = viewModel(
                    factory = containerFactory(container) {
                        DirectorTasksViewModel(user, it.debugRepository, it.purchaseRepository, it.notificationRepository)
                    }
                )
                RefreshOnChange(viewModel.state, { inbox.snapshot.todos to inbox.snapshot.messages },
                    { groups -> groups.values.any { it.loading || it.loadingMore } }, viewModel::refresh)
                DirectorTasksScreen(
                    viewModel = viewModel,
                    onOpen = { type, no -> navController.openBiz(type, no) },
                    bottomBar = { DirectorTabs(container, navController, inbox, Routes.DIRECTOR_TODOS) }
                )
            }
        }

        composable(
            route = Routes.STATISTICS_PATTERN,
            arguments = listOf(navArgument("type") { type = NavType.StringType })
        ) { entry ->
            val type = entry.arguments?.getString("type").orEmpty()
            val current by container.sessionStore.userFlow.collectAsStateWithLifecycle(container.sessionStore.user)
            val user = current
            if (user != null && user.canViewStatistics(type)) {
                val statistics: StatisticsViewModel = viewModel(
                    key = "statistics-${user.userId}-$type",
                    factory = containerFactory(container) { StatisticsViewModel(it.statisticsRepository, type) }
                )
                StatisticsScreen(
                    statistics, type, user,
                    onOrderClick = { bizType, no -> navController.openBiz(bizType, no) },
                    onBack = { navController.popBackStack() },
                    bottomBar = {
                        DirectorTabs(container, navController, inbox, Routes.statistics(type))
                        RoleTabs(container, navController, Routes.statistics(type))
                    }
                )
            } else {
                LaunchedEffect(Unit) { navController.popBackStack() }
            }
        }

        composable(Routes.INSPECTION_HISTORY) {
            val user = container.sessionStore.user
            if (user?.hasRole(Roles.INSPECTOR) == true && user.hasPermission(Perm.DEBUG_QUERY)) {
                val viewModel: InspectionHistoryViewModel = viewModel(
                    factory = containerFactory(container) { InspectionHistoryViewModel(it.debugRepository) }
                )
                InspectionHistoryScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onOpen = { navController.navigate(Routes.debugDetail(it)) },
                    bottomBar = { RoleTabs(container, navController, Routes.INSPECTION_HISTORY) }
                )
            }
        }

        composable(Routes.TODOS) {
            val viewModel: TodoListViewModel = viewModel(
                factory = containerFactory(container) {
                    TodoListViewModel(it.notificationRepository)
                }
            )
            RefreshOnChange(viewModel.state, { inbox.snapshot.todos },
                { it.list.loading || it.list.loadingMore }, viewModel::refresh)
            TodoListScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onOpen = { bizType, bizNo -> navController.openBiz(bizType, bizNo) },
                bottomBar = {
                    RoleTabs(container, navController, Routes.TODOS)
                }
            )
        }

        composable(Routes.PENDING_PHOTOS) {
            val viewModel: PendingPhotosViewModel = viewModel(
                factory = containerFactory(container) {
                    PendingPhotosViewModel(it.attachmentRepository)
                }
            )
            PendingPhotosScreen(
                viewModel = viewModel,
                onOpenOrder = navController::openBiz,
                attachmentRepository = container.attachmentRepository,
                onBack = { navController.popBackStack() }
            )
        }

        // ------------------------------------------------------------------
        // 调试线
        // ------------------------------------------------------------------

        listOf(Routes.DEBUG_LIST, Routes.DEBUG_INBOX, Routes.DEBUG_ASSIGNED).forEach { route ->
            composable(route) {
                val mode = when (route) {
                    Routes.DEBUG_INBOX -> WorkerOrderListMode.INBOX
                    Routes.DEBUG_ASSIGNED -> WorkerOrderListMode.ASSIGNED
                    else -> WorkerOrderListMode.GENERAL
                }
                val personal = mode != WorkerOrderListMode.GENERAL
                val user = container.sessionStore.user
                if (personal && (user?.hasRole(Roles.DEBUGGER) != true || !user.hasPermission(Perm.DEBUG_QUERY))) {
                    return@composable
                }
                val viewModel: DebugListViewModel = viewModel(
                    factory = containerFactory(container) {
                        DebugListViewModel(it.debugRepository, it.sessionStore, mode, it.catalogRepository)
                    }
                )
                if (mode == WorkerOrderListMode.INBOX) {
                    RefreshOnChange(viewModel.state, { inbox.snapshot.receiptChanges("DEBUG_ACCEPT") },
                        { it.list.loading || it.list.loadingMore }, viewModel::refreshInbox)
                }
                DebugListScreen(
                    viewModel = viewModel,
                    canCreate = !personal && user?.hasPermission(Perm.DEBUG_CREATE) == true,
                    onBack = { navController.popBackStack() },
                    onOpen = { navController.navigate(Routes.debugDetail(it)) },
                    onCreate = { navController.navigate(Routes.DEBUG_CREATE) },
                    title = when (route) {
                        Routes.DEBUG_INBOX -> "待接调试单"
                        Routes.DEBUG_ASSIGNED -> "我的调试"
                        else -> "调试单"
                    },
                    mode = mode,
                    bottomBar = { RoleTabs(container, navController, route) }
                )
            }
        }

        composable(Routes.DEBUG_CREATE) {
            val viewModel: DebugCreateViewModel = viewModel(
                factory = containerFactory(container) {
                    DebugCreateViewModel(it.debugRepository, it.catalogRepository, it.sessionStore)
                }
            )
            DebugCreateScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                // 查看新单后返回来源页，避免再次显示已失效的创建结果或重复提交表单。
                onCreated = { number ->
                    navController.navigate(Routes.debugDetail(number)) {
                        popUpTo(Routes.DEBUG_CREATE) { inclusive = true }
                    }
                }
            )
        }

        composable(
            route = Routes.DEBUG_DETAIL,
            arguments = listOf(navArgument(Routes.ARG_ORDER_NO) { type = NavType.StringType })
        ) { entry ->
            val orderNo = entry.arguments?.getString(Routes.ARG_ORDER_NO).orEmpty()
            val viewModel: DebugDetailViewModel = viewModel(
                factory = containerFactory(container) {
                    DebugDetailViewModel(
                        orderNo,
                        it.debugRepository,
                        it.attachmentRepository,
                        it.sessionStore
                    )
                }
            )
            DebugDetailScreen(
                viewModel = viewModel,
                attachmentRepository = container.attachmentRepository,
                navController = navController,
                sourceEntry = entry,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.INSPECTION_POOL) {
            val viewModel: InspectionPoolViewModel = viewModel(
                factory = containerFactory(container) {
                    InspectionPoolViewModel(it.debugRepository, it.sessionStore)
                }
            )
            InspectionPoolScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onOpen = { navController.navigate(Routes.debugDetail(it)) },
                bottomBar = { RoleTabs(container, navController, Routes.INSPECTION_POOL) }
            )
        }

        // ------------------------------------------------------------------
        // 维修线
        // ------------------------------------------------------------------

        repairLists.forEach { route ->
            composable(route) { entry ->
                val mode = entry.repairListMode()
                val personal = mode != WorkerOrderListMode.GENERAL
                val user = container.sessionStore.user
                if (personal && (user?.hasRole(Roles.REPAIRER) != true || !user.hasPermission(Perm.REPAIR_QUERY))) {
                    return@composable
                }
                val viewModel = remember(entry) { entry.repairListModel(container) }
                if (mode == WorkerOrderListMode.INBOX) {
                    RefreshOnChange(viewModel.state, { inbox.snapshot.receiptChanges("REPAIR_ACCEPT") },
                        { it.list.loading || it.list.loadingMore }, viewModel::refreshInbox)
                }
                LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
                    viewModel.onResume(entry.savedStateHandle.remove<String>(HANDED_OVER_REPAIR))
                }
                RepairListScreen(
                    viewModel = viewModel,
                    canCreate = !personal && user?.hasPermission(Perm.REPAIR_CREATE) == true,
                    onBack = { navController.popBackStack() },
                    onOpen = { number ->
                        if (viewModel.state.value.canOpenRepair(number)) {
                            navController.navigate(Routes.repairDetail(number))
                        }
                    },
                    onCreate = { navController.navigate(Routes.REPAIR_CREATE) },
                    title = when (route) {
                        Routes.REPAIR_INBOX -> "待接维修单"
                        Routes.REPAIR_ASSIGNED -> "我的维修"
                        else -> "维修单"
                    },
                    mode = mode,
                    bottomBar = { RoleTabs(container, navController, route) }
                )
            }
        }

        composable(Routes.REPAIR_CREATE) {
            val viewModel: RepairCreateViewModel = viewModel(
                factory = containerFactory(container) {
                    RepairCreateViewModel(it.repairRepository, it.catalogRepository, it.sessionStore)
                }
            )
            RepairCreateScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                // 查看新单后返回来源页，避免再次显示已失效的创建结果或重复提交表单。
                onCreated = { number ->
                    navController.navigate(Routes.repairDetail(number)) {
                        popUpTo(Routes.REPAIR_CREATE) { inclusive = true }
                    }
                }
            )
        }

        composable(
            route = Routes.REPAIR_DETAIL,
            arguments = listOf(navArgument(Routes.ARG_REPAIR_NO) { type = NavType.StringType })
        ) { entry ->
            val repairNo = entry.arguments?.getString(Routes.ARG_REPAIR_NO).orEmpty()
            val viewModel: RepairDetailViewModel = viewModel(
                factory = containerFactory(container) {
                    RepairDetailViewModel(
                        repairNo,
                        it.repairRepository,
                        it.attachmentRepository,
                        it.sessionStore
                    )
                }
            )
            RepairDetailScreen(
                viewModel = viewModel,
                attachmentRepository = container.attachmentRepository,
                navController = navController,
                sourceEntry = entry,
                onBack = { navController.popBackStack() },
                onHandedOver = {
                    navController.returnAfterHandover(repairNo, container)
                    Toast.makeText(context, "交接申请已提交，已转主任安排", Toast.LENGTH_LONG).show()
                },
                onApplyPurchase = { no, roundNo ->
                    navController.navigate(Routes.purchaseApply(no, roundNo))
                }
            )
        }

        // ------------------------------------------------------------------
        // 采购支线
        // ------------------------------------------------------------------

        listOf(Routes.PURCHASE_LIST, Routes.PURCHASE_APPROVALS, Routes.PURCHASE_FOLLOW).forEach { route ->
            composable(route) {
                val user = container.sessionStore.user
                if (route != Routes.PURCHASE_LIST &&
                    (user?.hasRole(Roles.REPAIR_SUPERVISOR) != true || !user.hasPermission(Perm.PURCHASE_QUERY))
                ) return@composable
                val initialStatus = when (route) {
                    Routes.PURCHASE_APPROVALS -> "PENDING_APPROVAL"
                    else -> null
                }
                val viewModel: PurchaseListViewModel = viewModel(
                    factory = containerFactory(container) {
                        PurchaseListViewModel(it.purchaseRepository, it.sessionStore, initialStatus, it.repairRepository,
                            followOnly = route == Routes.PURCHASE_FOLLOW)
                    }
                )
                PurchaseListScreen(
                    viewModel = viewModel,
                    onBack = { navController.popBackStack() },
                    onOpen = { navController.navigate(Routes.purchaseDetail(it)) },
                    title = when (route) {
                        Routes.PURCHASE_APPROVALS -> "待审批采购"
                        Routes.PURCHASE_FOLLOW -> "采购跟进"
                        else -> "采购"
                    },
                    allowedStatuses = when (route) {
                        Routes.PURCHASE_APPROVALS -> setOf("PENDING_APPROVAL")
                        Routes.PURCHASE_FOLLOW -> setOf("APPROVED", "PROCURING", "ARRIVED")
                        else -> null
                    },
                    bottomBar = { RoleTabs(container, navController, route) }
                )
            }
        }

        composable(
            route = Routes.PURCHASE_DETAIL,
            arguments = listOf(navArgument(Routes.ARG_PURCHASE_NO) { type = NavType.StringType })
        ) { entry ->
            val purchaseNo = entry.arguments?.getString(Routes.ARG_PURCHASE_NO).orEmpty()
            val viewModel: PurchaseDetailViewModel = viewModel(
                factory = containerFactory(container) {
                    PurchaseDetailViewModel(
                        purchaseNo,
                        it.purchaseRepository,
                        it.repairRepository,
                        it.attachmentRepository,
                        it.sessionStore
                    )
                }
            )
            PurchaseDetailScreen(
                viewModel = viewModel,
                attachmentRepository = container.attachmentRepository,
                navController = navController,
                sourceEntry = entry,
                onBack = { navController.popBackStack() },
                onOpenVersion = { navController.navigate(Routes.purchaseDetail(it)) },
                onResubmit = { repairNo, roundNo, rejectedNo ->
                    navController.navigate(Routes.purchaseApply(repairNo, roundNo, rejectedNo))
                }
            )
        }

        composable(
            route = Routes.PURCHASE_APPLY,
            arguments = listOf(
                navArgument(Routes.ARG_REPAIR_NO) { type = NavType.StringType },
                navArgument(Routes.ARG_ROUND_NO) { type = NavType.IntType },
                navArgument(Routes.ARG_PREVIOUS_PURCHASE_NO) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { entry ->
            val repairNo = entry.arguments?.getString(Routes.ARG_REPAIR_NO).orEmpty()
            val roundNo = entry.arguments?.getInt(Routes.ARG_ROUND_NO) ?: 1
            val previousPurchaseNo = entry.arguments?.getString(Routes.ARG_PREVIOUS_PURCHASE_NO)
            val viewModel: PurchaseApplyViewModel = viewModel(
                factory = containerFactory(container) {
                    PurchaseApplyViewModel(
                        repairNo,
                        roundNo,
                        previousPurchaseNo,
                        it.purchaseRepository
                    )
                }
            )
            PurchaseApplyScreen(
                viewModel = viewModel,
                repairNo = repairNo,
                roundNo = roundNo,
                onBack = { navController.popBackStack() },
                // 查看新单后返回来源页，避免再次显示已失效的创建结果或重复提交表单。
                onCreated = { number ->
                    navController.navigate(Routes.purchaseDetail(number)) {
                        popUpTo(Routes.PURCHASE_APPLY) { inclusive = true }
                    }
                }
            )
        }

        // ------------------------------------------------------------------
        // 拍照
        // ------------------------------------------------------------------

        composable(
            route = Routes.CAPTURE,
            arguments = listOf(
                navArgument(Routes.ARG_CAPTION) {
                    type = NavType.StringType
                    defaultValue = ""
                },
                navArgument(Routes.ARG_MACHINE_CODE) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
                navArgument(Routes.ARG_MACHINE_LABEL) {
                    type = NavType.StringType
                    defaultValue = "机台"
                }
            )
        ) { entry ->
            val sourceEntry = remember(entry) { navController.previousBackStackEntry }
            CaptureScreen(
                caption = entry.arguments?.getString(Routes.ARG_CAPTION).orEmpty(),
                machineCode = entry.arguments?.getString(Routes.ARG_MACHINE_CODE),
                machineLabel = entry.arguments?.getString(Routes.ARG_MACHINE_LABEL) ?: "机台",
                photoFiles = container.photoFiles,
                onCaptured = { path, shotAt ->
                    // 相机已退出时忽略迟到的回调，防止覆盖其他栈项的拍照结果。
                    if (navController.currentBackStackEntry == entry) {
                        sourceEntry?.savedStateHandle?.completeCapture(path, shotAt)
                        navController.popBackStack()
                    }
                },
                onCancel = { navController.popBackStack() }
            )
        }
    }
    Box {
        InboxBanner(inbox) { alert ->
            val task = alert.task
            val message = alert.message
            when {
                message != null -> {
                    val session = container.sessionStore.sessionId
                    message.readTarget(container.sessionStore.user)?.let { number ->
                        scope.launch {
                            if (session == null || container.sessionStore.sessionId != session) return@launch
                            container.notificationRepository.read(listOf(number)).onFailure {
                                if (container.sessionStore.sessionId == session) {
                                    Toast.makeText(context, "已读回执失败", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }
                    openMessage(message.bizType, message.bizNo)
                }
                task == null -> navController.navigate(Routes.MESSAGES) { launchSingleTop = true }
                !task.bizNo.isNullOrBlank() -> navController.openBiz(task.bizType, task.bizNo)
                else -> navController.navigate(Routes.TODOS) { launchSingleTop = true }
            }
        }
    }
}

private fun NavBackStackEntry.repairListMode() = when (destination.route) {
    Routes.REPAIR_INBOX -> WorkerOrderListMode.INBOX
    Routes.REPAIR_ASSIGNED -> WorkerOrderListMode.ASSIGNED
    else -> WorkerOrderListMode.GENERAL
}

/** 按来源栈项取同一个列表，出栈前即可撤下旧卡片，不必等转场结束。 */
private fun NavBackStackEntry.repairListModel(container: AppContainer): RepairListViewModel =
    ViewModelProvider(this, containerFactory(container) {
        RepairListViewModel(it.repairRepository, it.sessionStore, repairListMode())
    })[RepairListViewModel::class.java]

/** 消息、待办、统计和工作台恢复时会重新查询。提醒重复打开同一单时，一并退出相邻的旧详情。 */
private fun NavHostController.returnAfterHandover(repairNo: String, container: AppContainer) {
    do {
        val source = previousBackStackEntry ?: return
        if (source.destination.route in repairLists) {
            source.repairListModel(container).removeHandedOver(repairNo)
            source.savedStateHandle[HANDED_OVER_REPAIR] = repairNo
        }
        if (!popBackStack()) return
    } while (source.destination.route == Routes.REPAIR_DETAIL &&
        source.arguments?.getString(Routes.ARG_REPAIR_NO) == repairNo)
}

/** 页面进入时由 ON_RESUME 首刷。加载过程中收到变化只留最新一次，翻页或筛选完成后再补刷。 */
@Composable
private fun <T> RefreshOnChange(
    state: StateFlow<T>,
    signal: () -> Any?,
    busy: (T) -> Boolean,
    refresh: () -> Unit
) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val currentSignal by rememberUpdatedState(signal)
    LaunchedEffect(state, lifecycle) {
        snapshotFlow { currentSignal() }.drop(1).collectLatest {
            state.first { !busy(it) }
            lifecycle.withResumed { refresh() }
        }
    }
}

/** 重派可能复用旧待办编号，需同时关注新派工消息与跨页待接总数。 */
private fun InboxSnapshot.receiptChanges(type: String) = Triple(
    receiptCount,
    receipts.filter { it.type == type },
    messages?.content?.filter { it.receiptType == type }
)

@Composable
private fun ApplyInboxCounts(inbox: ForegroundInbox, home: HomeViewModel) {
    val notices = inbox.snapshot
    LaunchedEffect(notices.messages, notices.todos) {
        home.applyCounts(notices.messages?.totalElements, notices.todos?.totalElements)
    }
}

@Composable
private fun RefreshDirector(
    inbox: ForegroundInbox,
    home: HomeViewModel,
    workbench: WorkbenchViewModel,
    refreshOrders: () -> Unit
) {
    val changes = { inbox.snapshot.todos to inbox.snapshot.messages }
    RefreshOnChange(home.state, changes, { it.refreshing }, home::refresh)
    RefreshOnChange(workbench.state, changes,
        { state -> state.groupsLoading || state.datePages.values.any { it.loading } }, refreshOrders)
}

/** 统一使用首页栈项及显式构造工厂。进程恢复可能先显示统计、消息或待办，此时首页还未组合。 */
@Composable
private fun homeViewModel(container: AppContainer, entry: NavBackStackEntry): HomeViewModel =
    viewModel(entry, factory = containerFactory(container) {
        HomeViewModel(it.sessionStore, it.notificationRepository, it.attachmentRepository, it.purchaseRepository)
    })

/** 主任的筛选和展开状态由首页持有，子页仅刷新计数。 */
@Composable
private fun directorViewModel(container: AppContainer, entry: NavBackStackEntry, user: UserVo): WorkbenchViewModel =
    viewModel(entry, factory = containerFactory(container) {
        WorkbenchViewModel(user, it.workbenchRepository, it.catalogRepository, buildList {
            if (user.hasPermission(Perm.DEBUG_CANDIDATES)) add(it.debugRepository::candidates)
            if (user.hasPermission(Perm.REPAIR_CANDIDATES)) add(it.repairRepository::candidates)
        })
    })

/** 取到统计类型后再比较路由，防止兼岗账号在调试和维修统计之间误命中。 */
private fun NavBackStackEntry.tabRoute(): String? = navigationRoute(destination.route, arguments?.getString("type"))

/** 底栏切换与从顶栏打开消息分开处理，以便返回之前的统计筛选和下钻位置。 */
private fun NavHostController.switchTab(route: String) {
    val current = currentBackStackEntry ?: return
    when {
        route == current.tabRoute() -> return
        route == Routes.HOME -> popBackStack(Routes.HOME, inclusive = false)
        route == previousBackStackEntry?.tabRoute() -> popBackStack()
        else -> navigate(route) {
            popUpTo(Routes.HOME)
            launchSingleTop = true
        }
    }
}

@Composable
private fun RoleTabs(container: AppContainer, navController: NavHostController, selected: String) {
    RoleNavigation(container.sessionStore.user, selected, navController::switchTab)
}

/** 切换主任底栏时保留工作台栈项，避免重新创建筛选和展开状态。 */
@Composable
private fun DirectorTabs(
    container: AppContainer,
    navController: NavHostController,
    inbox: ForegroundInbox,
    selected: String
) {
    val user = container.sessionStore.user ?: return
    if (!user.hasDirectorWorkbench() || !user.isNavigationTab(selected)) return
    val currentEntry by navController.currentBackStackEntryAsState()
    val entry = remember(currentEntry, navController, user.userId) {
        // 会话失效清栈时，退出动画中的旧页面可能已经找不到首页。
        try {
            navController.getBackStackEntry(Routes.HOME)
        } catch (_: IllegalArgumentException) {
            null
        }
    } ?: return
    if (entry.lifecycle.currentState == Lifecycle.State.DESTROYED) return
    val home = homeViewModel(container, entry)
    val workbench = directorViewModel(container, entry, user)
    ApplyInboxCounts(inbox, home)
    RefreshDirector(inbox, home, workbench, workbench::refreshCounts)
    val homeState by home.state.collectAsStateWithLifecycle()
    val workbenchState by workbench.state.collectAsStateWithLifecycle()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        home.refresh()
        workbench.refreshCounts()
    }
    WorkbenchBottomNavigation(
        user = user,
        activeOrders = workbenchState.activeCount,
        unreadMessages = homeState.unreadMessages,
        pendingTodos = workbenchState.prepCount + homeState.directorReviewTodos,
        selected = selected,
        onNavigate = navController::switchTab
    )
}

internal fun UserVo.canViewStatistics(type: String): Boolean = when (type) {
    "DEBUG" -> hasPermission(Perm.DEBUG_QUERY) &&
        (hasRole(Roles.WORKSHOP_DIRECTOR) || hasRole(Roles.DEBUGGER))
    "REPAIR" -> hasPermission(Perm.REPAIR_QUERY) &&
        (hasRole(Roles.WORKSHOP_DIRECTOR) || hasRole(Roles.REPAIRER) || hasRole(Roles.REPAIR_SUPERVISOR))
    else -> false
}

internal fun UserVo.hasDirectorWorkbench(): Boolean =
    hasRole(Roles.WORKSHOP_DIRECTOR) && hasPermission(Perm.DEBUG_QUERY) && hasPermission(Perm.REPAIR_QUERY)

/** 清空返回栈并回到登录页。 */
private fun NavHostController.resetToLogin() {
    navigate(Routes.LOGIN) {
        popUpTo(graph.id) { inclusive = true }
        launchSingleTop = true
    }
}

/**
 * 从消息或待办打开单据。
 * 消息与待办只给出单号，能不能看仍由详情接口按当前权限判定，不靠单号绕过校验。
 */
private fun NavHostController.openBiz(bizType: String?, bizNo: String?) {
    val no = bizNo?.takeIf { it.isNotBlank() } ?: return
    when (bizType) {
        "DEBUG" -> navigate(Routes.debugDetail(no))
        "REPAIR" -> navigate(Routes.repairDetail(no))
        "PURCHASE" -> navigate(Routes.purchaseDetail(no))
        else -> Unit
    }
}
