package com.example.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddAPhoto
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.outlined.AddAPhoto
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.R
import com.example.data.local.OfflineDraftDatabase
import com.example.data.repository.CivicDirectoryRepository
import com.example.data.repository.CivicRepository
import com.example.ui.screens.AuthScreen
import com.example.ui.screens.CreateReportScreen
import com.example.ui.screens.FeedAndMapScreen
import com.example.ui.screens.ImpactProfileScreen
import com.example.ui.screens.ModerationScreen
import com.example.ui.screens.ReportDetailScreen
import com.example.util.ConnectivityObserver
import com.example.viewmodel.CreateReportViewModel
import com.example.viewmodel.FeedViewModel
import com.example.viewmodel.ProfileModerationViewModel
import com.example.viewmodel.ReportDetailViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

object CivicRoutes {
    const val FEED = "feed"
    const val CREATE = "create"
    const val IMPACT = "impact"
    const val DETAIL = "detail/{reportId}"
    const val MODERATION = "moderation"

    fun detailRoute(reportId: String) = "detail/$reportId"
}

@Composable
fun CommunityEyeApp() {
    var currentUser by remember { mutableStateOf(Firebase.auth.currentUser) }

    DisposableEffect(Unit) {
        val listener = FirebaseAuth.AuthStateListener { auth ->
            currentUser = auth.currentUser
        }
        Firebase.auth.addAuthStateListener(listener)
        onDispose { Firebase.auth.removeAuthStateListener(listener) }
    }

    val user = currentUser
    if (user == null) {
        AuthScreen(onAuthSuccess = { currentUser = Firebase.auth.currentUser })
    } else {
        key(user.uid) {
            AuthenticatedCommunityEyeShell(currentUserId = user.uid)
        }
    }
}

@Composable
private fun AuthenticatedCommunityEyeShell(currentUserId: String) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val feedViewModel: FeedViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                val draftDao = OfflineDraftDatabase.getInstance(app).pendingDraftDao()
                FeedViewModel(
                    repository = CivicRepository(db),
                    draftDao = draftDao,
                    connectivityObserver = ConnectivityObserver(app),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val createViewModel: CreateReportViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                val draftDao = OfflineDraftDatabase.getInstance(app).pendingDraftDao()
                CreateReportViewModel(
                    repository = CivicRepository(db),
                    draftDao = draftDao,
                    connectivityObserver = ConnectivityObserver(app),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val profileViewModel: ProfileModerationViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY])
                val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                ProfileModerationViewModel(
                    repository = CivicRepository(db),
                    currentUserId = currentUserId
                )
            }
        }
    )

    val showTopLevelChrome = currentRoute in setOf(CivicRoutes.FEED, CivicRoutes.CREATE, CivicRoutes.IMPACT)

    val navItems = listOf(
        Triple(CivicRoutes.FEED, stringResource(R.string.nav_feed), Icons.Filled.Home to Icons.Outlined.Home),
        Triple(CivicRoutes.CREATE, stringResource(R.string.nav_report), Icons.Filled.AddAPhoto to Icons.Outlined.AddAPhoto),
        Triple(CivicRoutes.IMPACT, stringResource(R.string.nav_impact), Icons.Filled.EmojiEvents to Icons.Outlined.EmojiEvents)
    )

    fun navigateTopLevel(route: String) {
        navController.navigate(route) {
            popUpTo(CivicRoutes.FEED) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 640.dp && showTopLevelChrome

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            floatingActionButton = {
                if (currentRoute == CivicRoutes.FEED) {
                    ExtendedFloatingActionButton(
                        onClick = { navigateTopLevel(CivicRoutes.CREATE) },
                        containerColor = MaterialTheme.colorScheme.secondary,
                        contentColor = MaterialTheme.colorScheme.onSecondary,
                        icon = { Icon(Icons.Default.CameraAlt, contentDescription = null) },
                        text = { Text("Snap & Report") },
                        modifier = Modifier.testTag("camera_first_fab")
                    )
                }
            },
            bottomBar = {
                if (showTopLevelChrome && !useNavRail) {
                    NavigationBar {
                        navItems.forEach { (route, label, icons) ->
                            val selected = currentRoute == route
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTopLevel(route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) icons.first else icons.second,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) },
                                modifier = Modifier.testTag("nav_tab_$route")
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                if (useNavRail) {
                    NavigationRail(modifier = Modifier.fillMaxHeight()) {
                        navItems.forEach { (route, label, icons) ->
                            val selected = currentRoute == route
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTopLevel(route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) icons.first else icons.second,
                                        contentDescription = label
                                    )
                                },
                                label = { Text(label) }
                            )
                        }
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    NavHost(
                        navController = navController,
                        startDestination = CivicRoutes.FEED
                    ) {
                        composable(CivicRoutes.FEED) {
                            FeedAndMapScreen(
                                viewModel = feedViewModel,
                                onOpenReportDetail = { reportId ->
                                    navController.navigate(CivicRoutes.detailRoute(reportId))
                                },
                                onOpenCreateReport = { navigateTopLevel(CivicRoutes.CREATE) }
                            )
                        }

                        composable(CivicRoutes.CREATE) {
                            CreateReportScreen(
                                viewModel = createViewModel,
                                onPublished = { newReportId ->
                                    navigateTopLevel(CivicRoutes.FEED)
                                    navController.navigate(CivicRoutes.detailRoute(newReportId))
                                },
                                onSavedOffline = {
                                    navigateTopLevel(CivicRoutes.FEED)
                                    scope.launch {
                                        snackbarHostState.showSnackbar("Report queued offline. It will auto-sync when online.")
                                    }
                                }
                            )
                        }

                        composable(CivicRoutes.IMPACT) {
                            ImpactProfileScreen(
                                viewModel = profileViewModel,
                                onOpenModeration = {
                                    navController.navigate(CivicRoutes.MODERATION)
                                }
                            )
                        }

                        composable(
                            route = CivicRoutes.DETAIL,
                            arguments = listOf(navArgument("reportId") { type = NavType.StringType })
                        ) { entry ->
                            val reportId = entry.arguments?.getString("reportId").orEmpty()
                            val detailViewModel: ReportDetailViewModel = viewModel(
                                key = "${currentUserId}_$reportId",
                                factory = viewModelFactory {
                                    initializer {
                                        val app = checkNotNull(this[APPLICATION_KEY])
                                        val db = FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
                                        ReportDetailViewModel(
                                            repository = CivicRepository(db),
                                            directoryRepository = CivicDirectoryRepository(),
                                            reportId = reportId,
                                            currentUserId = currentUserId
                                        )
                                    }
                                }
                            )
                            ReportDetailScreen(
                                viewModel = detailViewModel,
                                onBack = { navController.popBackStack() }
                            )
                        }

                        composable(CivicRoutes.MODERATION) {
                            ModerationScreen(
                                viewModel = profileViewModel,
                                onOpenReport = { reportId ->
                                    navController.navigate(CivicRoutes.detailRoute(reportId))
                                },
                                onBack = { navController.popBackStack() }
                            )
                        }
                    }
                }
            }
        }
    }
}
