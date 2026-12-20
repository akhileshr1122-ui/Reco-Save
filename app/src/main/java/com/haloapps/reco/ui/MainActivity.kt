package com.haloapps.reco.ui

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavDestination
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
import com.haloapps.reco.ui.theme.Reco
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
    Chats("chats", "Chats", Icons.Filled.ChatBubble),
    Deleted("deleted", "Deleted", Icons.Filled.Delete),
    Media("media", "Media", Icons.Filled.PhotoLibrary),
    More("more", "More", Icons.Filled.MoreHoriz),
}

@Composable
private fun RecoApp(vm: RecoViewModel, openApp: String?, openChat: String?) {
    val nav = rememberNavController()
    val backStack by nav.currentBackStackEntryAsState()
    val current = backStack?.destination
    val onTab = Tab.entries.any { t -> current?.hierarchy?.any { it.route == t.route } == true }

    // Each screen draws below the status bar once; the tab bar sits above the gesture bar.
    val topColor = when {
        current?.route == Tab.More.route -> Reco.Grouped
        current?.route?.startsWith("chat/") == true -> Color(0xFFF9F9F9)
        else -> Reco.White
    }
    Column(Modifier.fillMaxSize().background(topColor)) {
        NavHost(
            navController = nav,
            startDestination = Tab.Chats.route,
            modifier = Modifier.weight(1f).statusBarsPadding(),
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

        if (onTab) {
            TabBar(current) { tab ->
                nav.navigate(tab.route) {
                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        } else {
            Spacer(Modifier.navigationBarsPadding())
        }
    }

    // If opened from a "deleted message" notification, jump straight to that chat.
    LaunchedEffect(openApp, openChat) {
        if (!openApp.isNullOrEmpty() && !openChat.isNullOrEmpty()) {
            nav.navigate(chatRoute(openApp, openChat))
        }
    }
}

@Composable
private fun TabBar(current: NavDestination?, onSelect: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(Color(0xFFF9F9F9))) {
        HorizontalDivider(thickness = 0.5.dp, color = Color(0xFFD1D1D6))
        Row(Modifier.fillMaxWidth().navigationBarsPadding().height(56.dp)) {
            Tab.entries.forEach { tab ->
                val selected = current?.hierarchy?.any { it.route == tab.route } == true
                val tint = if (selected) Reco.Blue else Reco.Secondary
                Column(
                    Modifier.weight(1f).fillMaxHeight().clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                    ) { onSelect(tab) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(tab.icon, tab.label, tint = tint, modifier = Modifier.size(26.dp))
                    Spacer(Modifier.height(2.dp))
                    Text(tab.label, fontSize = 10.sp, fontWeight = FontWeight.Medium, color = tint)
                }
            }
        }
    }
}

private fun chatRoute(app: String, chat: String) =
    "chat/${URLEncoder.encode(app, "UTF-8")}/${URLEncoder.encode(chat, "UTF-8")}"

private fun decode(s: String?): String = if (s == null) "" else URLDecoder.decode(s, "UTF-8")
