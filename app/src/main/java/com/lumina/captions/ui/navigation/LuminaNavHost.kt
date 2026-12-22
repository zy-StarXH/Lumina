package com.lumina.captions.ui.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.lumina.captions.di.AppContainer
import com.lumina.captions.ui.common.rememberLuminaViewModel
import com.lumina.captions.ui.editor.EditorScreen
import com.lumina.captions.ui.editor.EditorViewModel
import com.lumina.captions.ui.home.HomeScreen
import com.lumina.captions.ui.home.HomeViewModel
import com.lumina.captions.ui.permissions.PermissionsScreen
import com.lumina.captions.ui.providers.ProvidersScreen
import com.lumina.captions.ui.providers.ProvidersViewModel
import com.lumina.captions.ui.realtime.RealtimeScreen
import com.lumina.captions.ui.realtime.RealtimeViewModel
import com.lumina.captions.ui.settings.SettingsScreen
import com.lumina.captions.ui.settings.SettingsViewModel
import com.lumina.captions.ui.theme.GlassBrushes
import com.lumina.captions.ui.theme.LocalHapticsEnabled
import com.lumina.captions.ui.theme.LocalLuminaExtra
import com.lumina.captions.ui.theme.LocalReduceMotion
import com.lumina.captions.ui.theme.LuminaTheme
import com.lumina.captions.ui.video.VideoScreen
import com.lumina.captions.ui.video.VideoViewModel
import com.lumina.captions.util.NavigationBus

private data class BottomItem(val route: String, val label: String, val icon: ImageVector)

private val bottomItems = listOf(
    BottomItem("home", "首页", Icons.Rounded.Home),
    BottomItem("realtime", "实时", Icons.Rounded.GraphicEq),
    BottomItem("video", "视频", Icons.Rounded.Movie),
    BottomItem("settings", "设置", Icons.Rounded.Tune),
)

@Composable
fun LuminaRoot(container: AppContainer) {
    val navController = rememberNavController()
    val destination by NavigationBus.destination.collectAsStateWithLifecycle()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute in bottomItems.map { it.route }
    val reduceMotion = LocalReduceMotion.current

    Box(Modifier.fillMaxSize()) {
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.fillMaxSize(),
            enterTransition = {
                if (reduceMotion) EnterTransition.None
                else fadeIn(tween(240)) + slideInHorizontally(tween(280)) { it / 16 }
            },
            exitTransition = {
                if (reduceMotion) ExitTransition.None
                else fadeOut(tween(170)) + slideOutHorizontally(tween(210)) { -it / 24 }
            },
            popEnterTransition = {
                if (reduceMotion) EnterTransition.None
                else fadeIn(tween(220)) + slideInHorizontally(tween(260)) { -it / 16 }
            },
            popExitTransition = {
                if (reduceMotion) ExitTransition.None
                else fadeOut(tween(170)) + slideOutHorizontally(tween(210)) { it / 24 }
            },
        ) {
            composable("home") {
                val vm: HomeViewModel = rememberLuminaViewModel { HomeViewModel(container) }
                HomeScreen(
                    viewModel = vm,
                    onNavigate = { route -> navController.navigateTab(route) },
                    onOpenEditor = { taskId -> navController.navigate("editor/$taskId") },
                )
            }
            composable("realtime") {
                val vm: RealtimeViewModel = rememberLuminaViewModel { RealtimeViewModel(container) }
                RealtimeScreen(
                    viewModel = vm,
                    onOpenProviders = { navController.navigate("providers") },
                    onOpenPermissions = { navController.navigate("permissions") },
                )
            }
            composable("video") {
                val vm: VideoViewModel = rememberLuminaViewModel { VideoViewModel(container) }
                VideoScreen(
                    viewModel = vm,
                    onOpenEditor = { taskId -> navController.navigate("editor/$taskId") },
                    onOpenProviders = { navController.navigate("providers") },
                    onOpenPermissions = { navController.navigate("permissions") },
                )
            }
            composable("settings") {
                val vm: SettingsViewModel = rememberLuminaViewModel { SettingsViewModel(container) }
                SettingsScreen(
                    viewModel = vm,
                    onOpenProviders = { navController.navigate("providers") },
                    onOpenPermissions = { navController.navigate("permissions") },
                )
            }
            composable("providers") {
                val vm: ProvidersViewModel = rememberLuminaViewModel { ProvidersViewModel(container) }
                ProvidersScreen(viewModel = vm, onBack = { navController.popBackStack() })
            }
            composable("permissions") {
                PermissionsScreen(onBack = { navController.popBackStack() })
            }
            composable(
                route = "editor/{taskId}",
                arguments = listOf(navArgument("taskId") { type = NavType.LongType }),
            ) { entry ->
                val taskId = entry.arguments?.getLong("taskId") ?: 0L
                val vm: EditorViewModel = rememberLuminaViewModel(key = "editor_$taskId") {
                    EditorViewModel(container, taskId)
                }
                EditorScreen(viewModel = vm, onBack = { navController.popBackStack() })
            }
        }

        if (showBottomBar) {
            GlassBottomBar(
                currentRoute = currentRoute,
                onSelect = { route -> navController.navigateTab(route) },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }

    LaunchedEffect(destination) {
        val target = destination
        if (target != null) {
            NavigationBus.consume()
            if (target in bottomItems.map { it.route }) {
                navController.navigateTab(target)
            } else {
                navController.navigate(target)
            }
        }
    }
}

private fun NavHostController.navigateTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

@Composable
private fun GlassBottomBar(
    currentRoute: String?,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val extra = LocalLuminaExtra.current
    val reduceMotion = LocalReduceMotion.current
    val hapticsEnabled = LocalHapticsEnabled.current
    val haptic = LocalHapticFeedback.current
    val dark = extra.dark
    val shape = RoundedCornerShape(34.dp)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(start = 18.dp, end = 18.dp, bottom = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .shadow(
                    elevation = 22.dp,
                    shape = shape,
                    clip = false,
                    ambientColor = Color.Black.copy(alpha = if (dark) 0.5f else 0.2f),
                    spotColor = colors.secondary.copy(alpha = 0.3f),
                )
                .clip(shape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            if (dark) Color(0xFF121A34).copy(alpha = 0.92f) else Color.White.copy(alpha = 0.86f),
                            if (dark) Color(0xFF0A1022).copy(alpha = 0.92f) else Color(0xFFEDF2FF).copy(alpha = 0.86f),
                        )
                    )
                )
                .border(
                    1.dp,
                    Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = if (dark) 0.38f else 0.95f),
                            Color.White.copy(alpha = if (dark) 0.08f else 0.4f),
                            colors.secondary.copy(alpha = 0.25f),
                        )
                    ),
                    shape,
                )
                .drawWithContent {
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White.copy(alpha = if (dark) 0.08f else 0.5f), Color.Transparent),
                            center = Offset(size.width * 0.25f, 0f),
                            radius = size.width * 0.6f,
                        )
                    )
                    drawContent()
                }
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            bottomItems.forEach { item ->
                val selected = currentRoute == item.route
                val selectedScale by animateFloatAsState(
                    targetValue = if (selected) 1.06f else 1f,
                    animationSpec = tween(if (reduceMotion) 0 else 220),
                    label = "tabScale",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .then(
                            if (selected) {
                                Modifier
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                colors.primary.copy(alpha = if (dark) 0.22f else 0.16f),
                                                colors.secondary.copy(alpha = if (dark) 0.20f else 0.14f),
                                            )
                                        )
                                    )
                                    .border(
                                        1.dp,
                                        colors.primary.copy(alpha = 0.32f),
                                        RoundedCornerShape(28.dp),
                                    )
                            } else Modifier
                        )
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(color = colors.primary.copy(alpha = 0.28f)),
                        ) {
                            if (hapticsEnabled) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (!selected) onSelect(item.route)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.graphicsLayer {
                            scaleX = selectedScale
                            scaleY = selectedScale
                        },
                    ) {
                        Icon(
                            imageVector = item.icon,
                            contentDescription = item.label,
                            tint = if (selected) colors.primary else colors.onSurfaceVariant,
                            modifier = Modifier.size(22.dp),
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = item.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 10.5.sp,
                            ),
                            color = if (selected) colors.primary else colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
