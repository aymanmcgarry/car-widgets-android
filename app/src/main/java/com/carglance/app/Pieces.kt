package com.carglance.app

import android.graphics.Bitmap
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

val Night = Color(argb(NIGHT_COLOR)); val Card = Color(0xFF1B1650); val ChipBack = Color(0xFF231C5C); val Line = Color(0xFF2F286E); val Second = Color(0xFF2F2678)
val Ink = Color(argb(INK)); val Soft = Color(argb(SOFT))
val Glow.color get() = Color(argb(hex))

val LocalModel = staticCompositionLocalOf<AppModel> { error("no model") }
val LocalPurchases = staticCompositionLocalOf<Purchases> { error("no purchases") }
/** The time on the previews. Goes on every minute. */
val LocalNow = compositionLocalOf { 0L }
/** Tests draw at once, so a picture of the screen is never taken too early. */
var drawsAtOnce = false

@Composable
fun rememberSora(): FontFamily {
    val assets = LocalContext.current.assets
    return remember { FontFamily(Font("Sora-Regular.ttf", assets, FontWeight.Normal), Font("Sora-SemiBold.ttf", assets, FontWeight.SemiBold), Font("Sora-Bold.ttf", assets, FontWeight.Bold)) }
}
val LocalSora = staticCompositionLocalOf<FontFamily> { FontFamily.Default }

@Composable
fun Words(text: String, size: Int = 16, modifier: Modifier = Modifier, weight: FontWeight = FontWeight.Normal, color: Color = Ink, align: TextAlign? = null, lines: Int = Int.MAX_VALUE) =
    Text(text, modifier, color, fontSize = size.sp, fontFamily = LocalSora.current, fontWeight = weight, textAlign = align, maxLines = lines, overflow = TextOverflow.Ellipsis,
        lineHeight = (size * if (size >= 26) 1.15f else 1.35f).sp, letterSpacing = if (size >= 26) (-0.035).em else 0.em)
@Composable fun Strong(text: String, size: Int = 17, modifier: Modifier = Modifier, color: Color = Ink, align: TextAlign? = null, lines: Int = Int.MAX_VALUE) = Words(text, size, modifier, FontWeight.SemiBold, color, align, lines)
@Composable fun Quiet(text: String, size: Int = 15, modifier: Modifier = Modifier, align: TextAlign? = null) = Words(text, size, modifier, color = Soft, align = align)
@Composable fun Heading(text: String, modifier: Modifier = Modifier, size: Int = 32) = Strong(text, size, modifier.semantics { heading() })
@Composable fun Part(title: String, gap: Int = 14, content: @Composable ColumnScope.() -> Unit) = Column(verticalArrangement = Arrangement.spacedBy(gap.dp)) { Heading(title, size = 20); content() }

@Composable
fun MainButton(text: String, modifier: Modifier = Modifier, fill: Color = Ink, color: Color = Night, enabled: Boolean = true, onClick: () -> Unit) = Box(
    modifier.fillMaxWidth().heightIn(min = 58.dp).alpha(if (enabled) 1f else 0.45f).clip(RoundedCornerShape(18.dp)).background(fill).clickable(enabled, role = Role.Button, onClick = onClick).padding(12.dp, 8.dp),
    contentAlignment = Alignment.Center) { Strong(text, 18, color = color, align = TextAlign.Center) }
@Composable
fun QuietButton(text: String, modifier: Modifier = Modifier, color: Color = Ink, onClick: () -> Unit) = Box(
    modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) { Strong(text, 17, color = color, align = TextAlign.Center) }

@Composable
fun Symbol(id: Int, size: Dp = 20.dp, color: Color = Ink, label: String? = null, modifier: Modifier = Modifier) = Icon(painterResource(id), label, modifier.size(size), color)
@Composable
fun RoundButton(id: Int, label: String, fill: Color = ChipBack, tint: Color = Ink, onClick: () -> Unit) =
    Box(Modifier.size(48.dp).clip(CircleShape).background(fill).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) { Symbol(id, 22.dp, tint, label) }
@Composable fun Arrow() = Symbol(R.drawable.ic_forward, 18.dp, Soft)
@Composable fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(Line))

/** A dark page with a round back button. */
@Composable
fun Page(title: String = "", footer: (@Composable ColumnScope.() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val model = LocalModel.current
    Column(Modifier.fillMaxSize().background(Night).windowInsetsPadding(WindowInsets.safeDrawing), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), contentAlignment = Alignment.CenterStart) {
            RoundButton(R.drawable.ic_back, t("Back")) { model.back() }
            if (title.isNotEmpty()) Strong(title, 17, Modifier.fillMaxWidth().padding(horizontal = 56.dp).semantics { heading() }, align = TextAlign.Center, lines = 1)
        }
        Column(Modifier.weight(1f).widthIn(max = 640.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp, 8.dp, 24.dp, 24.dp), content = content)
        if (footer != null) Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(24.dp, 10.dp, 24.dp, 12.dp), Arrangement.spacedBy(12.dp), Alignment.CenterHorizontally, footer)
    }
}

/** A picture that is drawn away from the main thread, and again when `keys` change. */
@Composable
fun Drawn(vararg keys: Any?, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Fit, label: String? = null, draw: () -> Bitmap?) {
    val image = if (drawsAtOnce) remember(*keys) { draw() } else produceState<Bitmap?>(null, *keys) { value = withContext(Dispatchers.Default) { draw() } }.value
    if (image == null) Box(modifier) else Image(image.asImageBitmap(), label, modifier, contentScale = scale)
}

/** A widget at its real shape, exactly as it looks on the Home Screen. */
@Composable
fun WidgetTile(kind: Kind, setup: Setup, side: Dp, picture: Bitmap? = null, style: ClockStyle = setup.shownClockStyle, isShining: Boolean = false, modifier: Modifier = Modifier) {
    val model = LocalModel.current; val now = LocalNow.current; val pixels = with(LocalDensity.current) { side.roundToPx() }
    val spoken = t("%s widget", kind.title)
    Box(modifier.then(if (isShining) Modifier.shine(setup.glowFor(kind).color) else Modifier)) {
        Drawn(kind, setup, now / MINUTE, picture, style, model.pictures, pixels, modifier = Modifier.size(side).clip(RoundedCornerShape(side * 0.18f)).semantics { contentDescription = spoken }) {
            model.faces.flat(model.faces.draw(kind, setup, now, pixels, pixels, picture, style), now)
        }
    }
}
/** Soft light around a widget. */
fun Modifier.shine(color: Color) = drawBehind {
    val radius = size.maxDimension * 0.7f
    drawCircle(Brush.radialGradient(0f to color.copy(alpha = 0.55f), 0.6f to color.copy(alpha = 0.3f), 1f to Color.Transparent, center = center, radius = radius), radius)
}

/** A scene with a car in it. */
@Composable
fun SceneTile(scene: Backdrop, car: Bitmap?, glow: Glow, side: Dp, view: CarView? = null, corner: Dp = side * 0.22f) {
    val model = LocalModel.current; val pixels = with(LocalDensity.current) { side.roundToPx() }
    Drawn(scene, car, glow, view, pixels, modifier = Modifier.size(side).clip(RoundedCornerShape(corner)).background(Card)) { car?.let { model.scenes.render(null, it, PhotoLook(scene, glow, view = view), pixels) } }
}

/** A box to type a few words in. A tap anywhere on it starts. */
@Composable
fun WordField(label: String, text: String, limit: Int, prompt: String, keyboard: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    val focus = remember { FocusRequester() }; val manager = LocalFocusManager.current
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Card).clickable(onClickLabel = label) { focus.requestFocus() }.padding(18.dp, 12.dp)) {
        Quiet(label)
        BasicTextField(text, { onChange(it.take(limit)) }, Modifier.fillMaxWidth().padding(top = 2.dp).focusRequester(focus).semantics { contentDescription = label }.testTag(label), singleLine = true,
            textStyle = TextStyle(Ink, 20.sp, FontWeight.SemiBold, fontFamily = LocalSora.current), cursorBrush = SolidColor(Glow.PINK.color),
            keyboardOptions = KeyboardOptions(KeyboardCapitalization.Sentences, keyboardType = keyboard, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { manager.clearFocus() },
            decorationBox = { field -> Box { if (text.isEmpty()) Strong(prompt, 20, color = Soft.copy(alpha = 0.6f), modifier = Modifier.clearAndSetSemantics {}); field() } })
    }
}
/** A line in a form, as large as a box to type in. */
@Composable
fun FormLine(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable RowScope.() -> Unit) = Row(
    modifier.fillMaxWidth().heightIn(min = 64.dp).clip(RoundedCornerShape(20.dp)).background(Card).then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(18.dp, 8.dp),
    Arrangement.spacedBy(12.dp), Alignment.CenterVertically, content)
@Composable
fun SwitchLine(title: String, isOn: Boolean, onChange: (Boolean) -> Unit) = FormLine(Modifier.semantics(mergeDescendants = true) {}, { onChange(!isOn) }) {
    Strong(title, 17, Modifier.weight(1f))
    Switch(isOn, null, colors = SwitchDefaults.colors(checkedTrackColor = Glow.PINK.color, checkedThumbColor = Color.White, uncheckedTrackColor = ChipBack, uncheckedThumbColor = Soft, uncheckedBorderColor = Line))
}

@Composable
fun Chip(title: String, isChosen: Boolean, modifier: Modifier = Modifier, isLocked: Boolean = false, size: Int = 16, onClick: () -> Unit) = Row(
    modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(if (isChosen) Ink else ChipBack).selectable(isChosen, role = Role.RadioButton, onClick = onClick).padding(horizontal = if (size < 16) 6.dp else 17.dp),
    Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), Alignment.CenterVertically) {
    Strong(title, size, color = if (isChosen) Night else Ink, lines = 1)
    if (isLocked) Symbol(R.drawable.ic_lock, 15.dp, if (isChosen) Night else Ink, t("part of Plus"))
}
/** Chips on a line that runs to both edges of the page. */
@Composable
fun SideScroll(gap: Dp = 10.dp, edge: Dp = 24.dp, content: @Composable RowScope.() -> Unit) = Row(
    Modifier.bleed(edge).horizontalScroll(rememberScrollState()).padding(horizontal = edge), Arrangement.spacedBy(gap), Alignment.Top, content)
/** Undoes the padding of the page around it, so a line can scroll from edge to edge. */
fun Modifier.bleed(by: Dp) = layout { content, limits ->
    val more = by.roundToPx() * 2
    val placed = content.measure(limits.copy(minWidth = limits.maxWidth + more, maxWidth = limits.maxWidth + more))
    layout(limits.maxWidth, placed.height) { placed.place(-more / 2, 0) }
}

@Composable
fun GlowPicker(glow: Glow, onPick: (Glow) -> Unit) {
    val view = LocalView.current
    Row(Modifier.fillMaxWidth()) {
        for (option in Glow.entries) Box(Modifier.weight(1f).height(52.dp).selectable(option == glow, role = Role.RadioButton) { view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK); onPick(option) }.semantics { contentDescription = option.title }, Alignment.Center) {
            if (option == glow) Box(Modifier.size(48.dp).border(BorderStroke(2.5.dp, Ink), CircleShape))
            Box(Modifier.size(36.dp).clip(CircleShape).background(option.color))
        }
    }
}
/** The color of one widget. Without Plus, one color is used everywhere. */
@Composable
fun ColorPart(glow: Glow, isForAll: Boolean, onPick: (Glow) -> Unit) = Part(t("Color"), 8) {
    GlowPicker(glow, onPick)
    if (isForAll) Quiet(t("One color for all your widgets. Plus gives each its own."))
}

/** The night scene with the person's car, fading into the page. */
@Composable
fun Hero(picture: Bitmap?, glow: Glow, height: Dp, modifier: Modifier = Modifier) {
    val model = LocalModel.current
    Box(modifier.fillMaxWidth().height(height).drawWithContent {
        drawContent()
        // On a tablet the picture ends before the screen does.
        if (size.width > 600.dp.toPx()) drawRect(Brush.horizontalGradient(0f to Night, 0.12f to Night.copy(alpha = 0f), 0.88f to Night.copy(alpha = 0f), 1f to Night))
    }) {
        Drawn(picture, glow, modifier = Modifier.fillMaxSize().clearAndSetSemantics {}, scale = ContentScale.Crop) { picture ?: model.scenes.render(null, model.scenes.sample, PhotoLook(glow = glow), 1080) }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to Night, 0.3f to Night.copy(alpha = 0f), 0.72f to Night.copy(alpha = 0f), 1f to Night)))
    }
}

@Composable
fun StepList(steps: List<Pair<String, String>>) = Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
    steps.forEachIndexed { index, (title, detail) ->
        Row(Modifier.semantics(mergeDescendants = true) {}, Arrangement.spacedBy(16.dp)) {
            Box(Modifier.size(40.dp).clip(CircleShape).background(Glow.PINK.color), Alignment.Center) { Strong("${index + 1}", 18, color = Night) }
            Column(Modifier.padding(top = 7.dp)) { Strong(title, 18); Quiet(detail, 16) }
        }
    }
}
