package com.haloapps.reco.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import com.haloapps.reco.ui.theme.Reco
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/* ----------------------------- Dates ----------------------------- */

fun formatTime(ts: Long): String = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(ts))

private fun daysAgo(ts: Long): Int {
    val start = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    }.timeInMillis
    if (ts >= start) return 0
    return (((start - ts) / (24L * 60 * 60 * 1000)) + 1).toInt()
}

fun formatDay(ts: Long): String = when (daysAgo(ts)) {
    0 -> "Today"
    1 -> "Yesterday"
    else -> SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(ts))
}

fun formatWhen(ts: Long): String = "${formatDay(ts)} · ${formatTime(ts)}"

/** Chat list style: time today, "Yesterday", weekday this week, otherwise a short date. */
fun formatListTime(ts: Long): String = when (val d = daysAgo(ts)) {
    0 -> formatTime(ts)
    1 -> "Yesterday"
    in 2..6 -> SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(ts))
    else -> SimpleDateFormat("M/d/yy", Locale.getDefault()).format(Date(ts))
}

/** Separator inside a chat, e.g. "Today 6:44 PM" or "Tue, Nov 10 at 6:44 PM". */
fun formatSeparator(ts: Long): String = when (val d = daysAgo(ts)) {
    0 -> "Today ${formatTime(ts)}"
    1 -> "Yesterday ${formatTime(ts)}"
    in 2..6 -> SimpleDateFormat("EEEE", Locale.getDefault()).format(Date(ts)) + " ${formatTime(ts)}"
    else -> SimpleDateFormat("EEE, MMM d", Locale.getDefault()).format(Date(ts)) + " at ${formatTime(ts)}"
}

/* ----------------------------- Headers ----------------------------- */

@Composable
fun LargeTitle(text: String, subtitle: String? = null, background: Color = Reco.White) {
    Column(
        Modifier.fillMaxWidth().background(background).padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp),
    ) {
        Text(text, fontSize = 34.sp, fontWeight = FontWeight.Bold, color = Reco.Label, letterSpacing = (-0.5).sp)
        if (subtitle != null) {
            Spacer(Modifier.height(2.dp))
            Text(subtitle, fontSize = 15.sp, color = Reco.Secondary)
        }
    }
}

@Composable
fun SearchPill(value: String, onChange: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)
            .background(Reco.Fill, RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, null, tint = Reco.Secondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(6.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Search", fontSize = 17.sp, color = Reco.Secondary)
            BasicTextField(
                value = value,
                onValueChange = onChange,
                singleLine = true,
                textStyle = TextStyle(fontSize = 17.sp, color = Reco.Label),
                cursorBrush = SolidColor(Reco.Blue),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (value.isNotEmpty()) {
            Icon(
                Icons.Filled.Cancel, "Clear", tint = Reco.Secondary,
                modifier = Modifier.size(18.dp).clip(CircleShape).clickable { onChange("") },
            )
        }
    }
}

/** "All · WhatsApp · Messages · Telegram" filter. */
@Composable
fun AppFilter(apps: List<String>, selected: String?, onSelect: (String?) -> Unit) {
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Chip("All", selected == null) { onSelect(null) }
        apps.forEach { a -> Chip(a, selected == a) { onSelect(a) } }
    }
}

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    Text(
        text,
        fontSize = 15.sp,
        fontWeight = FontWeight.Medium,
        color = if (on) Reco.White else Reco.Label,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) Reco.Label else Reco.Fill)
            .clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 7.dp),
    )
}

/* ----------------------------- Avatars ----------------------------- */

/** Up to two letters; empty for names with no letters (like phone numbers), which show a person icon. */
fun initials(name: String): String {
    val words = name.trim().split(Regex("\\s+")).mapNotNull { w -> w.firstOrNull { it.isLetter() } }
    return when {
        words.isEmpty() -> ""
        words.size == 1 -> words[0].uppercaseChar().toString()
        else -> "${words[0].uppercaseChar()}${words[1].uppercaseChar()}"
    }
}

/** Gray contact circle with initials, plus the source app's icon in the corner. */
@Composable
fun Avatar(name: String, pkg: String?, size: Dp = 52.dp, showBadge: Boolean = true) {
    Box(Modifier.size(size)) {
        Box(
            Modifier.size(size).clip(CircleShape)
                .background(Brush.verticalGradient(listOf(Reco.AvatarTop, Reco.AvatarBottom))),
            Alignment.Center,
        ) {
            val letters = initials(name)
            if (letters.isEmpty()) {
                Icon(Icons.Filled.Person, null, tint = Reco.White, modifier = Modifier.size(size * 0.6f))
            } else {
                Text(letters, color = Reco.White, fontWeight = FontWeight.SemiBold, fontSize = (size.value * 0.38f).sp)
            }
        }
        if (showBadge && pkg != null) {
            val badge = size * 0.4f
            Box(
                Modifier.align(Alignment.BottomEnd).size(badge).clip(CircleShape).background(Reco.White)
                    .border(1.5.dp, Reco.White, CircleShape).padding(1.5.dp),
            ) { AppIcon(pkg, badge) }
        }
    }
}

@Composable
fun AppIcon(pkg: String?, size: Dp) {
    val ctx = LocalContext.current
    val px = with(androidx.compose.ui.platform.LocalDensity.current) { size.roundToPx() }.coerceAtLeast(1)
    val bmp: ImageBitmap? = remember(pkg, px) {
        pkg?.let {
            runCatching { ctx.packageManager.getApplicationIcon(it).toBitmap(px, px).asImageBitmap() }.getOrNull()
        }
    }
    if (bmp != null) {
        Image(bmp, null, Modifier.size(size).clip(CircleShape))
    } else {
        Box(Modifier.size(size).clip(CircleShape).background(Reco.Fill))
    }
}

/* ----------------------------- Lists ----------------------------- */

@Composable
fun RowDivider(start: Dp = 0.dp) {
    HorizontalDivider(Modifier.padding(start = start), thickness = 0.5.dp, color = Reco.Separator)
}

@Composable
fun CountBadge(text: String, color: Color = Reco.Red) {
    Text(
        text, color = Reco.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.background(color, RoundedCornerShape(50)).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}

@Composable
fun EmptyState(title: String, body: String) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 40.dp, vertical = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Reco.Label, textAlign = TextAlign.Center)
        Spacer(Modifier.height(8.dp))
        Text(body, fontSize = 15.sp, color = Reco.Secondary, textAlign = TextAlign.Center)
    }
}

/* ----------------------------- Grouped settings (iOS style) ----------------------------- */

@Composable
fun SectionHeader(text: String) {
    Text(
        text.uppercase(), fontSize = 13.sp, color = Reco.Secondary,
        modifier = Modifier.padding(start = 36.dp, end = 36.dp, top = 24.dp, bottom = 6.dp),
    )
}

@Composable
fun SectionFooter(text: String) {
    Text(
        text, fontSize = 13.sp, color = Reco.Secondary,
        modifier = Modifier.padding(start = 36.dp, end = 36.dp, top = 6.dp),
    )
}

@Composable
fun Section(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp).clip(RoundedCornerShape(12.dp)).background(Reco.White),
    ) { content() }
}

@Composable
fun SettingRow(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
    titleColor: Color = Reco.Label,
    divider: Boolean = true,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    Column {
        Row(
            Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
                .padding(horizontal = 16.dp, vertical = if (subtitle != null) 10.dp else 13.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (leading != null) {
                leading(); Spacer(Modifier.width(12.dp))
            }
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 17.sp, color = titleColor)
                if (subtitle != null) Text(subtitle, fontSize = 13.sp, color = Reco.Secondary)
            }
            if (trailing != null) {
                Spacer(Modifier.width(8.dp)); trailing()
            }
        }
        if (divider) RowDivider(start = if (leading != null) 56.dp else 16.dp)
    }
}

@Composable
fun IosSwitch(checked: Boolean, onChange: (Boolean) -> Unit) {
    Switch(
        checked = checked,
        onCheckedChange = onChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = Reco.White, checkedTrackColor = Reco.Green, checkedBorderColor = Reco.Green,
            uncheckedThumbColor = Reco.White, uncheckedTrackColor = Reco.Separator, uncheckedBorderColor = Reco.Separator,
        ),
    )
}

/**
 * A permission Reco needs, as a switch that works both ways: switching it on asks for it, switching
 * it off takes you to where Android lets you take it back. The switch shows what Android reports,
 * so it only moves once the change is made.
 */
@Composable
fun PermissionRow(
    title: String,
    body: String,
    granted: Boolean,
    divider: Boolean = true,
    onTurnOff: () -> Unit,
    onTurnOn: () -> Unit,
) {
    SettingRow(
        title = title, subtitle = body, divider = divider,
        onClick = { if (granted) onTurnOff() else onTurnOn() },
        trailing = { IosSwitch(granted) { on -> if (on) onTurnOn() else onTurnOff() } },
    )
}
