package app.khairiyat.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import kotlin.math.roundToInt
import app.khairiyat.core.geo.Geo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.khairiyat.R
import app.khairiyat.notify.Speaker
import app.khairiyat.ui.theme.K
import app.khairiyat.ui.theme.KIcons
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.min
import kotlin.math.sin

/** A full screen in the design's style: 24dp padding, scrolls when the text is large. */
@Composable
fun KScreen(
    bg: Color = K.c.yellow,
    scroll: Boolean = true,
    gap: Dp = 16.dp,
    /** Stays on screen below the scrolling content, e.g. the button that moves on. */
    bottom: (@Composable ColumnScope.() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(Modifier.fillMaxSize().background(bg).safeDrawingPadding()) {
        Column(
            Modifier.weight(1f).fillMaxWidth()
                .let { if (scroll) it.verticalScroll(rememberScrollState()) else it }
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(gap),
            content = content,
        )
        if (bottom != null) Column(Modifier.fillMaxWidth().padding(start = 24.dp, end = 24.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(gap), content = bottom)
    }
}

/** Back on the left, Listen on the right: in the same place on every screen. */
@Composable
fun TopBar(onBack: (() -> Unit)?, listen: String, onDark: Boolean = false, leading: (@Composable () -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        when {
            leading != null -> leading()
            onBack != null -> Pill(stringResource(R.string.back), KIcons.Back, onBack, bg = if (onDark) K.c.crimsonDeep else K.c.white,
                fg = if (onDark) K.c.white else K.c.navy)
        }
        Spacer(Modifier.weight(1f))
        if (K.access.listenButton) ListenButton(listen, onDark)
    }
}

@Composable
fun ListenButton(text: String, onDark: Boolean = false) {
    val ctx = LocalContext.current
    Pill(stringResource(R.string.listen), KIcons.Listen, { Speaker.get(ctx).speak(text) },
        bg = if (onDark) K.c.crimsonDeep else K.c.lilac, fg = if (onDark) K.c.white else K.c.navy)
}

@Composable
fun Logo(onDark: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Canvas(Modifier.size(34.dp)) {
            val s = size.width / 40f
            val p = Path().apply {
                moveTo(20 * s, 38 * s); lineTo(13 * s, 29 * s); lineTo(9 * s, 29 * s)
                cubicTo(5 * s, 29 * s, 2 * s, 26 * s, 2 * s, 22 * s); lineTo(2 * s, 9 * s)
                cubicTo(2 * s, 5 * s, 5 * s, 2 * s, 9 * s, 2 * s); lineTo(31 * s, 2 * s)
                cubicTo(35 * s, 2 * s, 38 * s, 5 * s, 38 * s, 9 * s); lineTo(38 * s, 22 * s)
                cubicTo(38 * s, 26 * s, 35 * s, 29 * s, 31 * s, 29 * s); lineTo(27 * s, 29 * s); close()
            }
            drawPath(p, if (onDark) Color(0xFFFFC629) else Color.White)
            drawPath(p, Color(0xFF1B2260), style = Stroke(3 * s))
            drawCircle(Color(0xFF1B2260), 4.5f * s, Offset(20 * s, 15.5f * s))
        }
        Text(stringResource(R.string.app_name), style = K.t.h2, color = if (onDark) K.c.white else K.c.navy)
    }
}

@Composable
fun Pill(text: String, icon: ImageVector?, onClick: () -> Unit, bg: Color = K.c.lilac, fg: Color = K.c.navy) {
    Row(
        Modifier.heightIn(min = 52.dp).clip(RoundedCornerShape(18.dp)).background(bg).clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(24.dp))
        Text(text, style = K.t.title, color = fg)
    }
}

/**
 * The big buttons. With "Hold buttons to press" on, a press must be held (1 or 2 seconds) so a
 * pocket or bag can't press it; the button fills up while held. Screen readers still press it with one tap.
 */
@Composable
fun BigButton(
    text: String,
    icon: ImageVector? = null,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    bg: Color = K.c.navy,
    fg: Color = K.c.white,
    height: Dp = 72.dp,
    style: TextStyle = K.t.button,
    holdable: Boolean = false,
    /** The shortest hold, whatever the setting: for Come and get me. */
    minHoldMs: Long = 0L,
) {
    val holdMs = if (holdable) maxOf(K.access.holdToPress * 1000L, minHoldMs) else 0L
    val progress = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    val shape = RoundedCornerShape(24.dp)
    val press = if (holdMs == 0L) Modifier.clickable(onClick = onClick) else Modifier
        .semantics { role = Role.Button; onClick { onClick(); true } }
        .pointerInput(holdMs) {
            detectTapGestures(onPress = {
                val anim = scope.launch { progress.animateTo(1f, tween(holdMs.toInt(), easing = LinearEasing)) }
                val released = withTimeoutOrNull(holdMs) { tryAwaitRelease() }
                anim.cancel()
                scope.launch { progress.snapTo(0f) }
                if (released == null) { onClick(); tryAwaitRelease() }
            })
        }
    Box(
        modifier.fillMaxWidth().heightIn(min = height).clip(shape).background(bg)
            .drawBehind { drawRect(fg.copy(alpha = 0.22f), size = Size(size.width * progress.value, size.height)) }
            .then(press).padding(horizontal = 18.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (icon != null) Icon(icon, null, tint = fg, modifier = Modifier.size(28.dp))
            Text(text, style = style, color = fg, textAlign = TextAlign.Center)
        }
    }
}

@Composable
fun Card(bg: Color = K.c.white, modifier: Modifier = Modifier, padding: PaddingValues = PaddingValues(18.dp), content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(bg).padding(padding),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

/** One choice of several: yellow when picked. */
@Composable
fun ChoiceCard(title: String, sub: String?, selected: Boolean, onClick: () -> Unit, leading: (@Composable () -> Unit)? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 74.dp).clip(RoundedCornerShape(22.dp))
            .background(if (selected) K.c.yellow else K.c.lilac)
            .then(if (selected) Modifier.border(3.dp, K.c.navy, RoundedCornerShape(22.dp)) else Modifier)
            .clickable(onClick = onClick).semantics { stateDescription = if (selected) "selected" else "" }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f)) {
            Text(title, style = K.t.title, color = K.c.navy)
            if (sub != null) Text(sub, style = K.t.small, color = K.c.muted)
        }
        Box(Modifier.size(30.dp).clip(CircleShape).background(if (selected) K.c.navy else K.c.white), contentAlignment = Alignment.Center) {
            if (selected) Icon(KIcons.Check, null, tint = K.c.white, modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
fun Toggle(on: Boolean) {
    Box(
        Modifier.width(64.dp).size(64.dp, 38.dp).clip(RoundedCornerShape(19.dp)).background(if (on) K.c.navy else K.c.off).padding(4.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) { Box(Modifier.size(30.dp).clip(CircleShape).background(Color.White)) }
}

@Composable
fun ToggleRow(title: String, sub: String?, on: Boolean, onFlip: () -> Unit, icon: ImageVector? = null, bg: Color = K.c.white) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 74.dp).clip(RoundedCornerShape(22.dp)).background(bg)
            .clickable(onClick = onFlip).semantics(mergeDescendants = true) { role = Role.Switch; stateDescription = if (on) "on" else "off" }
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = K.c.navy, modifier = Modifier.size(28.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = K.t.title, color = K.c.navy)
            if (sub != null) Text(sub, style = K.t.small, color = K.c.muted)
        }
        Toggle(on)
    }
}

/** A row in Settings: label, value, arrow. */
@Composable
fun NavRow(title: String, value: String?, onClick: () -> Unit, icon: ImageVector? = null) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 68.dp).clip(RoundedCornerShape(20.dp)).background(K.c.white)
            .clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (icon != null) Icon(icon, null, tint = K.c.navy, modifier = Modifier.size(26.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = K.t.title, color = K.c.navy)
            if (value != null) Text(value, style = K.t.small, color = K.c.muted)
        }
        Icon(KIcons.Forward, null, tint = K.c.navy, modifier = Modifier.size(22.dp))
    }
}

@Composable
fun Avatar(name: String, bg: Color = K.c.white, size: Dp = 56.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Text(name.take(1).uppercase(), style = K.t.title.copy(fontSize = (size.value * 0.4f).sp), color = K.c.navy)
    }
}

@Composable
fun Fact(icon: ImageVector, big: String, small: String, modifier: Modifier = Modifier) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.Top) {
        Icon(icon, null, tint = K.c.navy, modifier = Modifier.size(26.dp).padding(top = 2.dp))
        Column {
            Text(big, style = K.t.title, color = K.c.navy)
            Text(small, style = K.t.small, color = K.c.muted)
        }
    }
}

/** A step in a list, with a number or a tick. */
@Composable
fun Step(n: String, title: String, sub: String?, done: Boolean, active: Boolean) {
    Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(44.dp).clip(CircleShape).background(when { done -> K.c.navy; active -> K.c.white; else -> K.c.lilac }),
            contentAlignment = Alignment.Center) {
            if (done) Icon(KIcons.Check, null, tint = K.c.white, modifier = Modifier.size(24.dp))
            else Text(n, style = K.t.title, color = K.c.navy)
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = K.t.title, color = if (done || active) K.c.navy else K.c.muted)
            if (sub != null) Text(sub, style = K.t.small, color = K.c.muted)
        }
    }
}

/**
 * The compass from the texts-only design: no map service, worked out on the phone.
 * [bearingDeg] is where they are from you; [distanceM] how far. Null bearing: centred pin.
 * The dial turns with the phone, so the line points the way they really are.
 * Their dot sits under their name, joined to yours by a line with the distance on it.
 */
@Composable
fun Radar(name: String, bearingDeg: Double?, distanceM: Double?, modifier: Modifier = Modifier) {
    val c = K.c
    val northLabel = "N"
    val heading = rememberHeading()?.toDouble() ?: 0.0
    val rel = bearingDeg?.let { it - heading }
    val there: ((Float, Float) -> Offset)? = if (rel != null && distanceM != null) {
        { w, h -> radarPoint(w, h, rel, distanceM) }
    } else null
    Box(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.radar1)) {
        Canvas(Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2, size.height / 2)
            val r = min(size.width, size.height) / 2
            drawCircle(c.radar2, r * 0.75f, center)
            drawCircle(c.radar3, r * 0.5f, center)
            drawCircle(Color.White, r * 0.25f, center)
            for (i in 0 until 16) {
                val a = Math.toRadians(i * 22.5 - heading)
                val len = if (i % 4 == 0) 16f else 8f
                val o = r * 0.92f
                drawLine(c.muted, Offset(center.x + (o * sin(a)).toFloat(), center.y - (o * cos(a)).toFloat()),
                    Offset(center.x + ((o - len) * sin(a)).toFloat(), center.y - ((o - len) * cos(a)).toFloat()), 3f)
            }
            there?.invoke(size.width, size.height)?.let { p ->
                drawLine(c.navy, center, p, 5f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 10f)))
                drawCircle(c.navy, 8.dp.toPx(), p)
                drawCircle(c.yellow, 5.dp.toPx(), p)
            }
            drawCircle(c.blue, 13.dp.toPx() / 1.4f, center)
            drawCircle(Color.White, 13.dp.toPx() / 1.4f, center, style = Stroke(4f))
        }
        AtPoint({ w, h -> val rr = min(w, h) / 2 * 0.8f; val a = Math.toRadians(-heading)
            Offset(w / 2 + (rr * sin(a)).toFloat(), h / 2 - (rr * cos(a)).toFloat()) }, above = 0f) {
            Text(northLabel, style = K.t.title, color = c.navy)
        }
        // "You" sits on the side away from the line.
        val lineDown = rel != null && distanceM != null && cos(Math.toRadians(rel)) < -0.3
        Text(stringResource(R.string.you), style = K.t.small, color = c.navy,
            modifier = Modifier.align(Alignment.Center).padding(top = if (lineDown) 0.dp else 52.dp, bottom = if (lineDown) 52.dp else 0.dp))
        if (there != null && distanceM != null) {
            // The distance 60% of the way to them (clear of your dot), then the name just above their dot.
            AtPoint({ w, h -> val p = there(w, h); Offset(w / 2 + (p.x - w / 2) * 0.6f, h / 2 + (p.y - h / 2) * 0.6f) }, above = 0f) {
                Text(Geo.distanceText(distanceM), style = K.t.small, color = c.navy,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(Color.White).padding(horizontal = 8.dp, vertical = 2.dp))
            }
            val lift = with(LocalDensity.current) { 10.dp.toPx() }
            // South of you the line runs up from their dot, so their name goes under the dot, clear of the line.
            AtPoint(there, above = if (lineDown) -lift else lift) { PinBubble(name, pointUp = lineDown) }
        } else PinBubble(name, Modifier.align(Alignment.Center).padding(bottom = 110.dp))
    }
}

/**
 * Where they are on the radar, in pixels. The rings are 100 m, 1 km and 10 km (inner, middle, outer),
 * so their dot creeps in as you get closer. Nearer than 100 m sits on the inner ring, farther than 10 km on the outer.
 */
private fun radarPoint(w: Float, h: Float, bearingDeg: Double, distanceM: Double): Offset {
    val r = min(w, h) / 2
    val frac = (0.25 + 0.25 * log10(distanceM.coerceAtLeast(1.0) / 100)).coerceIn(0.25, 0.75)
    val a = Math.toRadians(bearingDeg)
    return Offset(w / 2 + (r * frac * sin(a)).toFloat(), h / 2 - (r * frac * cos(a)).toFloat())
}

/**
 * Places [content] centred on a point of the parent box: [above] = 0 centres it there, more sits its
 * bottom that far above the point, less sits its top that far below. Kept inside the box.
 */
@Composable
private fun BoxScope.AtPoint(point: (Float, Float) -> Offset, above: Float, content: @Composable () -> Unit) {
    Layout(content, Modifier.matchParentSize()) { measurables, cons ->
        val pl = measurables.first().measure(cons.copy(minWidth = 0, minHeight = 0))
        layout(cons.maxWidth, cons.maxHeight) {
            val p = point(cons.maxWidth.toFloat(), cons.maxHeight.toFloat())
            val y = when {
                above > 0f -> p.y - above - pl.height
                above < 0f -> p.y - above
                else -> p.y - pl.height / 2f
            }
            pl.place(
                (p.x - pl.width / 2f).coerceIn(0f, (cons.maxWidth - pl.width).toFloat().coerceAtLeast(0f)).roundToInt(),
                y.coerceIn(0f, (cons.maxHeight - pl.height).toFloat().coerceAtLeast(0f)).roundToInt(),
            )
        }
    }
}

@Composable
fun PinBubble(name: String, modifier: Modifier = Modifier, bg: Color = K.c.yellow, pointUp: Boolean = false) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        if (pointUp) Canvas(Modifier.size(18.dp, 12.dp)) {
            val p = Path().apply { moveTo(0f, size.height); lineTo(size.width, size.height); lineTo(size.width / 2, 0f); close() }
            drawPath(p, Color(0xFF1B2260))
        }
        Box(Modifier.clip(RoundedCornerShape(16.dp)).background(bg).border(3.dp, K.c.navy, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp).semantics { contentDescription = name }) {
            Text(name, style = K.t.title, color = K.c.navy)
        }
        if (!pointUp) Canvas(Modifier.size(18.dp, 12.dp)) {
            val p = Path().apply { moveTo(0f, 0f); lineTo(size.width, 0f); lineTo(size.width / 2, size.height); close() }
            drawPath(p, Color(0xFF1B2260))
        }
    }
}

/**
 * For a phone that both finds and shares: the two homes side by side, always at the top.
 * [paused] puts a pause mark on My sharing, so you see your own state without switching.
 */
@Composable
fun SideTabs(sharing: Boolean, paused: Boolean, onSwitch: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(K.c.paleYellow).padding(5.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        listOf(false, true).forEach { tabSharing ->
            val on = tabSharing == sharing
            Row(
                Modifier.weight(1f).heightIn(min = 52.dp).clip(RoundedCornerShape(18.dp)).background(if (on) K.c.navy else Color.Transparent)
                    .clickable(enabled = !on, onClick = onSwitch).semantics { selected = on }.padding(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically,
            ) {
                val fg = if (on) K.c.white else K.c.navy
                Icon(if (!tabSharing) KIcons.Send else if (paused) KIcons.Pause else KIcons.Heart, null, tint = fg, modifier = Modifier.size(22.dp))
                Text(stringResource(if (tabSharing) R.string.tab_share else R.string.tab_find), style = K.t.title, color = fg)
                // Sharing is on: a green dot, so it shows from the other tab too.
                if (tabSharing && !paused) Box(Modifier.size(10.dp).clip(CircleShape).background(K.c.green))
            }
        }
    }
}

@Composable
fun Note(text: String, icon: ImageVector = KIcons.Sms, bg: Color = K.c.paleYellow) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(bg).padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = K.c.navy, modifier = Modifier.size(24.dp))
        Text(text, style = K.t.small, color = K.c.navy, modifier = Modifier.weight(1f))
    }
}

/** Buttons side by side, or one above the other when a label wouldn't fit on one line (Urdu, large text). */
@Composable
fun SideBySide(gap: Dp = 12.dp, content: @Composable () -> Unit) {
    androidx.compose.ui.layout.Layout(content, Modifier.fillMaxWidth()) { ms, c ->
        val g = gap.roundToPx()
        val w = c.maxWidth
        val part = (w - g * (ms.size - 1)) / ms.size.coerceAtLeast(1)
        val fits = ms.all { it.maxIntrinsicWidth(androidx.compose.ui.unit.Constraints.Infinity) <= part }
        val ps = ms.map { it.measure(androidx.compose.ui.unit.Constraints.fixedWidth(if (fits) part else w)) }
        val h = if (fits) ps.maxOfOrNull { it.height } ?: 0 else ps.sumOf { it.height } + g * (ps.size - 1).coerceAtLeast(0)
        layout(w, h) {
            var pos = 0
            ps.forEach { if (fits) { it.place(pos, 0); pos += part + g } else { it.place(0, pos); pos += it.height + g } }
        }
    }
}
