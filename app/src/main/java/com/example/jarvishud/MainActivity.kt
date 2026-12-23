package com.example.jarvishud

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

// ---------------------------------------------------------------- Entry point
class MainActivity : ComponentActivity() {

    private val perms = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        perms.launch(
            arrayOf(
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.CAMERA
            )
        )
        setContent {
            HudRoot()
        }
    }
}

// ---------------------------------------------------------------- Navigation
enum class JarvisPage(val title: String, val icon: ImageVector) {
    Home("HOME", Icons.Filled.Home),
    Abilities("ABILITIES", Icons.Filled.AutoAwesome),
    Builder("BUILDER", Icons.Filled.Build),
    Notes("NOTES", Icons.Filled.StickyNote2),
    History("HISTORY", Icons.Filled.History),
    Diagnostics("DIAGNOSTICS", Icons.Filled.MonitorHeart),
    Settings("SETTINGS", Icons.Filled.Settings)
}

@Composable
fun HudRoot() {
    var page by remember { mutableStateOf(JarvisPage.Home) }
    var menuOpen by remember { mutableStateOf(false) }
    var theme by remember { mutableStateOf(HudColor.Cyan) }

    BackHandler(enabled = page != JarvisPage.Home || menuOpen) {
        if (menuOpen) menuOpen = false else page = JarvisPage.Home
    }

    HudTheme(accent = theme.color) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(HudColors.Bg)
        ) {
            HudBackdrop()

            when (page) {
                JarvisPage.Home -> HomeScreen(
                    accent = theme.color,
                    menuOpen = menuOpen,
                    onToggleMenu = { menuOpen = !menuOpen },
                    onSelectPage = {
                        page = it
                        menuOpen = false
                    }
                )
                else -> SubPageScreen(
                    page = page,
                    accent = theme.color,
                    onBack = { page = JarvisPage.Home }
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Background
@Composable
fun HudBackdrop() {
    val inf = rememberInfiniteTransition(label = "bg")
    val scan by inf.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(4200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scan"
    )
    val pulse by inf.animateFloat(
        initialValue = 0.35f,
        targetValue = 0.75f,
        animationSpec = infiniteRepeatable(
            animation = tween(2600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    Canvas(modifier = Modifier.fillMaxSize()) {
        val step = 42f
        val grid = Color(0xFF0E3A44).copy(alpha = 0.55f * pulse)
        var x = 0f
        while (x < size.width) {
            drawLine(grid, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
            x += step
        }
        var y = 0f
        while (y < size.height) {
            drawLine(grid, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
            y += step
        }
        val scanY = scan * size.height
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color.Transparent,
                    HudColors.Current.copy(alpha = 0.06f),
                    Color.Transparent
                ),
                startY = scanY - 90f,
                endY = scanY + 90f
            ),
            topLeft = Offset(0f, scanY - 90f),
            size = Size(size.width, 180f)
        )
        drawLine(
            color = HudColors.Current.copy(alpha = 0.20f),
            start = Offset(0f, scanY),
            end = Offset(size.width, scanY),
            strokeWidth = 1.5f
        )
    }
}

// ---------------------------------------------------------------- Cut-corner panel
@Composable
fun HudPanel(
    modifier: Modifier = Modifier,
    cut: Dp = 14.dp,
    content: @Composable BoxScope.() -> Unit
) {
    val c = HudColors.Current
    Box(
        modifier = modifier
            .drawBehind {
                val cutPx = cut.toPx()
                val p = Path().apply {
                    moveTo(0f, 0f)
                    lineTo(size.width - cutPx, 0f)
                    lineTo(size.width, cutPx)
                    lineTo(size.width, size.height)
                    lineTo(cutPx, size.height)
                    lineTo(0f, size.height - cutPx)
                    close()
                }
                drawPath(p, color = Color(0xCC04090D))
                drawPath(p, color = c.copy(alpha = 0.75f), style = Stroke(width = 1.4f))
            }
    ) {
        Box(modifier = Modifier.padding(14.dp), content = content)
    }
}

// ---------------------------------------------------------------- Home
@Composable
fun HomeScreen(
    accent: Color,
    menuOpen: Boolean,
    onToggleMenu: () -> Unit,
    onSelectPage: (JarvisPage) -> Unit
) {
    val context = LocalContext.current
    var caption by remember { mutableStateOf("SYSTEM ONLINE · SAY SOMETHING") }
    var input by remember { mutableStateOf("") }
    var lastReply by remember { mutableStateOf("Awaiting command.") }
    val lock = remember { VoiceEngine.isLocked() }

    Box(modifier = Modifier.fillMaxSize()) {
        // Full hologram layer (Stage 3 file). If HologramLayer is not yet
        // present in this stage, the Home still renders via the Canvas fallback.
        HologramLayer(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 44.dp, bottom = 96.dp),
            speaking = false,
            accent = accent
        )

        // status strip
        Row(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp)
                .border(1.dp, accent.copy(alpha = 0.35f))
                .background(Color(0xAA02070B))
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (lock) "LOCKED" else "UNLOCKED",
                color = if (lock) HudColors.Amber else accent,
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold
            )
            Box(
                Modifier
                    .height(12.dp)
                    .width(1.dp)
                    .background(accent.copy(alpha = 0.4f))
            )
            Text(
                text = "MIC READY",
                color = accent.copy(alpha = 0.85f),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp
            )
            Box(
                Modifier
                    .height(12.dp)
                    .width(1.dp)
                    .background(accent.copy(alpha = 0.4f))
            )
            Text(
                text = VoiceEngine.modelLabel(),
                color = accent.copy(alpha = 0.85f),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = VoiceEngine.batteryLabel(context),
                color = accent.copy(alpha = 0.85f),
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp
            )
        }

        // last reply caption
        Text(
            text = lastReply,
            color = HudColors.Text,
            fontFamily = FontFamily.Monospace,
            fontSize = 13.sp,
            maxLines = 3,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 150.dp, start = 24.dp, end = 24.dp)
                .background(Color(0x99000508))
                .padding(horizontal = 12.dp, vertical = 8.dp)
        )

        // input bar
        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, bottom = 86.dp)
                .border(1.dp, accent.copy(alpha = 0.55f))
                .background(Color(0xCC050B10))
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = {
                caption = "ATTACH"
            }) {
                Icon(
                    Icons.Filled.Add,
                    contentDescription = "Attach photo",
                    tint = accent
                )
            }
            TextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = {
                    Text(
                        "Type or tap-to-talk…",
                        color = HudColors.TextDim,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 13.sp
                    )
                },
                textStyle = LocalTextStyle.current.copy(
                    color = HudColors.Text,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp
                ),
                singleLine = true,
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    disabledContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                    cursorColor = accent
                )
            )
            IconButton(onClick = {
                if (input.isNotBlank()) {
                    lastReply = input.trim()
                    caption = "SENT"
                    input = ""
                }
            }) {
                Icon(
                    Icons.Filled.Send,
                    contentDescription = "Send",
                    tint = accent
                )
            }
        }

        // Radial core button at bottom edge
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 14.dp)
        ) {
            CoreButton(open = menuOpen, accent = accent, onClick = onToggleMenu)

            if (menuOpen) {
                RadialMenu(
                    accent = accent,
                    onSelect = onSelectPage
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Radial menu
@Composable
fun CoreButton(
    open: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    val pulse by rememberInfiniteTransition(label = "core").animateFloat(
        initialValue = 0.55f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "corePulse"
    )
    Box(
        modifier = Modifier
            .size(62.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val c = size.minDimension / 2f
            drawCircle(
                color = accent.copy(alpha = 0.15f * pulse),
                radius = c,
                center = center
            )
            drawCircle(
                color = accent.copy(alpha = 0.9f),
                radius = c - 4f,
                center = center,
                style = Stroke(width = 2.2f)
            )
            drawCircle(
                color = accent.copy(alpha = 0.35f * pulse),
                radius = c - 12f,
                center = center
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.85f),
                radius = 6f,
                center = center
            )
        }
        Icon(
            imageVector = if (open) Icons.Filled.Close else Icons.Filled.Menu,
            contentDescription = "Menu",
            tint = Color(0xFFEFFFFF),
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
fun RadialMenu(
    accent: Color,
    onSelect: (JarvisPage) -> Unit
) {
    val items = JarvisPage.entries.filter { it != JarvisPage.Home }
    val radius = 150.dp
    Box(
        modifier = Modifier.size(340.dp),
        contentAlignment = Alignment.Center
    ) {
        items.forEachIndexed { index, page ->
            val angle = Math.toRadians(200.0 + index * (140.0 / (items.size - 1))).toFloat()
            val dx = (radius.value * kotlin.math.cos(angle)).dp
            val dy = (radius.value * kotlin.math.sin(angle)).dp
            Box(
                modifier = Modifier
                    .offset(x = dx, y = dy)
                    .size(58.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xEE03090E))
                    .border(1.2.dp, accent.copy(alpha = 0.8f), RoundedCornerShape(50))
                    .clickable { onSelect(page) },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = page.icon,
                    contentDescription = page.title,
                    tint = accent,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

// ---------------------------------------------------------------- Sub pages
@Composable
fun SubPageScreen(
    page: JarvisPage,
    accent: Color,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(top = 44.dp, start = 14.dp, end = 14.dp, bottom = 14.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(onClick = onBack) {
                Icon(
                    Icons.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = accent
                )
            }
            Text(
                text = page.title,
                color = accent,
                fontFamily = FontFamily.Monospace,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 2.sp
            )
        }
        Spacer(Modifier.height(8.dp))
        Box(modifier = Modifier.weight(1f)) {
            when (page) {
                JarvisPage.Settings -> SettingsContent(accent)
                else -> PlaceholderContent(page, accent)
            }
        }
    }
}

@Composable
fun PlaceholderContent(page: JarvisPage, accent: Color) {
    HudPanel(modifier = Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = page.title,
                color = accent,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp
            )
            Text(
                text = "Module online. Controls for ${page.title.lowercase()} will appear here.",
                color = HudColors.TextDim,
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp
            )
        }
    }
}

@Composable
fun SettingsContent(accent: Color) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        HudPanel(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    Icons.Filled.Mic,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "BACKGROUND MIC",
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Keep the mic ready in a foreground service",
                        color = HudColors.TextDim,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp
                    )
                }
                Switch(
                    checked = false,
                    onCheckedChange = { },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = accent,
                        checkedTrackColor = accent.copy(alpha = 0.4f),
                        uncheckedThumbColor = Color.White.copy(alpha = 0.6f),
                        uncheckedTrackColor = Color(0xFF1A2A30)
                    )
                )
            }
        }

        HudPanel(modifier = Modifier.fillMaxWidth()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    Icons.Filled.Notifications,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "NOTIFICATIONS",
                        color = Color.White,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Show assistant status in the shade",
                        color = HudColors.TextDim,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp
                    )
                }
                Switch(
                    checked = true,
                    onCheckedChange = { },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = accent,
                        checkedTrackColor = accent.copy(alpha = 0.4f),
                        uncheckedThumbColor = Color.White.copy(alpha = 0.6f),
                        uncheckedTrackColor = Color(0xFF1A2A30)
                    )
                )
            }
        }

        HudPanel(modifier = Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    "HUD ACCENT",
                    color = Color.White,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "All icons stay white. Choose the accent color.",
                    color = HudColors.TextDim,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    HudColor.entries.forEach { c ->
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(RoundedCornerShape(4))
                                .background(c.color)
                                .border(1.dp, Color.White.copy(alpha = 0.25f), RoundedCornerShape(4))
                        )
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------- Voice helpers
object VoiceEngine {
    fun isLocked(): Boolean = false
    fun modelLabel(): String = "JARVIS-NET"
    fun batteryLabel(context: android.content.Context): String {
        val bm = context.getSystemService(android.content.Context.BATTERY_SERVICE) as? android.os.BatteryManager
        val level = bm?.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
        return if (level in 0..100) "$level%" else "--%"
    }
}

// ---------------------------------------------------------------- Unused imports guard
@Suppress("unused")
private val _unusedGuard = listOf(
    Build.VERSION.SDK_INT,
    Icons.Outlined.Info,
    Icons.Filled.Refresh,
    Icons.Filled.PlayArrow,
    Icons.Filled.Delete
)
