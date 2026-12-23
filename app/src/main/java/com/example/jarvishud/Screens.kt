package com.example.jarvishud

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class HudPage(val label: String, val icon: ImageVector, val angleDeg: Float) {
    HOME("Home", Icons.Default.Home, 90f),
    ABILITIES("Abilities", Icons.Default.Bolt, 50f),
    BUILDER("Builder", Icons.Default.Build, 10f),
    NOTES("Notes", Icons.Default.Description, -30f),
    HISTORY("History", Icons.Default.History, -70f),
    DIAGNOSTICS("Diagnostics", Icons.Default.MonitorHeart, -110f),
    SETTINGS("Settings", Icons.Default.Settings, -150f)
}

enum class HudThemeColor(
    val label: String,
    val primary: Int,
    val accent: Int
) {
    CYAN("Cyan", 0xFF00E5FF.toInt(), 0xFFFFB300.toInt()),
    AMBER("Amber", 0xFFFFB300.toInt(), 0xFF00E5FF.toInt()),
    GREEN("Green", 0xFF00E676.toInt(), 0xFFFFD600.toInt()),
    RED("Red", 0xFFFF5252.toInt(), 0xFFFFB300.toInt()),
    VIOLET("Violet", 0xFFB388FF.toInt(), 0xFF00E5FF.toInt()),
    WHITE("White", 0xFFECEFF1.toInt(), 0xFF90A4AE.toInt())
}

data class HudSettings(
    val theme: HudThemeColor = HudThemeColor.CYAN,
    val backgroundMic: Boolean = false,
    val notifications: Boolean = true,
    val homePicturePath: String? = null,
    val homeDim: Float = 0.45f,
    val hologramPicturePath: String? = null,
    val hologramColor: Int = 0xFF00E5FF.toInt(),
    val hologramIntensity: Float = 0.7f,
    val hologramSize: Float = 0.72f,
    val hologramY: Float = 0.52f,
    val fullScreenHologram: Boolean = true,
    val showBaseRing: Boolean = true,
    val mouthStrength: Float = 0.7f,
    val voiceName: String? = null,
    val voiceSpeed: Float = 1f,
    val voicePitch: Float = 1f,
    val language: String = "English",
    val faceFound: Boolean? = null,
    val modelName: String = "JARVIS-LOCAL"
)

data class ChatMessage(
    val id: Long,
    val fromUser: Boolean,
    val text: String,
    val time: Long = System.currentTimeMillis()
)

class HudStore(context: Context) {
    private val prefs = context.getSharedPreferences("hud_prefs", Context.MODE_PRIVATE)
    private val contextRef = context.applicationContext
    var settings by mutableStateOf(loadSettings())
        private set
    var messages by mutableStateOf(listOf<ChatMessage>())
        private set
    var notes by mutableStateOf(loadNotes())
        private set

    private fun loadSettings(): HudSettings {
        return HudSettings(
            theme = runCatching { HudThemeColor.valueOf(prefs.getString("theme", "CYAN") ?: "CYAN") }.getOrDefault(HudThemeColor.CYAN),
            backgroundMic = prefs.getBoolean("bgmic", false),
            notifications = prefs.getBoolean("notif", true),
            homePicturePath = prefs.getString("homesnap", null),
            homeDim = prefs.getFloat("homedim", 0.45f),
            hologramPicturePath = prefs.getString("holosnap", null),
            hologramColor = prefs.getInt("holocolor", 0xFF00E5FF.toInt()),
            hologramIntensity = prefs.getFloat("holoint", 0.7f),
            hologramSize = prefs.getFloat("holosize", 0.72f),
            hologramY = prefs.getFloat("holoy", 0.52f),
            fullScreenHologram = prefs.getBoolean("holofull", true),
            showBaseRing = prefs.getBoolean("holoring", true),
            mouthStrength = prefs.getFloat("mouth", 0.7f),
            voiceName = prefs.getString("voice", null),
            voiceSpeed = prefs.getFloat("speed", 1f),
            voicePitch = prefs.getFloat("pitch", 1f),
            language = prefs.getString("lang", "English") ?: "English",
            faceFound = if (prefs.contains("facefound")) prefs.getBoolean("facefound", false) else null
        )
    }

    private fun loadNotes(): List<String> =
        prefs.getString("notes", "")?.split("\u001F")?.filter { it.isNotBlank() } ?: emptyList()

    fun save(s: HudSettings) {
        settings = s
        prefs.edit()
            .putString("theme", s.theme.name)
            .putBoolean("bgmic", s.backgroundMic)
            .putBoolean("notif", s.notifications)
            .putString("homesnap", s.homePicturePath)
            .putFloat("homedim", s.homeDim)
            .putString("holosnap", s.hologramPicturePath)
            .putInt("holocolor", s.hologramColor)
            .putFloat("holoint", s.hologramIntensity)
            .putFloat("holosize", s.hologramSize)
            .putFloat("holoy", s.hologramY)
            .putBoolean("holofull", s.fullScreenHologram)
            .putBoolean("holoring", s.showBaseRing)
            .putFloat("mouth", s.mouthStrength)
            .putString("voice", s.voiceName)
            .putFloat("speed", s.voiceSpeed)
            .putFloat("pitch", s.voicePitch)
            .putString("lang", s.language)
            .putBoolean("facefound", s.faceFound ?: false)
            .apply()
    }

    fun addMessage(fromUser: Boolean, text: String) {
        messages = messages + ChatMessage(System.nanoTime(), fromUser, text)
    }

    fun clearMessages() { messages = emptyList() }

    fun addNote(n: String) {
        notes = notes + n
        prefs.edit().putString("notes", notes.joinToString("\u001F")).apply()
    }

    fun removeNote(i: Int) {
        notes = notes.filterIndexed { idx, _ -> idx != i }
        prefs.edit().putString("notes", notes.joinToString("\u001F")).apply()
    }

    suspend fun copyImageToStorage(uri: Uri, prefix: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dir = File(contextRef.filesDir, "hud")
            if (!dir.exists()) dir.mkdirs()
            val file = File(dir, "${prefix}_${System.currentTimeMillis()}.jpg")
            contextRef.contentResolver.openInputStream(uri)?.use { input ->
                file.outputStream().use { output -> input.copyTo(output) }
            }
            file.absolutePath
        }.getOrNull()
    }

    fun loadBitmap(path: String?): ImageBitmap? {
        if (path == null) return null
        return runCatching {
            val bmp = BitmapFactory.decodeFile(path) ?: return null
            bmp.asImageBitmap()
        }.getOrNull()
    }
}

val hudBackground = Color(0xFF05070A)
val hudPanel = Color(0xFF0B1017)

@Composable
fun HudFrame(
    modifier: Modifier = Modifier,
    padding: Dp = 12.dp,
    content: @Composable ColumnScope.() -> Unit
) {
    val p = HudPrimary
    Column(
        modifier
            .fillMaxWidth()
            .clip(HudShapes.cutCorner)
            .background(HudPanel)
            .border(1.dp, p.copy(alpha = 0.35f), HudShapes.cutCorner)
            .padding(padding)
            .verticalScroll(rememberScrollState()),
        content = content
    )
}

@Composable
fun HudLabel(text: String, color: Color = HudPrimary) {
    Text(
        text = text.uppercase(),
        style = TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 2.sp,
            color = color
        )
    )
}

@Composable
fun HudRow(title: String, subtitle: String? = null, trailing: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                color = Color.White,
                fontSize = 14.sp,
                fontFamily = FontFamily.Monospace
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    color = HudPrimary.copy(alpha = 0.65f),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }
        trailing()
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(HudPrimary.copy(alpha = 0.12f)))
}

@Composable
fun HudSwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit, subtitle: String? = null) {
    HudRow(title, subtitle) {
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = hudBackground,
                checkedTrackColor = HudPrimary,
                uncheckedThumbColor = HudPrimary.copy(alpha = 0.6f),
                uncheckedTrackColor = hudBackground
            )
        )
    }
}

@Composable
fun HudButton(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = HudPrimary
    Box(
        modifier
            .clip(HudShapes.cutCorner)
            .background(p.copy(alpha = 0.16f))
            .border(1.dp, p.copy(alpha = 0.7f), HudShapes.cutCorner)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text.uppercase(),
            style = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.5.sp,
                color = p
            )
        )
    }
}
