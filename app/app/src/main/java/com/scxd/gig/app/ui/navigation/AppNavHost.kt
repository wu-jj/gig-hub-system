package com.scxd.gig.app.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.scxd.gig.app.AppContainer
import com.scxd.gig.app.core.constant.Perm
import com.scxd.gig.app.ui.camera.CaptureScreen
import com.scxd.gig.app.ui.common.containerFactory
import com.scxd.gig.app.ui.debug.DebugCreateScreen
import com.scxd.gig.app.ui.debug.DebugCreateViewModel
import com.scxd.gig.app.ui.debug.DebugDetailScreen
import com.scxd.gig.app.ui.debug.DebugDetailViewModel
import com.scxd.gig.app.ui.debug.DebugListScreen
import com.scxd.gig.app.ui.debug.DebugListViewModel
import com.scxd.gig.app.ui.home.HomeScreen
import com.scxd.gig.app.ui.home.HomeViewModel
import com.scxd.gig.app.ui.inspection.InspectionPoolScreen
import com.scxd.gig.app.ui.inspection.InspectionPoolViewModel
import com.scxd.gig.app.ui.login.LoginScreen
import com.scxd.gig.app.ui.login.LoginViewModel
import com.scxd.gig.app.ui.message.MessageListScreen
import com.scxd.gig.app.ui.message.MessageListViewModel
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
import com.scxd.gig.app.ui.todo.TodoListScreen
import com.scxd.gig.app.ui.todo.TodoListViewModel
import com.scxd.gig.app.work.PhotoSyncWorker

/**
 * 导航图。
 *
 * 会话失效（任意请求返回 401）时统一回登录页并清空返回栈，
 * 避免用户按返回键又回到一个已经没有会话的页面。
 */
@Composable
fun AppNavHost(container: AppContainer) {
    val navController = rememberNavController()
    val context = LocalContext.current
    val startDestination = remember {
        if (container.authRepository.isLoggedIn) Routes.HOME else Routes.LOGIN
    }

    LaunchedEffect(navController) {
        container.sessionStore.unauthorized.collect {
            navController.resetToLogin()
        }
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

        composable(Routes.HOME) {
            val viewModel: HomeViewModel = viewModel(
                factory = containerFactory(container) {
                    HomeViewModel(
                        it.sessionStore,
                        it.notificationRepository,
                        it.attachmentRepository
                    )
                }
            )
            HomeScreen(
                viewModel = viewModel,
                onNavigate = { route -> navController.navigate(route) },
                onProfile = { navController.navigate(Routes.PROFILE) }
            )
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
            MessageListScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onOpen = { bizType, bizNo -> navController.openBiz(bizType, bizNo) }
            )
        }

        composable(Routes.TODOS) {
            val viewModel: TodoListViewModel = viewModel(
                factory = containerFactory(container) {
                    TodoListViewModel(it.notificationRepository)
                }
            )
            TodoListScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onOpen = { bizType, bizNo -> navController.openBiz(bizType, bizNo) }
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
                attachmentRepository = container.attachmentRepository,
                onBack = { navController.popBackStack() }
            )
        }

        // ------------------------------------------------------------------
        // 调试线
        // ------------------------------------------------------------------

        composable(Routes.DEBUG_LIST) {
            val viewModel: DebugListViewModel = viewModel(
                factory = containerFactory(container) {
                    DebugListViewModel(it.debugRepository, it.sessionStore)
                }
            )
            DebugListScreen(
                viewModel = viewModel,
                canCreate = container.sessionStore.user?.hasPermission(Perm.DEBUG_CREATE) == true,
                onBack = { navController.popBackStack() },
                onOpen = { navController.navigate(Routes.debugDetail(it)) },
                onCreate = { navController.navigate(Routes.DEBUG_CREATE) }
            )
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
                onCreated = { navController.navigate(Routes.debugDetail(it)) }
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
                onOpen = { navController.navigate(Routes.debugDetail(it)) }
            )
        }

        // ------------------------------------------------------------------
        // 维修线
        // ------------------------------------------------------------------

        composable(Routes.REPAIR_LIST) {
            val viewModel: RepairListViewModel = viewModel(
                factory = containerFactory(container) {
                    RepairListViewModel(it.repairRepository, it.sessionStore)
                }
            )
            RepairListScreen(
                viewModel = viewModel,
                canCreate = container.sessionStore.user?.hasPermission(Perm.REPAIR_CREATE) == true,
                onBack = { navController.popBackStack() },
                onOpen = { navController.navigate(Routes.repairDetail(it)) },
                onCreate = { navController.navigate(Routes.REPAIR_CREATE) }
            )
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
                onCreated = { navController.navigate(Routes.repairDetail(it)) }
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
                onBack = { navController.popBackStack() },
                onApplyPurchase = { no, roundNo ->
                    navController.navigate(Routes.purchaseApply(no, roundNo))
                }
            )
        }

        // ------------------------------------------------------------------
        // 采购支线
        // ------------------------------------------------------------------

        composable(Routes.PURCHASE_LIST) {
            val viewModel: PurchaseListViewModel = viewModel(
                factory = containerFactory(container) {
                    PurchaseListViewModel(it.purchaseRepository, it.sessionStore)
                }
            )
            PurchaseListScreen(
                viewModel = viewModel,
                onBack = { navController.popBackStack() },
                onOpen = { navController.navigate(Routes.purchaseDetail(it)) }
            )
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
                onCreated = { navController.navigate(Routes.purchaseDetail(it)) }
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
            CaptureScreen(
                caption = entry.arguments?.getString(Routes.ARG_CAPTION).orEmpty(),
                machineCode = entry.arguments?.getString(Routes.ARG_MACHINE_CODE),
                machineLabel = entry.arguments?.getString(Routes.ARG_MACHINE_LABEL) ?: "机台",
                photoFiles = container.photoFiles,
                onCaptured = { path ->
                    // 成品路径交回发起页，由发起页完成上传。
                    navController.previousBackStackEntry
                        ?.savedStateHandle
                        ?.set(Routes.RESULT_CAPTURED_PATH, path)
                    navController.popBackStack()
                },
                onCancel = { navController.popBackStack() }
            )
        }
    }
}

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
