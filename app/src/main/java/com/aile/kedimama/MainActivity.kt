package com.aile.kedimama

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import androidx.navigation.navDeepLink
import com.aile.kedimama.ui.auth.AuthScreen
import com.aile.kedimama.ui.family.FamilyScreen
import com.aile.kedimama.ui.gate.GateScreen
import com.aile.kedimama.ui.gate.GateViewModel
import com.aile.kedimama.ui.history.HistoryScreen
import com.aile.kedimama.ui.home.HomeScreen
import com.aile.kedimama.ui.intro.IntroScreen
import com.aile.kedimama.ui.meal.MealDetailScreen
import com.aile.kedimama.ui.members.MembersScreen
import com.aile.kedimama.ui.navigation.Routes
import com.aile.kedimama.ui.schedule.ScheduleScreen
import com.aile.kedimama.ui.settings.SettingsScreen
import com.aile.kedimama.ui.theme.KediMamaTheme
import com.aile.kedimama.ui.update.UpdateCoordinator
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private var navController: NavHostController? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            KediMamaTheme {
                // Güncelleme denetimi en dışta: zorunlu güncellemede tüm içeriği kilitler.
                UpdateCoordinator {
                    val controller = rememberNavController()
                    navController = controller

                    // Uygulama zaten açıkken bildirimden gelirse derin bağlantıyı işle.
                    LaunchedEffect(controller, intent) {
                        if (intent.data != null) controller.handleDeepLink(intent)
                    }

                    val notificationPermLauncher = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestPermission()
                    ) { /* sonuç arayüzde ayrıca durdurulmaz; sistem izin kutusunu gösterir */ }

                    AppNavHost(
                        controller = controller,
                        onRequestNotificationsPermission = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                notificationPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        },
                    )
                }
            }
        }

        // İlk açılışta bildirimden gelen derin bağlantı da işlenir.
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent) {
        navController?.handleDeepLink(intent)
    }
}

@Composable
private fun AppNavHost(
    controller: NavHostController,
    onRequestNotificationsPermission: () -> Unit,
) {
    NavHost(
        navController = controller,
        startDestination = Routes.GATE,
    ) {
        composable(Routes.GATE) {
            GateScreen(
                onNavigate = { destination ->
                    when (destination) {
                        GateViewModel.Destination.INTRO -> controller.navigate(Routes.INTRO) {
                            popUpTo(Routes.GATE) { inclusive = true }
                        }
                        GateViewModel.Destination.AUTH -> controller.navigate(Routes.AUTH) {
                            popUpTo(Routes.GATE) { inclusive = true }
                        }
                        GateViewModel.Destination.FAMILY -> controller.navigate(Routes.FAMILY) {
                            popUpTo(Routes.GATE) { inclusive = true }
                        }
                        GateViewModel.Destination.HOME -> controller.navigate(Routes.HOME) {
                            popUpTo(Routes.GATE) { inclusive = true }
                        }
                    }
                },
            )
        }

        // İlk kurulumda (yalnızca bir kez) gösterilen tanıtım.
        composable(Routes.INTRO) {
            IntroScreen(
                isFirstRun = true,
                onDone = {
                    controller.navigate(Routes.AUTH) {
                        popUpTo(Routes.INTRO) { inclusive = true }
                    }
                },
                onRequestNotificationsPermission = onRequestNotificationsPermission,
            )
        }

        // Tanıtımın Ayarlar'dan tekrar açılan (salt okunur) hâli.
        composable(Routes.ABOUT) {
            IntroScreen(
                isFirstRun = false,
                onDone = { controller.popBackStack() },
            )
        }

        composable(Routes.AUTH) {
            AuthScreen(
                onDone = {
                    controller.navigate(Routes.FAMILY) {
                        popUpTo(Routes.AUTH) { inclusive = true }
                    }
                },
            )
        }

        composable(Routes.FAMILY) {
            FamilyScreen(
                onDone = {
                    controller.navigate(Routes.HOME) {
                        popUpTo(Routes.GATE) { inclusive = true }
                    }
                },
                onOpenHome = {
                    controller.navigate(Routes.HOME) {
                        popUpTo(Routes.GATE) { inclusive = true }
                    }
                },
            )
        }

        composable(Routes.HOME) {
            HomeScreen(
                onOpenSchedule = { controller.navigate(Routes.SCHEDULE) },
                onOpenHistory = { controller.navigate(Routes.HISTORY) },
                onOpenMembers = { controller.navigate(Routes.MEMBERS) },
                onOpenSettings = { controller.navigate(Routes.SETTINGS) },
                onOpenMeal = { familyId, mealId ->
                    controller.navigate(Routes.mealDetail(familyId, mealId))
                },
            )
        }

        composable(
            route = Routes.MEAL_DETAIL,
            arguments = listOf(
                navArgument(Routes.ARG_FAMILY_ID) { type = NavType.StringType },
                navArgument(Routes.ARG_MEAL_ID) { type = NavType.StringType },
            ),
            deepLinks = listOf(navDeepLink { uriPattern = Routes.DEEP_LINK_MEAL }),
        ) {
            MealDetailScreen(onBack = { controller.popBackStack() })
        }

        composable(Routes.SCHEDULE) {
            ScheduleScreen(onBack = { controller.popBackStack() })
        }

        composable(Routes.HISTORY) {
            HistoryScreen(onBack = { controller.popBackStack() })
        }

        composable(Routes.MEMBERS) {
            MembersScreen(
                onBack = { controller.popBackStack() },
                onLeftFamily = {
                    controller.navigate(Routes.FAMILY) {
                        popUpTo(Routes.GATE) { inclusive = true }
                    }
                },
            )
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                onBack = { controller.popBackStack() },
                onOpenIntro = { controller.navigate(Routes.ABOUT) },
                onSignedOut = {
                    controller.navigate(Routes.GATE) {
                        popUpTo(Routes.GATE) { inclusive = true }
                    }
                },
                onRequestNotificationsPermission = onRequestNotificationsPermission,
            )
        }
    }
}
