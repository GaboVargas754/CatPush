package com.catpush.game

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.catpush.game.data.CatPushDatabase
import com.catpush.game.data.GameScoreEntity
import com.catpush.game.data.GameSettingsEntity
import com.catpush.game.sound.EnemySoundType
import com.catpush.game.sound.SoundManager
import com.catpush.game.ui.theme.CatPushTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private const val SplashDurationMillis = 420L

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enterImmersiveMode()
        setContent {
            CatPushTheme {
                CatPushApp()
            }
        }
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) enterImmersiveMode()
    }

    private fun enterImmersiveMode() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
    }
}

@Composable
private fun CatPushApp() {
    val context = LocalContext.current
    val dao = remember(context) { CatPushDatabase.get(context).gameDao() }
    val scope = rememberCoroutineScope()
    val soundManager = remember(context) { SoundManager(context.applicationContext) }

    DisposableEffect(soundManager) {
        onDispose { soundManager.close() }
    }

    val bestScore by dao.observeBestScore().collectAsStateWithLifecycle(initialValue = null)
    val soundSetting by dao.observeSoundEnabled().collectAsStateWithLifecycle(initialValue = null)
    val durationSetting by dao.observeDurationMode().collectAsStateWithLifecycle(initialValue = null)
    val soundEnabled = soundSetting ?: true
    var selectedDurationName by rememberSaveable { mutableStateOf<String?>(null) }
    val durationOption = GameDurationOption.fromName(selectedDurationName ?: durationSetting)
    var currentScreen by rememberSaveable { mutableStateOf(AppScreen.Menu.name) }
    var gameSessionId by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(durationSetting) {
        if (durationSetting != null) selectedDurationName = durationSetting
    }

    val onToggleSound: (Boolean) -> Unit = { enabled ->
        scope.launch(Dispatchers.IO) {
            dao.saveSettings(
                GameSettingsEntity(
                    soundEnabled = enabled,
                    durationMode = durationOption.name,
                ),
            )
        }
    }

    val onSelectDuration: (GameDurationOption) -> Unit = { option ->
        selectedDurationName = option.name
        scope.launch(Dispatchers.IO) {
            dao.saveSettings(
                GameSettingsEntity(
                    soundEnabled = soundEnabled,
                    durationMode = option.name,
                ),
            )
        }
    }

    val onGameFinished: (GameResult) -> Unit = { result ->
        scope.launch(Dispatchers.IO) {
            dao.insertScore(
                GameScoreEntity(
                    score = result.score,
                    miceSquashed = result.miceSquashed,
                    fliesSquashed = result.fliesSquashed,
                    durationSeconds = result.durationSeconds,
                ),
            )
        }
    }

    when (currentScreen) {
        AppScreen.Menu.name -> MainMenuScreen(
            soundEnabled = soundEnabled,
            selectedDuration = durationOption,
            onToggleSound = onToggleSound,
            onSelectDuration = onSelectDuration,
            onPlay = {
                gameSessionId += 1
                currentScreen = AppScreen.Game.name
            },
        )

        else -> GameScreen(
            gameSessionId = gameSessionId,
            bestScore = bestScore ?: 0,
            durationOption = durationOption,
            soundEnabled = soundEnabled,
            soundManager = soundManager,
            onExitToMenu = { currentScreen = AppScreen.Menu.name },
            onGameFinished = onGameFinished,
        )
    }
}

@Composable
private fun MainMenuScreen(
    soundEnabled: Boolean,
    selectedDuration: GameDurationOption,
    onToggleSound: (Boolean) -> Unit,
    onSelectDuration: (GameDurationOption) -> Unit,
    onPlay: () -> Unit,
) {
    var menuFrameMillis by remember { mutableLongStateOf(SystemClock.uptimeMillis()) }

    LaunchedEffect(Unit) {
        while (isActive) {
            menuFrameMillis = withFrameMillis { it }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawMenuBackground(menuFrameMillis)
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 430.dp),
                colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.92f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 10.dp),
                shape = RoundedCornerShape(34.dp),
            ) {
                Column(
                    modifier = Modifier.padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Text(
                        text = "CatPush",
                        color = Color(0xFF4A148C),
                        fontSize = 44.sp,
                        fontWeight = FontWeight.Black,
                        textAlign = TextAlign.Center,
                    )

                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFEDE7F6)),
                        shape = RoundedCornerShape(22.dp),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Tiempo de juego",
                                color = Color(0xFF4A148C),
                                fontWeight = FontWeight.Black,
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                GameDurationOption.entries.forEach { option ->
                                    DurationOptionButton(
                                        option = option,
                                        selected = option == selectedDuration,
                                        onClick = { onSelectDuration(option) },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF3E0)),
                        shape = RoundedCornerShape(22.dp),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Sonido",
                                    color = Color(0xFF4A148C),
                                    fontWeight = FontWeight.Black,
                                )
                                Text(
                                    text = "Efectos al aplastar",
                                    color = Color(0xFF7E57C2),
                                    fontSize = 12.sp,
                                )
                            }
                            Switch(checked = soundEnabled, onCheckedChange = onToggleSound)
                        }
                    }

                    Button(
                        onClick = onPlay,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF7043)),
                        shape = RoundedCornerShape(24.dp),
                    ) {
                        Text(
                            text = "Jugar",
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Black,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DurationOptionButton(
    option: GameDurationOption,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Button(
        onClick = onClick,
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (selected) Color(0xFFFF7043) else Color(0xFF7E57C2).copy(alpha = 0.82f),
        ),
        shape = RoundedCornerShape(18.dp),
    ) {
        if (option == GameDurationOption.Infinite) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = option.label,
                    fontWeight = FontWeight.Black,
                    fontSize = 18.sp,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = "inf",
                    fontWeight = FontWeight.Bold,
                    fontSize = 10.sp,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Text(
                text = option.label,
                fontWeight = FontWeight.Black,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun GameScreen(
    gameSessionId: Int,
    bestScore: Int,
    durationOption: GameDurationOption,
    soundEnabled: Boolean,
    soundManager: SoundManager,
    onExitToMenu: () -> Unit,
    onGameFinished: (GameResult) -> Unit,
) {
    val enemies = remember(gameSessionId) { mutableStateListOf<Enemy>() }
    val splashes = remember(gameSessionId) { mutableStateListOf<Splash>() }
    val random = remember(gameSessionId) { Random(System.currentTimeMillis()) }

    var boardSize by remember(gameSessionId) { mutableStateOf(IntSize.Zero) }
    var isPlaying by rememberSaveable(gameSessionId) { mutableStateOf(true) }
    var gameOver by rememberSaveable(gameSessionId) { mutableStateOf(false) }
    var score by rememberSaveable(gameSessionId) { mutableIntStateOf(0) }
    var miceSquashed by rememberSaveable(gameSessionId) { mutableIntStateOf(0) }
    var fliesSquashed by rememberSaveable(gameSessionId) { mutableIntStateOf(0) }
    var remainingMillis by rememberSaveable(gameSessionId) {
        mutableLongStateOf(durationOption.durationMillis ?: 0L)
    }
    var elapsedMillis by rememberSaveable(gameSessionId) { mutableLongStateOf(0L) }
    var frameMillis by remember(gameSessionId) { mutableLongStateOf(SystemClock.uptimeMillis()) }
    var enemyCounter by remember(gameSessionId) { mutableLongStateOf(0L) }
    var splashCounter by remember(gameSessionId) { mutableLongStateOf(0L) }

    DisposableEffect(soundManager, gameSessionId) {
        onDispose { soundManager.stopAliveSound() }
    }

    fun startGame() {
        soundManager.stopAliveSound()
        enemies.clear()
        splashes.clear()
        score = 0
        miceSquashed = 0
        fliesSquashed = 0
        remainingMillis = durationOption.durationMillis ?: 0L
        elapsedMillis = 0L
        frameMillis = SystemClock.uptimeMillis()
        enemyCounter = 0L
        splashCounter = 0L
        gameOver = false
        isPlaying = true
    }

    fun finishGame(elapsed: Long) {
        if (!isPlaying) return
        soundManager.stopAliveSound()
        isPlaying = false
        gameOver = true
        enemies.clear()
        onGameFinished(
            GameResult(
                score = score,
                miceSquashed = miceSquashed,
                fliesSquashed = fliesSquashed,
                durationSeconds = if (durationOption.durationMillis == null) {
                    (elapsed / 1_000).toInt()
                } else {
                    durationOption.durationSeconds
                },
            ),
        )
    }

    BackHandler {
        if (isPlaying) {
            finishGame(elapsedMillis)
        } else {
            onExitToMenu()
        }
    }

    fun handleTap(offset: Offset, size: IntSize) {
        val hitIndex = enemies.indexOfLast { enemy -> enemy.contains(offset, size) }
        if (hitIndex == -1) return

        val enemy = enemies.removeAt(hitIndex)
        soundManager.stopAliveSound()
        score += enemy.type.points
        if (enemy.type == EnemyType.Mouse) {
            miceSquashed += 1
        } else {
            fliesSquashed += 1
        }

        splashCounter += 1
        splashes += Splash(
            id = splashCounter,
            type = enemy.type,
            x = enemy.x,
            y = enemy.y,
            radius = enemy.radius,
            bornAt = frameMillis,
        )
        soundManager.playSquash(enemy.type.soundType, soundEnabled)
    }

    LaunchedEffect(gameSessionId, isPlaying, durationOption) {
        if (!isPlaying) return@LaunchedEffect

        val startedAt = withFrameMillis { it }
        var lastFrame = startedAt
        frameMillis = startedAt

        while (isActive) {
            val frame = withFrameMillis { it }
            val elapsed = frame - startedAt
            val deltaMillis = (frame - lastFrame).coerceIn(0L, 48L)
            lastFrame = frame
            frameMillis = frame
            elapsedMillis = elapsed

            updateEnemies(enemies, deltaMillis, random)
            updateSplashes(splashes, frame)
            val durationMillis = durationOption.durationMillis
            remainingMillis = if (durationMillis == null) {
                elapsed
            } else {
                (durationMillis - elapsed).coerceAtLeast(0L)
            }

            if (boardSize.width > 0 && enemies.isEmpty()) {
                enemyCounter += 1
                val enemy = createEnemy(enemyCounter, random, frame)
                enemies += enemy
                soundManager.startAliveSound(enemy.type.soundType, soundEnabled)
            }

            if (durationMillis != null && elapsed >= durationMillis) {
                finishGame(elapsed)
                break
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        GameBoard(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFFB2EBF2)),
            enemies = enemies,
            splashes = splashes,
            nowMillis = frameMillis,
            isPlaying = isPlaying,
            onSizeChanged = { boardSize = it },
            onTap = ::handleTap,
        )

        GameHeader(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            timeText = if (durationOption.durationMillis == null) {
                "∞"
            } else {
                ceil(remainingMillis / 1_000f).toInt().toString()
            },
        )

        if (!isPlaying) {
            GameOverlay(
                gameOver = gameOver,
                score = score,
                bestScore = maxOf(bestScore, score),
                onRestart = ::startGame,
                onExitToMenu = onExitToMenu,
            )
        }
    }
}

@Composable
private fun GameHeader(
    modifier: Modifier = Modifier,
    timeText: String,
) {
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            StatCard(
                label = "Tiempo",
                value = timeText,
                containerAlpha = 0f,
                compact = true,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun StatCard(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    containerAlpha: Float = 0.92f,
    compact: Boolean = false,
) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = containerAlpha)),
        elevation = CardDefaults.cardElevation(
            defaultElevation = if (containerAlpha == 0f) 0.dp else 4.dp,
        ),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(
            modifier = Modifier.padding(
                horizontal = if (compact) 8.dp else 12.dp,
                vertical = if (compact) 6.dp else 10.dp,
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = value,
                color = Color(0xFF4A148C),
                fontSize = if (compact) 19.sp else 22.sp,
                fontWeight = FontWeight.Black,
            )
            Text(
                text = label,
                color = Color(0xFF6A1B9A),
                fontSize = if (compact) 10.sp else 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun GameBoard(
    modifier: Modifier,
    enemies: List<Enemy>,
    splashes: List<Splash>,
    nowMillis: Long,
    isPlaying: Boolean,
    onSizeChanged: (IntSize) -> Unit,
    onTap: (Offset, IntSize) -> Unit,
) {
    var localSize by remember { mutableStateOf(IntSize.Zero) }
    val currentOnTap by rememberUpdatedState(onTap)

    Box(
        modifier = modifier
            .background(Color(0xFFB2EBF2))
            .onSizeChanged { size ->
                localSize = size
                onSizeChanged(size)
            }
            .pointerInput(isPlaying) {
                detectTapGestures { offset ->
                    if (isPlaying) currentOnTap(offset, localSize)
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawBoardBackground(nowMillis)
            splashes.forEach { splash -> drawSplash(splash, nowMillis) }
            enemies.forEach { enemy -> drawEnemy(enemy, nowMillis) }
        }
    }
}

@Composable
private fun GameOverlay(
    gameOver: Boolean,
    score: Int,
    bestScore: Int,
    onRestart: () -> Unit,
    onExitToMenu: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xAA311B92)),
        contentAlignment = Alignment.Center,
    ) {
        Card(
            modifier = Modifier
                .padding(24.dp)
                .widthIn(max = 340.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.95f)),
            shape = RoundedCornerShape(28.dp),
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = if (gameOver) "Partida terminada" else "Juego pausado",
                    color = Color(0xFF4A148C),
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Black,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = if (gameOver) {
                        "Puntos: $score  |  Record: $bestScore"
                    } else {
                        "Aplasta el enemigo actual para que aparezca otro."
                    },
                    color = Color(0xFF5E35B1),
                    textAlign = TextAlign.Center,
                    fontWeight = FontWeight.SemiBold,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = onRestart,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF7043)),
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        Text(text = "Reintentar", fontWeight = FontWeight.Black)
                    }
                    Button(
                        onClick = onExitToMenu,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7E57C2)),
                        shape = RoundedCornerShape(18.dp),
                    ) {
                        Text(text = "Menu", fontWeight = FontWeight.Black)
                    }
                }
            }
        }
    }
}

private fun createEnemy(id: Long, random: Random, nowMillis: Long): Enemy {
    val type = if (random.nextFloat() < 0.62f) EnemyType.Mouse else EnemyType.Fly
    val speed = if (type == EnemyType.Mouse) {
        random.nextFloatBetween(0.16f, 0.26f)
    } else {
        random.nextFloatBetween(0.28f, 0.44f)
    }
    val angle = random.nextFloatBetween(0f, (PI * 2.0).toFloat())

    return Enemy(
        id = id,
        type = type,
        x = random.nextFloatBetween(0.13f, 0.87f),
        y = random.nextFloatBetween(0.16f, 0.84f),
        radius = if (type == EnemyType.Mouse) {
            random.nextFloatBetween(0.058f, 0.074f)
        } else {
            random.nextFloatBetween(0.048f, 0.062f)
        },
        dx = (cos(angle.toDouble()) * speed).toFloat(),
        dy = (sin(angle.toDouble()) * speed).toFloat(),
        bornAt = nowMillis,
        phase = random.nextFloatBetween(0f, (PI * 2.0).toFloat()),
        rotation = random.nextFloatBetween(-14f, 14f),
    )
}

private fun updateEnemies(enemies: MutableList<Enemy>, deltaMillis: Long, random: Random) {
    for (index in enemies.lastIndex downTo 0) {
        enemies[index] = enemies[index].moved(deltaMillis, random)
    }
}

private fun updateSplashes(splashes: MutableList<Splash>, nowMillis: Long) {
    for (index in splashes.lastIndex downTo 0) {
        if (nowMillis - splashes[index].bornAt > SplashDurationMillis) {
            splashes.removeAt(index)
        }
    }
}

private fun DrawScope.drawMenuBackground(nowMillis: Long) {
    drawRect(
        brush = Brush.verticalGradient(
            listOf(
                Color(0xFF4A148C),
                Color(0xFFEC407A),
                Color(0xFFFFB74D),
            ),
        ),
    )

    val time = nowMillis / 1_000f
    val colors = listOf(
        Color(0xFFFFF176),
        Color(0xFF80DEEA),
        Color(0xFFFFAB91),
        Color(0xFFCE93D8),
    )
    repeat(28) { index ->
        val x = (((index * 37) % 100) / 100f) * size.width
        val y = (((index * 61) % 100) / 100f) * size.height + sin(time + index) * 18f
        drawCircle(
            color = colors[index % colors.size].copy(alpha = 0.18f),
            radius = 22f + (index % 6) * 9f,
            center = Offset(x, y),
        )
    }

    val minDimension = min(size.width, size.height)
    drawMouse(
        center = Offset(size.width * 0.2f, size.height * 0.78f),
        radius = minDimension * 0.075f,
        rotation = -12f,
        age = time,
        phase = 0.4f,
    )
    drawFly(
        center = Offset(size.width * 0.82f, size.height * 0.2f),
        radius = minDimension * 0.062f,
        rotation = 18f,
        age = time,
        phase = 1.8f,
    )
}

private fun DrawScope.drawBoardBackground(nowMillis: Long) {
    drawRect(
        brush = Brush.verticalGradient(
            listOf(
                Color(0xFFFFF59D),
                Color(0xFF80DEEA),
                Color(0xFFA5D6A7),
            ),
        ),
    )

    val time = nowMillis / 1_000f
    val colors = listOf(
        Color(0xFFFF7043),
        Color(0xFFAB47BC),
        Color(0xFF26A69A),
        Color(0xFFFFCA28),
    )
    repeat(22) { index ->
        val x = (((index * 43) % 100) / 100f) * size.width
        val y = (((index * 67) % 100) / 100f) * size.height + sin(time + index) * 12f
        val radius = 18f + (index % 5) * 9f
        drawCircle(
            color = colors[index % colors.size].copy(alpha = 0.16f),
            radius = radius,
            center = Offset(x, y),
        )
    }
}

private fun DrawScope.drawEnemy(enemy: Enemy, nowMillis: Long) {
    val minDimension = min(size.width, size.height)
    val radius = enemy.radius * minDimension
    val age = (nowMillis - enemy.bornAt).coerceAtLeast(0L) / 1_000f
    val wobble = sin(age * enemy.type.wobbleSpeed + enemy.phase) * radius * enemy.type.wobbleAmount
    val center = Offset(enemy.x * size.width, enemy.y * size.height + wobble)
    val pulse = 1f + sin(age * 10f + enemy.phase) * 0.035f

    when (enemy.type) {
        EnemyType.Mouse -> drawMouse(center, radius * pulse, enemy.rotation, age, enemy.phase)
        EnemyType.Fly -> drawFly(center, radius * pulse, enemy.rotation, age, enemy.phase)
    }
}

private fun DrawScope.drawMouse(
    center: Offset,
    radius: Float,
    rotation: Float,
    age: Float,
    phase: Float,
) {
    rotate(degrees = rotation + sin(age * 6f + phase) * 5f, pivot = center) {
        drawLine(
            color = Color(0xFF6E7182),
            start = center + Offset(-radius * 1.05f, radius * 0.08f),
            end = center + Offset(-radius * 1.78f, -radius * 0.48f),
            strokeWidth = radius * 0.12f,
            cap = StrokeCap.Round,
        )
        drawOval(
            color = Color(0xFF8E96AA),
            topLeft = center + Offset(-radius * 1.12f, -radius * 0.62f),
            size = Size(radius * 2.0f, radius * 1.28f),
        )
        drawCircle(
            color = Color(0xFFAAB2C3),
            radius = radius * 0.62f,
            center = center + Offset(radius * 0.74f, -radius * 0.05f),
        )
        drawCircle(
            color = Color(0xFFFF9FB5),
            radius = radius * 0.25f,
            center = center + Offset(radius * 0.52f, -radius * 0.5f),
        )
        drawCircle(
            color = Color(0xFFFF9FB5),
            radius = radius * 0.22f,
            center = center + Offset(radius * 0.98f, -radius * 0.46f),
        )
        drawCircle(
            color = Color(0xFF263238),
            radius = radius * 0.07f,
            center = center + Offset(radius * 0.94f, -radius * 0.2f),
        )
        drawCircle(
            color = Color(0xFFEC407A),
            radius = radius * 0.09f,
            center = center + Offset(radius * 1.28f, radius * 0.02f),
        )
        repeat(3) { index ->
            val whiskerY = (index - 1) * radius * 0.13f
            drawLine(
                color = Color.White.copy(alpha = 0.85f),
                start = center + Offset(radius * 1.1f, whiskerY),
                end = center + Offset(radius * 1.58f, whiskerY - radius * 0.16f),
                strokeWidth = radius * 0.035f,
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun DrawScope.drawFly(
    center: Offset,
    radius: Float,
    rotation: Float,
    age: Float,
    phase: Float,
) {
    val wingAlpha = 0.45f + (sin(age * 24f + phase) * 0.12f)
    rotate(degrees = rotation + sin(age * 11f + phase) * 16f, pivot = center) {
        drawOval(
            color = Color.White.copy(alpha = wingAlpha),
            topLeft = center + Offset(-radius * 1.05f, -radius * 0.92f),
            size = Size(radius * 0.95f, radius * 1.18f),
        )
        drawOval(
            color = Color.White.copy(alpha = wingAlpha),
            topLeft = center + Offset(radius * 0.1f, -radius * 0.92f),
            size = Size(radius * 0.95f, radius * 1.18f),
        )
        drawOval(
            color = Color(0xFF263238),
            topLeft = center + Offset(-radius * 0.42f, -radius * 0.82f),
            size = Size(radius * 0.84f, radius * 1.58f),
        )
        drawCircle(
            color = Color(0xFF5E35B1),
            radius = radius * 0.38f,
            center = center + Offset(0f, -radius * 0.42f),
        )
        drawCircle(
            color = Color(0xFFFF5252),
            radius = radius * 0.13f,
            center = center + Offset(-radius * 0.15f, -radius * 0.5f),
        )
        drawCircle(
            color = Color(0xFFFF5252),
            radius = radius * 0.13f,
            center = center + Offset(radius * 0.15f, -radius * 0.5f),
        )
        repeat(3) { index ->
            val y = -radius * 0.1f + index * radius * 0.28f
            drawLine(
                color = Color(0xFF263238),
                start = center + Offset(-radius * 0.35f, y),
                end = center + Offset(-radius * 0.95f, y + radius * 0.22f),
                strokeWidth = radius * 0.08f,
                cap = StrokeCap.Round,
            )
            drawLine(
                color = Color(0xFF263238),
                start = center + Offset(radius * 0.35f, y),
                end = center + Offset(radius * 0.95f, y + radius * 0.22f),
                strokeWidth = radius * 0.08f,
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun DrawScope.drawSplash(splash: Splash, nowMillis: Long) {
    val progress = ((nowMillis - splash.bornAt).coerceAtLeast(0L).toFloat() / SplashDurationMillis)
        .coerceIn(0f, 1f)
    val minDimension = min(size.width, size.height)
    val center = Offset(splash.x * size.width, splash.y * size.height)
    val baseRadius = splash.radius * minDimension
    val alpha = 1f - progress
    val color = splash.type.splashColor

    drawCircle(
        color = color.copy(alpha = 0.35f * alpha),
        radius = baseRadius * (1.15f + progress * 0.9f),
        center = center,
    )
    repeat(10) { index ->
        val angle = index / 10f * (PI * 2.0).toFloat() + splash.id * 0.2f
        val distance = baseRadius * (0.45f + progress * 1.35f + (index % 3) * 0.14f)
        drawCircle(
            color = color.copy(alpha = 0.78f * alpha),
            radius = baseRadius * (0.11f + (index % 2) * 0.04f),
            center = center + Offset(
                x = cos(angle.toDouble()).toFloat() * distance,
                y = sin(angle.toDouble()).toFloat() * distance,
            ),
        )
    }
}

private fun Enemy.contains(offset: Offset, boardSize: IntSize): Boolean {
    if (boardSize.width == 0 || boardSize.height == 0) return false
    val minDimension = min(boardSize.width, boardSize.height).toFloat()
    val center = Offset(x * boardSize.width, y * boardSize.height)
    val hitRadius = radius * minDimension * 1.35f
    return (offset - center).getDistance() <= hitRadius
}

private fun Enemy.moved(deltaMillis: Long, random: Random): Enemy {
    val seconds = deltaMillis / 1_000f
    var nextX = x + dx * seconds
    var nextY = y + dy * seconds
    var nextDx = dx
    var nextDy = dy
    val margin = radius * 1.9f

    if (nextX < -margin) {
        nextX = 1f + margin
        nextY = random.nextFloatBetween(0.12f, 0.88f)
        nextDx = random.nextFloatBetween(-type.maxSpeed, -type.minSpeed)
        nextDy = random.nextFloatBetween(-type.maxSpeed * 0.75f, type.maxSpeed * 0.75f)
    } else if (nextX > 1f + margin) {
        nextX = -margin
        nextY = random.nextFloatBetween(0.12f, 0.88f)
        nextDx = random.nextFloatBetween(type.minSpeed, type.maxSpeed)
        nextDy = random.nextFloatBetween(-type.maxSpeed * 0.75f, type.maxSpeed * 0.75f)
    }

    if (nextY < -margin) {
        nextY = 1f + margin
        nextX = random.nextFloatBetween(0.1f, 0.9f)
        nextDx = random.nextFloatBetween(-type.maxSpeed * 0.75f, type.maxSpeed * 0.75f)
        nextDy = random.nextFloatBetween(-type.maxSpeed, -type.minSpeed)
    } else if (nextY > 1f + margin) {
        nextY = -margin
        nextX = random.nextFloatBetween(0.1f, 0.9f)
        nextDx = random.nextFloatBetween(-type.maxSpeed * 0.75f, type.maxSpeed * 0.75f)
        nextDy = random.nextFloatBetween(type.minSpeed, type.maxSpeed)
    }

    return copy(x = nextX, y = nextY, dx = nextDx, dy = nextDy)
}

private fun Random.nextFloatBetween(start: Float, end: Float): Float =
    start + nextFloat() * (end - start)

private data class GameResult(
    val score: Int,
    val miceSquashed: Int,
    val fliesSquashed: Int,
    val durationSeconds: Int,
)

private data class Enemy(
    val id: Long,
    val type: EnemyType,
    val x: Float,
    val y: Float,
    val radius: Float,
    val dx: Float,
    val dy: Float,
    val bornAt: Long,
    val phase: Float,
    val rotation: Float,
)

private data class Splash(
    val id: Long,
    val type: EnemyType,
    val x: Float,
    val y: Float,
    val radius: Float,
    val bornAt: Long,
)

private enum class AppScreen {
    Menu,
    Game,
}

private enum class GameDurationOption(
    val label: String,
    val durationMillis: Long?,
    val durationSeconds: Int,
) {
    ThirtySeconds("30 seg", 30_000L, 30),
    OneMinute("1 min", 60_000L, 60),
    Infinite("∞", null, 0);

    companion object {
        fun fromName(value: String?): GameDurationOption =
            entries.firstOrNull { it.name == value } ?: ThirtySeconds
    }
}

private enum class EnemyType(
    val points: Int,
    val soundType: EnemySoundType,
    val splashColor: Color,
    val wobbleSpeed: Float,
    val wobbleAmount: Float,
    val minSpeed: Float,
    val maxSpeed: Float,
) {
    Mouse(
        points = 10,
        soundType = EnemySoundType.Mouse,
        splashColor = Color(0xFFFF80AB),
        wobbleSpeed = 7f,
        wobbleAmount = 0.08f,
        minSpeed = 0.16f,
        maxSpeed = 0.26f,
    ),
    Fly(
        points = 15,
        soundType = EnemySoundType.Fly,
        splashColor = Color(0xFF7E57C2),
        wobbleSpeed = 18f,
        wobbleAmount = 0.18f,
        minSpeed = 0.28f,
        maxSpeed = 0.44f,
    ),
}
