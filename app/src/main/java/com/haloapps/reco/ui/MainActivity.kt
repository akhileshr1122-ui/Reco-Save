package com.haloapps.reco.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PermMedia
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavDestination.Companion.hierarchy
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.haloapps.reco.ui.screens.ChatDetailScreen
import com.haloapps.reco.ui.screens.ChatsScreen
import com.haloapps.reco.ui.screens.DeletedScreen
import com.haloapps.reco.ui.screens.MediaScreen
import com.haloapps.reco.ui.screens.MoreScreen
import com.haloapps.reco.ui.theme.RecoTheme
import java.net.URLDecoder
import java.net.URLEncoder

class MainActivity : ComponentActivity() {
    private val vm: RecoViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val openApp = intent?.getStringExtra(com.haloapps.reco.capture.Alerts.EXTRA_APP)
        val openChat = intent?.getStringExtra(com.haloapps.reco.capture.Alerts.EXTRA_CHAT)
        setContent {
            RecoTheme {
                RecoApp(vm, openApp, openChat)
            }
        }
    }
}

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    Chats("chats", "Chats", Icons.AutoMirrored.Filled.Chat),
    Deleted("deleted", "Deleted", Icons.Filled.DeleteForever),
    Media("media", "Media", Icons.Filled.PermMedia),
    More("more", "More", Icons.Filled.MoreHoriz),
}

@Composable
private fun RecoApp(vm: RecoViewModel, openApp: String?, openChat: String?) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination

    Scaffold(
        bottomBar = {
            val onTab = Tab.entries.any { t -> current?.hierarchy?.any { it.route == t.route } == true }
            if (onTab) {
                NavigationBar {
                    Tab.entries.forEach { tab ->
                        val selected = current?.hierarchy?.any { it.route == tab.route } == true
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                nav.navigate(tab.route) {
                                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, tab.label) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Tab.Chats.route,
            modifier = Modifier.padding(padding),
        ) {
            composable(Tab.Chats.route) {
                ChatsScreen(vm, onOpen = { app, chat -> nav.navigate(chatRoute(app, chat)) })
            }
            composable(Tab.Deleted.route) {
                DeletedScreen(vm, onOpen = { app, chat -> nav.navigate(chatRoute(app, chat)) })
            }
            composable(Tab.Media.route) { MediaScreen(vm) }
            composable(Tab.More.route) { MoreScreen(vm) }
            composable("chat/{app}/{chat}") { entry ->
                val app = decode(entry.arguments?.getString("app"))
                val chat = decode(entry.arguments?.getString("chat"))
                ChatDetailScreen(vm, app, chat, onBack = { nav.popBackStack() })
            }
        }
    }

    // If opened from a "deleted message" notification, jump straight to that chat.
    androidx.compose.runtime.LaunchedEffect(openApp, openChat) {
        if (!openApp.isNullOrEmpty() && !openChat.isNullOrEmpty()) {
            nav.navigate(chatRoute(openApp, openChat))
        }
    }
}

private fun chatRoute(app: String, chat: String) =
    "chat/${URLEncoder.encode(app, "UTF-8")}/${URLEncoder.encode(chat, "UTF-8")}"

private fun decode(s: String?): String = if (s == null) "" else URLDecoder.decode(s, "UTF-8")
