package com.example

import android.animation.ValueAnimator
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.example.ui.theme.*
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.*
import com.kyant.backdrop.drawPlainBackdrop
import com.kyant.backdrop.effects.*
import kotlin.math.roundToInt

private val LocalWall = staticCompositionLocalOf<Backdrop?> { null }
private val LocalMotion = compositionLocalOf { true }

@RequiresApi(33)
private object OpticsProbe {
    val supported by lazy {
        runCatching {
            val child = android.graphics.RuntimeShader(
                "uniform shader scene; half4 main(float2 xy) { return scene.eval(xy); }"
            )
            android.graphics.RenderEffect.createRuntimeShaderEffect(child, "scene")
        }.isSuccess
    }
}

@Composable
private fun Wallpaper(modifier: Modifier) {
    Spacer(modifier.drawWithCache {
        val w = size.width
        val h = size.height
        val base = Brush.verticalGradient(listOf(Color(0xFF0A1826), Color(0xFF090C1B), Color(0xFF050814)))
        fun glow(x: Float, y: Float, radius: Float, tint: Color) = Brush.radialGradient(
            listOf(tint, tint.copy(alpha = 0f)), Offset(x * w, y * h), (radius * size.minDimension).coerceAtLeast(1f)
        )
        val lights = listOf(
            glow(.02f, .12f, .84f, Color(0xA900887F)),
            glow(1.06f, .35f, .83f, Color(0xC96B49D9)),
            glow(.35f, .93f, .85f, Color(0xA53F58B9)),
            glow(-.15f, .7f, .63f, Color(0xAD23B6AE))
        )
        val ribbon = Path().apply {
            moveTo(-w * .2f, h * .58f)
            cubicTo(w * .38f, h * .83f, w * .79f, -h * .08f, w * 1.2f, h * .21f)
        }
        val silk = Brush.linearGradient(listOf(TechCyan, Color(0xFF4865FA), ScannerPurple))
        onDrawBehind {
            drawRect(base)
            lights.forEach { drawRect(it) }
            drawPath(ribbon, silk, alpha = .08f, style = Stroke(36.dp.toPx()))
            drawPath(ribbon, silk, alpha = .22f, style = Stroke(1.dp.toPx()))
        }
    })
}

@Composable
internal fun GlassWindow(
    modifier: Modifier, tab: ShieldTab, select: (ShieldTab) -> Unit, showResult: Boolean, content: @Composable () -> Unit
) {
    val resolver = LocalContext.current.contentResolver
    var solid by remember { mutableStateOf(false) }
    var motion by remember { mutableStateOf(true) }
    LifecycleResumeEffect(resolver) {
        fun enabled(name: String) = runCatching { Settings.Secure.getInt(resolver, name, 0) == 1 }.getOrDefault(false)
        solid = enabled("high_text_contrast_enabled") || enabled("accessibility_reduce_transparency")
        motion = ValueAnimator.areAnimatorsEnabled()
        onPauseOrDispose { }
    }
    var lastTab by remember { mutableStateOf(tab) }
    val wall = if (solid) null else rememberLayerBackdrop()
    val page = if (solid) null else rememberLayerBackdrop()
    val combined = if (wall != null && page != null) rememberCombinedBackdrop(wall, page) else null
    CompositionLocalProvider(LocalWall provides wall, LocalMotion provides motion) {
        Box(modifier.fillMaxSize().background(CosmicBackground)) {
            if (wall != null) Wallpaper(Modifier.matchParentSize().layerBackdrop(wall))
            Column(Modifier.fillMaxSize().safeDrawingPadding().imePadding(), horizontalAlignment = Alignment.CenterHorizontally) {
                BoxWithConstraints(Modifier.widthIn(max = 680.dp).fillMaxSize()) {
                    val compact = maxHeight < 420.dp
                    val top = if (compact) 0.dp else 74.dp
                    val height = if (compact) 56.dp else maxOf(66.dp, 48.dp + with(LocalDensity.current) { 14.sp.toDp() })
                    val scroll = key(tab) { rememberScrollState() }
                    LaunchedEffect(showResult) { if (showResult) scroll.scrollTo(0) }
                    val enter = remember(tab) { Animatable(if (motion && lastTab != tab) 0f else 1f) }
                    LaunchedEffect(tab) {
                        lastTab = tab
                        enter.animateTo(1f, tween(230))
                    }
                    Box(Modifier.fillMaxSize().then(if (page != null) Modifier.layerBackdrop(page) else Modifier)) {
                        Column(
                            Modifier.fillMaxSize().padding(top = top).clipToBounds().graphicsLayer {
                                translationY = (1 - enter.value) * 9.dp.toPx()
                                alpha = .65f + .35f * enter.value
                            }.verticalScroll(scroll).padding(start = 18.dp, end = 18.dp, top = height + 18.dp, bottom = 30.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) { content() }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        if (!compact) Header()
                        GlassSelector(
                            ShieldTab.entries.map { it.label }, tab.ordinal, { select(ShieldTab.entries[it]) },
                            Modifier.padding(horizontal = 16.dp).height(height).fillMaxWidth(),
                            icons = listOf(Icons.Outlined.Shield, Icons.Outlined.LockOpen, Icons.Outlined.Info),
                            tags = ShieldTab.entries.map { "tab_" + it.name.lowercase() },
                            source = combined, compact = compact
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun Header() {
    Row(Modifier.fillMaxWidth().height(74.dp).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(46.dp))
        Text("CipherShield", Modifier.weight(1f), color = WhiteText,
            fontWeight = FontWeight.Bold, maxLines = 1, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(14.sp, 23.sp))
        Row(Modifier.background(Color(0x55133A37), CircleShape).border(1.dp, EmeraldGreen.copy(.35f), CircleShape)
            .padding(horizontal = 11.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.size(7.dp).background(EmeraldGreen, CircleShape))
            Spacer(Modifier.width(6.dp))
            Text("Offline", color = EmeraldGreen, style = MaterialTheme.typography.labelMedium)
        }
    }
}

private val rim = Brush.linearGradient(
    0f to Color(0xAAFFFFFF), .32f to Color(0x26FFFFFF), .54f to Color(0x0AFFFFFF), 1f to Color(0x68FFFFFF)
)

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    val shape = RoundedCornerShape(26.dp)
    Column(Modifier.fillMaxWidth().clip(shape)
        .background(if (LocalWall.current == null) CosmicCard else Color(0x80111C32))
        .border(1.dp, rim, shape).padding(17.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
}

// Each control samples a parent scene. Its own labels and icons are drawn after the lens.
@Composable
internal fun Modifier.opticalGlass(
    source: Backdrop?, tint: Color, strength: Float = .12f, held: Boolean = false, dock: Boolean = false
): Modifier {
    val base = clip(CircleShape).border(1.dp, rim, CircleShape)
    if (source == null) return base.background(tint.copy(alpha = strength).compositeOver(CosmicCard))
    val view = LocalView.current
    var failed by remember(view) { mutableStateOf(false) }
    var hardware by remember(view) { mutableStateOf(false) }
    val probe = base.drawWithContent {
        val accelerated = view.isHardwareAccelerated && drawContext.canvas.nativeCanvas.isHardwareAccelerated
        if (hardware != accelerated) hardware = accelerated
        drawContent()
    }
    val shader = hardware && !failed && Build.VERSION.SDK_INT >= 33 && OpticsProbe.supported
    val wash = if (dock) Color(0xA2141B30) else tint.copy(alpha = strength)
    val inset = remember { Path() }
    val optics: DrawScope.(DrawScope.() -> Unit) -> Unit = { replay ->
        val zoom = if (held) 1.13f else 1.023f
        scale(zoom, zoom, center) { replay() }
        val edge = minOf(size.minDimension * .11f, 5.dp.toPx())
        val corner = CornerRadius((size.minDimension / 2 - edge).coerceAtLeast(0f))
        inset.reset()
        inset.addRoundRect(RoundRect(Rect(edge, edge, size.width - edge, size.height - edge), corner))
        clipPath(inset, ClipOp.Difference) { scale(.90f, .76f, center) { replay() } }
    }
    if (shader || (hardware && !failed && Build.VERSION.SDK_INT >= 31 && dock)) {
        return probe.drawPlainBackdrop(backdrop = source, shape = { CircleShape }, effects = {
            try {
                if (dock) {
                    vibrancy()
                    blur(10.dp.toPx())
                }
                if (shader) {
                    val depth = (if (held) 12.dp else if (dock) 14.dp else 8.dp).toPx()
                    lens(depth, depth * 2, chromaticAberration = !dock)
                }
            } catch (_: RuntimeException) {
                failed = true
            }
        }, onDrawBackdrop = optics, onDrawSurface = { drawRect(wash) })
    }
    var location by remember { mutableStateOf<LayoutCoordinates?>(null, neverEqualPolicy()) }
    return probe.onGloballyPositioned { location = it }.drawWithContent {
        optics(this) {
            with(source) { drawBackdrop(this@drawWithContent, location) }
        }
        drawRect(if (dock) wash.copy(alpha = .84f) else wash)
        drawContent()
    }
}

@Composable
internal fun GlassButton(
    label: String, modifier: Modifier = Modifier, icon: ImageVector? = null,
    tint: Color = TechCyan, primary: Boolean = false, enabled: Boolean = true, onClick: () -> Unit
) {
    val touch = remember { MutableInteractionSource() }
    val held by touch.collectIsPressedAsState()
    var origin by remember { mutableStateOf(Offset.Zero) }
    LaunchedEffect(touch) {
        touch.interactions.collect { if (it is PressInteraction.Press) origin = it.pressPosition }
    }
    val lift = animateFloatAsState(if (held && LocalMotion.current) 1f else 0f, spring(.62f, 480f), label = "button press")
    Row(
        modifier.fillMaxWidth().heightIn(min = if (primary) 56.dp else 48.dp).graphicsLayer {
            scaleX = 1f - .022f * lift.value
            scaleY = 1f - .032f * lift.value
            alpha = if (enabled) 1f else .54f
        }.opticalGlass(LocalWall.current, tint, if (primary) .36f else .10f, held)
            .drawBehind {
                drawRect(Color(0x44051021))
                if (held || lift.value > 0f) drawCircle(
                    Brush.radialGradient(listOf(Color(0x61FFFFFF), Color.Transparent), origin, size.width.coerceAtLeast(1f)),
                    radius = size.width, center = origin, alpha = if (held) 1f else lift.value.coerceIn(0f, 1f)
                )
            }.clickable(touch, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(20.dp), tint = tint)
            Spacer(Modifier.width(8.dp))
        }
        Text(label, color = WhiteText, textAlign = TextAlign.Center,
            style = if (primary) MaterialTheme.typography.titleMedium else MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold)
    }
}

internal fun slotAt(x: Float, width: Float, count: Int, rtl: Boolean): Int {
    val index = (x / width.coerceAtLeast(1f) * count).toInt().coerceIn(0, count - 1)
    return if (rtl) count - 1 - index else index
}

@Composable
internal fun GlassSelector(
    labels: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier,
    icons: List<ImageVector> = emptyList(), tags: List<String> = emptyList(),
    source: Backdrop? = LocalWall.current, compact: Boolean = false
) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val move = LocalMotion.current
    val count = labels.size
    val commit by rememberUpdatedState(onSelect)
    var finger by remember { mutableStateOf<Float?>(null) }
    val held = finger != null
    val lift = animateFloatAsState(if (held && move) 1f else 0f, spring(.60f, 480f), label = "lens lift")
    BoxWithConstraints(modifier.selectableGroup().pointerInput(count, rtl) {
        awaitEachGesture {
            val down = awaitFirstDown(pass = PointerEventPass.Initial)
            down.consume()
            finger = down.position.x
            try {
                while (true) {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    val change = event.changes.singleOrNull() ?: break
                    val position = change.position
                    if (change.id != down.id || change.isConsumed || position.x !in 0f..size.width.toFloat() ||
                        position.y !in 0f..size.height.toFloat()) break
                    if (change.changedToUp()) {
                        change.consume()
                        commit(slotAt(position.x, size.width.toFloat(), count, rtl))
                        break
                    }
                    if (!change.pressed) break
                    val delta = position - down.position
                    if (kotlin.math.abs(delta.y) > viewConfiguration.touchSlop &&
                        kotlin.math.abs(delta.y) > kotlin.math.abs(delta.x)) break
                    finger = position.x
                    if (kotlin.math.abs(delta.x) > viewConfiguration.touchSlop) change.consume()
                }
            } finally {
                finger = null
            }
        }
    }) {
        val density = LocalDensity.current
        val width = with(density) { maxWidth.toPx() }
        val cell = (maxWidth - 8.dp) / count
        val half = with(density) { cell.toPx() / 2 }
        val resting = if (rtl) count - 1 - selected else selected
        val restCenter = width / 2 + (resting - (count - 1) / 2f) * half * 2
        fun pointerCenter() = finger?.coerceIn(half, maxOf(half, width - half))
        val target = pointerCenter() ?: restCenter
        val middle = animateFloatAsState(target,
            if (!move || held) snap() else spring(.72f, 400f), label = "selection")
        val preview = finger?.let { slotAt(it, width, count, rtl) } ?: selected
        Spacer(Modifier.matchParentSize().opticalGlass(source, CosmicCard, dock = true))
        Box(Modifier.align(AbsoluteAlignment.CenterLeft).absoluteOffset {
            IntOffset(((pointerCenter() ?: middle.value) - half).roundToInt(), 0)
        }.width(cell).height(maxHeight - 8.dp).graphicsLayer {
            val pressure = if (move && finger != null) maxOf(.75f, lift.value) else lift.value
            translationY = -3.dp.toPx() * pressure
            scaleX = 1f + (12.dp.toPx() / size.width.coerceAtLeast(1f)) * pressure
            scaleY = 1f + (10.dp.toPx() / size.height.coerceAtLeast(1f)) * pressure
        }.opticalGlass(source, if (held) Color.White else TechCyan, if (held) .22f else .14f, held)
            .drawBehind {
                drawRect(Color(0x46081729))
                val light = ((finger ?: middle.value) / width.coerceAtLeast(1f)).coerceIn(0f, 1f)
                val center = Offset(size.width * light, 0f)
                drawRect(Brush.radialGradient(
                    listOf(Color.White.copy(if (held) .32f else .10f), Color.Transparent),
                    center, size.height.coerceAtLeast(1f)
                ))
            })
        Row(Modifier.matchParentSize().padding(horizontal = 4.dp)) {
            labels.forEachIndexed { index, label ->
                val active = index == preview
                Column(
                    Modifier.weight(1f).fillMaxHeight().clip(CircleShape)
                        .then(if (tags.isEmpty()) Modifier else Modifier.testTag(tags[index]))
                        .selectable(index == selected, role = Role.Tab, onClick = { commit(index) }),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center
                ) {
                    if (!compact && icons.isNotEmpty()) Icon(icons[index], null, Modifier.size(22.dp),
                        tint = if (active) TechCyan else SoftText)
                    Text(label, color = if (active) WhiteText else SoftText, maxLines = 1,
                        style = MaterialTheme.typography.labelLarge,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 14.sp),
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
                }
            }
        }
    }
}
