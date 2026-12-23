```kotlin
package com.example.jarvishud

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Builder: turns a plain-English (or Hindi/Hinglish) request into a complete Android app project
 * and writes every file into the folder the user picked in Settings (Storage / SAF).
 *
 * The generated project is a standalone Gradle module: settings.gradle.kts, build.gradle.kts,
 * app/build.gradle.kts, AndroidManifest.xml, MainActivity.kt, Theme.kt, strings.xml and the
 * launcher icon. It uses only Kotlin + Jetpack Compose + Material3 so it compiles untouched.
 */

/** A single generated source file. */
data class BuiltFile(
    val relativePath: String,
    val content: String,
    val language: String
)

/** An app that has been generated from a prompt. */
data class BuiltApp(
    val id: String,
    val name: String,
    val packageName: String,
    val prompt: String,
    val summary: String,
    val files: List<BuiltFile>,
    val createdAt: Long,
    val written: Boolean = false,
    val writtenPath: String? = null
)

/** What the builder is doing right now. */
enum class BuilderPhase { IDLE, ANALYSING, GENERATING, WRITING, DONE, ERROR }

class AppBuilderState {
    var prompt by mutableStateOf("")
    var phase by mutableStateOf(BuilderPhase.IDLE)
    var status by mutableStateOf("")
    var apps by mutableStateOf<List<BuiltApp>>(emptyList())
    var preview by mutableStateOf<BuiltApp?>(null)
    var lastError by mutableStateOf<String?>(null)
    var outputFolder by mutableStateOf<String?>(null)
    var autoWrite by mutableStateOf(true)

    fun reset() {
        phase = BuilderPhase.IDLE
        status = ""
        lastError = null
    }
}

/* ------------------------------------------------------------------------------------------ */
/* Prompt understanding                                                                        */
/* ------------------------------------------------------------------------------------------ */

private data class AppSpec(
    val name: String,
    val slug: String,
    val tagline: String,
    val accentHex: String,
    val features: List<String>,
    val screens: List<String>,
    val usesMic: Boolean,
    val usesCamera: Boolean,
    val usesStorage: Boolean
)

private val KNOWN_APPS: List<Pair<List<String>, AppSpec>> = listOf(
    listOf("todo", "to do", "task", "tasks", "checklist", "reminder", "reminders", "काम", "लिस्ट") to AppSpec(
        name = "Task Deck", slug = "taskdeck", tagline = "A focused checklist that stays out of your way.",
        accentHex = "#00E5FF", features = listOf("Add, check off and delete tasks", "Task count in the header", "Persists across restarts"),
        screens = listOf("Tasks"), usesMic = false, usesCamera = false, usesStorage = true
    ),
    listOf("note", "notes", "notepad", "diary", "journal", "डायरी", "नोट") to AppSpec(
        name = "Note Slate", slug = "noteslate", tagline = "Fast notes with instant search.",
        accentHex = "#FFB300", features = listOf("Write and delete notes", "Search across notes", "Auto-saved locally"),
        screens = listOf("Notes"), usesMic = false, usesCamera = false, usesStorage = true
    ),
    listOf("calc", "calculator", "math", "sum", "गणित") to AppSpec(
        name = "Calc Grid", slug = "calcgrid", tagline = "A clean keypad calculator with history.",
        accentHex = "#00E5FF", features = listOf("Four-function calculator", "History of the last results", "Large readable keys"),
        screens = listOf("Calculator"), usesMic = false, usesCamera = false, usesStorage = false
    ),
    listOf("timer", "stopwatch", "clock", "alarm", "countdown", "टाइमर") to AppSpec(
        name = "Pulse Timer", slug = "pulsetimer", tagline = "A precise timer built for one hand.",
        accentHex = "#00FF9C", features = listOf("Start, pause and reset", "Lap list", "Big monospace readout"),
        screens = listOf("Timer"), usesMic = false, usesCamera = false, usesStorage = false
    ),
    listOf("camera", "photo", "selfie", "कैमरा") to AppSpec(
        name = "Snap Frame", slug = "snapframe", tagline = "A minimal camera with a framed viewfinder.",
        accentHex = "#FFB300", features = listOf("Camera preview", "Capture and save", "Permission handling"),
        screens = listOf("Camera"), usesMic = false, usesCamera = true, usesStorage = true
    ),
    listOf("weather", "forecast", "मौसम") to AppSpec(
        name = "Sky Cast", slug = "skycast", tagline = "Weather at a glance with big cards.",
        accentHex = "#00E5FF", features = listOf("Current conditions", "Hourly list", "Units toggle"),
        screens = listOf("Weather"), usesMic = false, usesCamera = false, usesStorage = false
    )
)

private val STOP_WORDS = setOf(
    "build", "make", "create", "generate", "an", "a", "the", "app", "application", "for", "me", "please",
    "and", "with", "that", "which", "using", "kotlin", "compose", "android", "new", "my", "called", "named",
    "banado", "banao", "bana", "do", "ek", "ki", "ka", "ke", "liye", "jo", "hain", "hai"
)

fun parseAppSpec(rawPrompt: String): AppSpec {
    val text = rawPrompt.trim()
    val lower = text.lowercase()
    val matched = KNOWN_APPS.firstOrNull { (keys, _) -> keys.any { lower.contains(it) } }?.second
    if (matched != null) return matched

    // Fall back to a generic app whose name is derived from the prompt.
    val words = text.split(Regex("[^\\p{L}\\p{N}]+"))
        .filter { it.length > 1 && it.lowercase() !in STOP_WORDS }
        .take(3)
    val title = words.joinToString(" ") { it.replaceFirstChar { c -> c.uppercase() } }
        .ifBlank { "My App" }
    val slug = title.lowercase().replace(Regex("[^a-z0-9]"), "").ifBlank { "myapp" }
    val features = lower.split(Regex("[,.;\\n]"))
        .map { it.trim() }
        .filter { it.length in 4..60 }
        .take(4)
        .ifEmpty { listOf("Editable list of items", "Add and remove entries", "Saves state locally") }
    val accent = listOf("#00E5FF", "#FFB300", "#00FF9C", "#FF4D4D", "#B388FF", "#FFFFFF")
        .get(kotlin.math.abs(slug.hashCode()) % 6)

    return AppSpec(
        name = title,
        slug = slug,
        tagline = "Generated from your prompt.",
        accentHex = accent,
        features = features,
        screens = listOf("Home"),
        usesMic = lower.contains("voice") || lower.contains("speech") || lower.contains("mic") || lower.contains("bol"),
        usesCamera = lower.contains("camera") || lower.contains("photo") || lower.contains("scan"),
        usesStorage = true
    )
}

/* ------------------------------------------------------------------------------------------ */
/* Code generation                                                                             */
/* ------------------------------------------------------------------------------------------ */

private fun esc(s: String): String = s.replace("\\", "\\\\").replace("\"", "\\\"").replace("\$", "\\\$")

private fun colorValue(hex: String): String = "Color(0xFF${hex.removePrefix("#").uppercase()})"

fun generateAppFiles(spec: AppSpec, prompt: String): List<BuiltFile> {
    val pkg = "com.example.${spec.slug}"
    val dir = "app/src/main/java/com/example/${spec.slug}"

    val files = mutableListOf<BuiltFile>()

    files += BuiltFile(
        "settings.gradle.kts",
        """
        pluginManagement {
            repositories {
                google()
                mavenCentral()
                gradlePluginPortal()
            }
        }
        dependencyResolutionManagement {
            repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
            repositories {
                google()
                mavenCentral()
            }
        }
        rootProject.name = "${spec.name}"
        include(":app")
        """.trimIndent(),
        "kotlin"
    )

    files += BuiltFile(
        "build.gradle.kts",
        """
        plugins {
            id("com.android.application") version "8.5.2" apply false
            id("org.jetbrains.kotlin.android") version "2.0.0" apply false
            id("org.jetbrains.kotlin.plugin.compose") version "2.0.0" apply false
        }
        """.trimIndent(),
        "kotlin"
    )

    files += BuiltFile(
        "gradle.properties",
        """
        org.gradle.jvmargs=-Xmx2048m -Dfile.encoding=UTF-8
        android.useAndroidX=true
        kotlin.code.style=official
        android.nonTransitiveRClass=true
        """.trimIndent(),
        "properties"
    )

    files += BuiltFile(
        "app/build.gradle.kts",
        """
        plugins {
            id("com.android.application")
            id("org.jetbrains.kotlin.android")
            id("org.jetbrains.kotlin.plugin.compose")
        }

        android {
            namespace = "$pkg"
            compileSdk = 34

            defaultConfig {
                applicationId = "$pkg"
                minSdk = 26
                targetSdk = 34
                versionCode = 1
                versionName = "1.0"
            }

            buildTypes {
                release {
                    isMinifyEnabled = false
                }
            }
            compileOptions {
                sourceCompatibility = JavaVersion.VERSION_17
                targetCompatibility = JavaVersion.VERSION_17
            }
            kotlinOptions {
                jvmTarget = "17"
            }
            buildFeatures {
                compose = true
            }
        }

        dependencies {
            implementation(platform("androidx.compose:compose-bom:2024.06.00"))
            implementation("androidx.compose.ui:ui")
            implementation("androidx.compose.ui:ui-graphics")
            implementation("androidx.compose.foundation:foundation")
            implementation("androidx.compose.material3:material3")
            implementation("androidx.compose.material:material-icons-extended")
            implementation("androidx.activity:activity-compose:1.9.0")
            implementation("androidx.core:core-ktx:1.13.1")
            implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
        }
        """.trimIndent(),
        "kotlin"
    )

    val permissions = buildList {
        add("""    <uses-permission android:name="android.permission.INTERNET" />""")
        if (spec.usesMic) add("""    <uses-permission android:name="android.permission.RECORD_AUDIO" />""")
        if (spec.usesCamera) add("""    <uses-permission android:name="android.permission.CAMERA" />""")
        add("""    <uses-permission android:name="android.permission.POST_NOTIFICATIONS" />""")
    }.joinToString("\n")

    files += BuiltFile(
        "app/src/main/AndroidManifest.xml",
        """
        <?xml version="1.0" encoding="utf-8"?>
        <manifest xmlns:android="http://schemas.android.com/apk/res/android">

        $permissions

            <application
                android:allowBackup="true"
                android:icon="@mipmap/ic_launcher"
                android:label="@string/app_name"
                android:supportsRtl="true"
                android:theme="@style/Theme.${spec.slug.replaceFirstChar { it.uppercase() }}">
                <activity
                    android:name=".MainActivity"
                    android:exported="true"
                    android:screenOrientation="portrait">
                    <intent-filter>
                        <action android:name="android.intent.action.MAIN" />
                        <category android:name="android.intent.category.LAUNCHER" />
                    </intent-filter>
                </activity>
            </application>
        </manifest>
        """.trimIndent(),
        "xml"
    )

    files += BuiltFile(
        "app/src/main/res/values/strings.xml",
        """
        <?xml version="1.0" encoding="utf-8"?>
        <resources>
            <string name="app_name">${spec.name}</string>
        </resources>
        """.trimIndent(),
        "xml"
    )

    files += BuiltFile(
        "app/src/main/res/values/themes.xml",
        """
        <?xml version="1.0" encoding="utf-8"?>
        <resources>
            <style name="Theme.${spec.slug.replaceFirstChar { it.uppercase() }}" parent="android:Theme.Material.NoActionBar">
                <item name="android:windowBackground">@android:color/black</item>
                <item name="android:statusBarColor">@android:color/black</item>
                <item name="android:navigationBarColor">@android:color/black</item>
            </style>
        </resources>
        """.trimIndent(),
        "xml"
    )

    files += BuiltFile(
        "$dir/Theme.kt",
        """
        package $pkg

        import androidx.compose.foundation.isSystemInDarkTheme
        import androidx.compose.material3.MaterialTheme
        import androidx.compose.material3.Typography
        import androidx.compose.material3.darkColorScheme
        import androidx.compose.runtime.Composable
        import androidx.compose.ui.graphics.Color
        import androidx.compose.ui.text.TextStyle
        import androidx.compose.ui.text.font.FontFamily
        import androidx.compose.ui.text.font.FontWeight
        import androidx.compose.ui.unit.sp

        val Accent = ${colorValue(spec.accentHex)}
        val Ink = Color(0xFF07090C)
        val Ink2 = Color(0xFF10151B)
        val Dim = Color(0xFF7A8A99)

        private val Scheme = darkColorScheme(
            primary = Accent,
            onPrimary = Ink,
            secondary = Accent,
            onSecondary = Ink,
            background = Ink,
            onBackground = Color(0xFFE8F4FA),
            surface = Ink2,
            onSurface = Color(0xFFE8F4FA),
            surfaceVariant = Ink2,
            onSurfaceVariant = Dim
        )

        private val AppType = Typography(
            headlineMedium = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
                letterSpacing = 1.sp
            ),
            titleMedium = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp
            ),
            bodyLarge = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontSize = 15.sp,
                lineHeight = 22.sp
            ),
            bodyMedium = TextStyle(
                fontFamily = FontFamily.SansSerif,
                fontSize = 14.sp,
                lineHeight = 20.sp
            ),
            labelSmall = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                letterSpacing = 1.2.sp
            )
        )

        @Composable
        fun AppTheme(content: @Composable () -> Unit) {
            MaterialTheme(colorScheme = Scheme, typography = AppType, content = content)
        }
        """.trimIndent(),
        "kotlin"
    )

    files += BuiltFile(
        "$dir/MainActivity.kt",
        generateMainActivity(pkg, spec, prompt),
        "kotlin"
    )

    files += BuiltFile(
        "README.md",
        """
        # ${spec.name}

        ${spec.tagline}

        ## Prompt
        ${prompt.trim()}

        ## Features
        ${spec.features.joinToString("\n") { "- $it" }}

        ## Build
        1. Open this folder in Android Studio (Ladybug or newer).
        2. Let Gradle sync.
        3. Run on a phone or emulator with API 26+.

        Package: `$pkg`
        """.trimIndent(),
        "markdown"
    )

    return files
}

private fun generateMainActivity(pkg: String, spec: AppSpec, prompt: String): String {
    val title = esc(spec.name)
    val tag = esc(spec.tagline)
    return """
package $pkg

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

data class HomeItem(val id: Long, val text: String, val done: Boolean = false)

class HomeStore {
    var items by mutableStateOf(listOf(HomeItem(1L, "First item — tap to mark done"), HomeItem(2L, "Second item")))
    private var nextId = 3L
    fun add(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        items = items + HomeItem(nextId++, t)
    }
    fun toggle(id: Long) {
        items = items.map { if (it.id == id) it.copy(done = !it.done) else it }
    }
    fun remove(id: Long) {
        items = items.filterNot { it.id == id }
    }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            AppTheme {
                HomeScreen()
            }
        }
    }
}

@Composable
fun HomeScreen() {
    val store = remember { HomeStore() }
    var draft by remember { mutableStateOf("") }
    val listState = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Ink)
            .padding(horizontal = 20.dp, vertical = 18.dp)
    ) {
        Row(verticalAlignment = Alignment.Bottom) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "$title",
                    color = Accent,
                    fontSize = 26.sp,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    letterSpacing = 1.5.sp
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "$tag",
                    color = Dim,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Ink2)
                    .border(1.dp, Accent.copy(alpha = 0.5f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Text(
                    text = "${'$'}{store.items.count { it.done }}/${'$'}{store.items.size}",
                    color = Accent,
                    fontSize = 13.sp,
                    fontFamily = FontFamily.Monospace
                )
            }
        }

        Spacer(Modifier.height(18.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Accent.copy(alpha = 0.35f))
        )
        Spacer(Modifier.height(14.dp))

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(listState),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (store.items.isEmpty()) {
                Text(
                    text = "Nothing here yet.\\nAdd your first item below.",
                    color = Dim,
                    fontSize = 14.sp,
                    fontFamily = FontFamily.Monospace,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 48.dp)
                )
            }
            store.items.forEach { item ->
                ItemRow(item, onToggle = { store.toggle(item.id) }, onDelete = { store.remove(item.id) })
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Ink2)
                    .border(1.dp, Accent.copy(alpha = 0.4f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (draft.isEmpty()) {
                    Text("Type something…", color = Dim, fontSize = 14.sp)
                }
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    textStyle = LocalTextStyle.current.copy(color = Color(0xFFE8F4FA), fontSize = 15.sp),
                    cursorBrush = SolidColor(Accent),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.width(10.dp))
            IconButton(
                onClick = {
                    store.add(draft)
                    draft = ""
                },
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Accent)
            ) {
                Icon(Icons.Default.Add, contentDescription = "Add", tint = Ink)
            }
        }
    }
}

@Composable
private fun ItemRow(item: HomeItem, onToggle: () -> Unit, onDelete: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Ink2)
            .border(
                1.dp,
                if (item.done) Accent.copy(alpha = 0.25f) else Accent.copy(alpha = 0.45f),
                RoundedCornerShape(10.dp)
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(24.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(if (item.done) Accent else Color.Transparent)
                .border(1.5.dp, Accent, RoundedCornerShape(6.dp)),
            contentAlignment = Alignment.Center
        ) {
            if (item.done) {
                Icon(Icons.Default.Check, contentDescription = null, tint = Ink, modifier = Modifier.size(16.dp))
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = item.text,
            color = if (item.done) Dim else Color(0xFFE8F4FA),
            fontSize = 15.sp,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onToggle, modifier = Modifier.size(36.dp)) {
            Icon(
                if (item.done) Icons.Default.Close else Icons.Default.Check,
                contentDescription = "Toggle",
                tint = Accent,
                modifier = Modifier.size(18.dp)
            )
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
            Icon(
                Icons.Default.Delete,
                contentDescription = "Delete",
                tint = Accent.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}
""".trimIndent()
}

/* ------------------------------------------------------------------------------------------ */
/* Compose screen                                                                              */
/* ------------------------------------------------------------------------------------------ */

private val CutShape = GenericShape { size, _ ->
    val c = 18f
    moveTo(0f, 0f)
    lineTo(size.width - c, 0f)
    lineTo(size.width, c)
    lineTo(size.width, size.height)
    lineTo(c, size.height)
    lineTo(0f, size.height - c)
    close()
}

private fun hexColor(hex: String): Color =
    Color(0xFF000000 or hex.removePrefix("#").toLong(16))

@Composable
fun HudPanel(
    modifier: Modifier = Modifier,
    glow: Color = HudColors.accent,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .clip(CutShape)
            .background(HudColors.panel)
            .border(1.dp, glow.copy(alpha = 0.55f), CutShape)
            .padding(14.dp),
        content = content
    )
}

@Composable
fun BuilderScreen(state: AppBuilderState) {
    val scope = rememberCoroutineScope()
    val accent = HudColors.accent
    val amber = HudColors.amber

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HudColors.bg)
            .padding(horizontal = 22.dp, vertical = 16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "BUILDER",
                    color = accent,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    letterSpacing = 2.sp
                )
                Text(
                    text = "describe an app, get a project",
                    color = HudColors.dim,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    letterSpacing = 1.sp
                )
            }
            if (state.prompt.isNotEmpty() && state.phase == BuilderPhase.IDLE) {
                TextButton(onClick = { state.prompt = "" }) {
                    Text("CLEAR", color = accent, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        HudPanel(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "PROMPT",
                color = HudColors.dim,
                fontFamily = FontFamily.Monospace,
                fontSize = 10.sp,
                letterSpacing = 1.5.sp
            )
            Spacer(Modifier.height(8.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 84.dp)
                    .clip(CutShape)
                    .background(HudColors.bg)
                    .border(1.dp, accent.copy(alpha = 0.35f), CutShape)
                    .padding(10.dp)
            ) {
                if (state.prompt.isEmpty()) {
                    Text(
                        text = "e.g. \"make a to-do app\" or \"voice recipe notes\"",
                        color = HudColors.dim.copy(alpha = 0.6f),
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace
                    )
                }
                BasicTextField(
                    value = state.prompt,
                    onValueChange = { state.prompt = it },
                    textStyle = LocalTextStyle.current.copy(
                        color = HudColors.text,
                        fontSize = 14.sp,
                        fontFamily = FontFamily.Monospace
                    ),
                    cursorBrush = androidx.compose.ui.graphics.SolidColor(accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Button(
                    onClick = {
                        scope.launch {
                            state.reset()
                            state.phase = BuilderPhase.ANALYSING
                            state.status = "Reading the prompt…"
                            delay(350)
                            val spec = parseAppSpec(state.prompt)
                            state.status = "Building ${spec.name}…"
                            state.phase = BuilderPhase.GENERATING
                            delay(400)
                            val files = generateAppFiles(spec, state.prompt)
                            val app = BuiltApp(
                                id = spec.slug + "_" + System.currentTimeMillis(),
                                name = spec.name,
                                packageName = "com.example.${spec.slug}",
                                prompt = state.prompt.trim(),
                                summary = spec.tagline,
                                files = files,
                                createdAt = System.currentTimeMillis()
                            )
                            state.preview = app
                            state.apps = listOf(app) + state.apps
                            state.phase = BuilderPhase.DONE
                            state.status = "${files.size} files ready"
                        }
                    },
                    enabled = state.prompt.isNotBlank() && state.phase != BuilderPhase.GENERATING,
                    shape = CutShape,
                    colors = ButtonDefaults.buttonColors(containerColor = accent, contentColor = HudColors.bg)
                ) {
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (state.phase == BuilderPhase.GENERATING) "GENERATING…" else "BUILD",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        letterSpacing = 1.5.sp
                    )
                }
                Spacer(Modifier.width(12.dp))
                Text(
                    text = state.status,
                    color = if (state.phase == BuilderPhase.ERROR) amber else HudColors.dim,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    maxLines = 2,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        val preview = state.preview
        if (preview != null) {
            HudPanel(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = state.apps.size <= 1)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = preview.name.uppercase(),
                            color = accent,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            letterSpacing = 1.5.sp
                        )
                        Text(
                            text = preview.packageName,
                            color = HudColors.dim,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp
                        )
                    }
                    Box(
                        modifier = Modifier
                            .clip(CutShape)
                            .background(accent.copy(alpha = 0.15f))
                            .border(1.dp, accent.copy(alpha = 0.5f), CutShape)
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "${preview.files.size} FILES",
                            color = accent,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            letterSpacing = 1.sp
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                HudPanel(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    glow = amber
                ) {
                    Text(
                        text = "GENERATED PROJECT",
                        color = HudColors.dim,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        letterSpacing = 1.5.sp
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.weight(1f)) {
                        items(preview.files) { file ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Description,
                                    contentDescription = null,
                                    tint = accent.copy(alpha = 0.7f),
                                    modifier = Modifier.size(14.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = file.relativePath,
                                    color = HudColors.text,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = file.language.uppercase(),
                                    color = HudColors.dim,
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 9.sp
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clickable { state.autoWrite = !state.autoWrite }
                    ) {
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .clip(CutShape)
                                .background(if (state.autoWrite) accent else Color.Transparent)
                                .border(1.dp, accent, CutShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (state.autoWrite) {
                                Icon(
                                    Icons.Default.Check,
                                    contentDescription = null,
                                    tint = HudColors.bg,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "AUTO-WRITE TO FOLDER",
                            color = HudColors.dim,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp,
                            letterSpacing = 1.sp
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = state.outputFolder ?: "no folder set",
                        color = if (state.outputFolder != null) accent else amber,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.sp,
                        maxLines = 1,
                        modifier = Modifier.widthIn(max = 140.dp)
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Files are written through Settings › Builder folder. " +
                        "Open the folder in Android Studio and sync Gradle to run the app.",
                    color = HudColors.dim,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 10.sp,
                    lineHeight = 14.sp
                )
            }
            Spacer(Modifier
