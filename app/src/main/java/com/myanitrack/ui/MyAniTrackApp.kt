package com.myanitrack.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.navigation.NavHostController
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.myanitrack.core.common.deeplink.DeepLinkTarget
import com.myanitrack.core.model.MediaType
import com.myanitrack.core.ui.ObserveAsEvents
import com.myanitrack.feature.details.navigation.navigateToMediaDetails
import com.myanitrack.feature.profile.navigation.navigateToUserProfile
import com.myanitrack.navigation.AppNavHost
import com.myanitrack.navigation.TopLevelDestination
import com.myanitrack.navigation.isTopLevel
import com.myanitrack.navigation.navigateToTopLevel

/** Giris yapilmis kullanicinin gordugu ana kabuk. */
@Composable
fun MyAniTrackApp(
    isGuest: Boolean = false,
    modifier: Modifier = Modifier,
    navController: NavHostController = rememberNavController(),
    viewModel: DeepLinkViewModel = hiltViewModel(),
) {
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = backStackEntry?.destination

    // Bildirime ya da disaridan gelen baglantiya dokunuldugunda ilgili ekrani ac.
    ObserveAsEvents(viewModel.deepLinks) { target ->
        when (target) {
            is DeepLinkTarget.Media -> {
                val mediaType = MediaType.entries
                    .firstOrNull { it.name == target.mediaTypeName }
                    ?: MediaType.ANIME
                navController.navigateToMediaDetails(mediaType, target.malId)
            }

            is DeepLinkTarget.Profile -> navController.navigateToUserProfile(target.userName)
        }
        viewModel.onDeepLinkHandled()
    }

    // Detay gibi tam ekran hedeflerde alt cubuk gizlenir.
    val showBottomBar = TopLevelDestination.entries.any { currentDestination.isTopLevel(it) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        // Ic ekranlarin kendi Scaffold/TopAppBar-lari durum cubugu boslugunu zaten
        // uyguluyor. Dis kabuk da uygularsa ust cubugun ustunde ikinci bir bos
        // serit olusuyordu; burada yalnizca alt cubugun yuksekligi ayriliyor.
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (!showBottomBar) return@Scaffold
            NavigationBar {
                TopLevelDestination.entries.forEach { destination ->
                    val selected = currentDestination.isTopLevel(destination)
                    NavigationBarItem(
                        selected = selected,
                        onClick = { navController.navigateToTopLevel(destination) },
                        icon = {
                            Icon(
                                imageVector = destination.icon,
                                contentDescription = null,
                            )
                        },
                        label = { Text(stringResource(destination.labelRes)) },
                    )
                }
            }
        },
    ) { padding ->
        AppNavHost(
            navController = navController,
            isGuest = isGuest,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                // Alt cubugun kapladigi alan (gezinme cubugu boslugu dahil) tuketilmis
                // sayilir; ic ekranlar alt boslugu ikinci kez eklemez.
                .consumeWindowInsets(padding),
        )
    }
}
