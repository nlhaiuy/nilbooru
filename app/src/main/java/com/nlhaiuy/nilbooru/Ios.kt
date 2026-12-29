package com.nlhaiuy.nilbooru

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalOverscrollConfiguration
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.kyant.shapes.RoundedRectangle
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ColorFilter
import kotlin.math.roundToInt

/**
 * iOS 风格组件层（自建，基于 Compose foundation）。
 *
 * 为什么不用 compose-cupertino 库：活跃 fork RobinPcrd/compose-cupertino 最新 3.3.1
 * 以 Kotlin 2.2.10 / Compose Multiplatform 1.9.3 构建且传递依赖 material3，
 * 本仓是 Kotlin 2.5.0 + compose-bom-alpha 2026.12.01，兼容性未经验证；
 * 为用库降级工具链或把未验证二进制带进正式版都不划算。
 * 这里按 iOS 26 Liquid Glass 观感自建：内容铺到悬浮玻璃 chrome 下面、
 * 玻璃胶囊/面板采样内容折射（见 Glass.kt，Backdrop 原语）、
 * 液态分段/标签胶囊、玻璃开关、浮动内嵌 sheet。跟随系统深色模式。
 * 命名用 Ios* 前缀，如实标注自建，不冒充库组件。
 */
object IosColors {
    var dark by mutableStateOf(false)
        private set
    var groupedBackground by mutableStateOf(Color(0xFFF2F2F7)); private set
    var card by mutableStateOf(Color.White); private set
    var label by mutableStateOf(Color(0xFF000000)); private set
    var secondaryLabel by mutableStateOf(Color(0xFF6D6D72)); private set
    var tertiaryLabel by mutableStateOf(Color(0xFFAEAEB2)); private set
    var separator by mutableStateOf(Color(0xFFE5E5EA)); private set
    var blue by mutableStateOf(Color(0xFF0088FF)); private set
    var red by mutableStateOf(Color(0xFFFF3B30)); private set
    var green by mutableStateOf(Color(0xFF34C759)); private set
    var searchFieldBackground by mutableStateOf(Color(0xFFE9E9EB)); private set
    var segmentedTrack by mutableStateOf(Color(0xFFE9E9EB)); private set
    var chipBackground by mutableStateOf(Color(0xFFE9E9EB)); private set
    /** 玻璃表面色（胶囊/面板底色） */
    var glassSurface by mutableStateOf(Color(0xFFFAFAFA).copy(alpha = 0.4f)); private set
    var glassPanel by mutableStateOf(Color.White.copy(alpha = 0.62f)); private set
    var solidPanel by mutableStateOf(Color.White.copy(alpha = 0.92f)); private set
    // 内容型 sheet 材质：接近不透明，边缘保留折射（iOS 26）
    var sheetPanel by mutableStateOf(Color.White.copy(alpha = 0.85f)); private set

    fun apply(darkMode: Boolean) {
        dark = darkMode
        if (darkMode) {
            groupedBackground = Color(0xFF000000)
            card = Color(0xFF1C1C1E)
            label = Color.White
            secondaryLabel = Color(0xFF98989F)
            tertiaryLabel = Color(0xFF636366)
            separator = Color(0xFF38383A)
            blue = Color(0xFF0091FF)
            red = Color(0xFFFF453A)
            green = Color(0xFF30D158)
            searchFieldBackground = Color(0xFF2C2C2E)
            segmentedTrack = Color(0xFF2C2C2E)
            chipBackground = Color(0xFF2C2C2E)
            glassSurface = Color(0xFF1C1C1E).copy(alpha = 0.45f)
            glassPanel = Color(0xFF2C2C2E).copy(alpha = 0.62f)
            solidPanel = Color(0xFF2C2C2E).copy(alpha = 0.94f)
            sheetPanel = Color(0xFF2C2C2E).copy(alpha = 0.85f)
        } else {
            groupedBackground = Color(0xFFF2F2F7)
            card = Color.White
            label = Color(0xFF000000)
            secondaryLabel = Color(0xFF6D6D72)
            tertiaryLabel = Color(0xFFAEAEB2)
            separator = Color(0xFFE5E5EA)
            blue = Color(0xFF0088FF)
            red = Color(0xFFFF3B30)
            green = Color(0xFF34C759)
            searchFieldBackground = Color(0xFFE9E9EB)
            segmentedTrack = Color(0xFFE9E9EB)
            chipBackground = Color(0xFFE9E9EB)
            glassSurface = Color(0xFFFAFAFA).copy(alpha = 0.4f)
            glassPanel = Color.White.copy(alpha = 0.62f)
            solidPanel = Color.White.copy(alpha = 0.92f)
            sheetPanel = Color.White.copy(alpha = 0.85f)
        }
    }
}

val LocalIosContentColor = compositionLocalOf { IosColors.label }

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun IosTheme(content: @Composable () -> Unit) {
    val darkMode = androidx.compose.foundation.isSystemInDarkTheme()
    IosColors.apply(darkMode)
    CompositionLocalProvider(
        LocalIosContentColor provides IosColors.label,
        // 去掉安卓过滚动拉伸（iOS 是橡皮筋回弹，拉伸观感不对）
        LocalOverscrollConfiguration provides null,
    ) {
        Box(Modifier.fillMaxSize().background(IosColors.groupedBackground)) {
            content()
        }
    }
}

@Composable
fun IosText(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalIosContentColor.current,
    fontSize: androidx.compose.ui.unit.TextUnit = 16.sp,
    fontWeight: FontWeight = FontWeight.Normal,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    androidx.compose.foundation.text.BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            // SF 字距：大字收紧、正文微收
            letterSpacing = when {
                fontSize >= 20.sp -> (-0.4).sp
                fontSize >= 15.sp -> (-0.2).sp
                else -> 0.sp
            },
            lineHeight = fontSize * 1.25f,
        ),
        maxLines = maxLines,
        overflow = overflow,
    )
}

@Composable
fun IosIcon(
    icon: ImageVector,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = LocalIosContentColor.current,
) {
    Image(
        imageVector = icon,
        contentDescription = contentDescription,
        modifier = modifier,
        colorFilter = ColorFilter.tint(tint),
    )
}

@Composable
fun IosIconButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val backdrop = LocalGlassBackdrop.current
    if (backdrop != null) {
        LiquidButton(
            onClick = onClick,
            backdrop = backdrop,
            modifier = modifier.size(44.dp),
            height = 44.dp,
            horizontalPadding = 0.dp,
            surfaceColor = IosColors.glassSurface,
        ) { content() }
    } else {
        Box(
            modifier
                .size(44.dp)
                .clip(CircleShape)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    role = Role.Button,
                    onClick = onClick,
                ),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

/** iOS 26 主按钮：蓝色染色玻璃胶囊白字。 */
@Composable
fun IosButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val backdrop = LocalGlassBackdrop.current
    if (backdrop != null && enabled) {
        LiquidButton(
            onClick = onClick,
            backdrop = backdrop,
            modifier = modifier,
            height = 52.dp,
            horizontalPadding = 22.dp,
            tint = IosColors.blue,
        ) {
            IosText(text, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    } else {
        Box(
            modifier
                .clip(RoundedCornerShape(50))
                .background(if (enabled) IosColors.blue else IosColors.tertiaryLabel)
                .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
                .padding(horizontal = 22.dp, vertical = 15.dp),
            contentAlignment = Alignment.Center,
        ) {
            IosText(text, color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun IosTextButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    color: Color = IosColors.blue,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Box(
        modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        // iOS 文本按钮按压变淡
        IosText(
            text,
            color = color.copy(alpha = if (pressed) 0.4f else 1f),
            fontSize = 17.sp,
        )
    }
}

/** iOS 26 分段胶囊：玻璃容器 + 液态选中块（可拖动），选中文字黑色、未选灰色。 */
@Composable
fun <T> IosSegmentedControl(
    items: List<T>,
    selected: T,
    label: (T) -> String,
    onSelect: (T) -> Unit,
    modifier: Modifier = Modifier,
    height: androidx.compose.ui.unit.Dp = 44.dp,
) {
    val backdrop = LocalGlassBackdrop.current
    val haptics = rememberIosHaptics()
    if (backdrop != null) {
        LiquidTabs(
            selectedIndex = { items.indexOf(selected).coerceAtLeast(0) },
            onSelect = { index -> items.getOrNull(index)?.let { onSelect(it); true } ?: false },
            backdrop = backdrop,
            tabsCount = items.size,
            modifier = modifier,
            height = height,
            accentColor = IosColors.label,
        ) {
            for (item in items) {
                LiquidTabItem(onClick = {
                    if (item != selected) haptics.tick()
                    onSelect(item)
                }) {
                    IosText(
                        label(item),
                        color = IosColors.secondaryLabel,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }
    } else {
        Row(
            modifier
                .clip(RoundedCornerShape(50))
                .background(IosColors.segmentedTrack)
                .padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            for (item in items) {
                val isSelected = item == selected
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (isSelected) IosColors.card else Color.Transparent)
                        .clickable(role = Role.Tab) { onSelect(item) }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    IosText(
                        label(item),
                        color = IosColors.label,
                        fontSize = 14.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

/** iOS 26 搜索框：玻璃面板内的胶囊输入框（面板已采样折射，框内不再叠 backdrop）。 */
@Composable
fun IosSearchField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onSearch: () -> Unit = {},
) {
    Row(
        modifier
            .clip(RoundedCornerShape(50))
            .background(IosColors.glassPanel)
            .border(0.5.dp, IosColors.separator, RoundedCornerShape(50))
            .padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IosIcon(SfMagnifyingglass, null, Modifier.size(18.dp), tint = IosColors.secondaryLabel)
        Spacer(Modifier.size(6.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) {
                IosText(placeholder, color = IosColors.secondaryLabel, fontSize = 17.sp, maxLines = 1)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = TextStyle(color = IosColors.label, fontSize = 17.sp),
                cursorBrush = SolidColor(IosColors.blue),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSearch() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** 设置页文本输入：白卡内一行，左侧标签、右侧输入。 */
@Composable
fun IosFormField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    Row(
        modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IosText(label, fontSize = 17.sp, modifier = Modifier.size(width = 84.dp, height = 22.dp))
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = IosColors.label, fontSize = 17.sp),
            cursorBrush = SolidColor(IosColors.blue),
            visualTransformation = visualTransformation,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
fun IosDivider(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(0.5.dp).background(IosColors.separator))
}

/** iOS 26 分组列表卡：大圆角（26dp，同心圆角观感）白卡 + 组标题。 */
@Composable
fun IosGroupedSection(
    title: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        if (title != null) {
            IosText(
                title,
                color = IosColors.secondaryLabel,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 4.dp, bottom = 6.dp, top = 22.dp),
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedRectangle(26.dp))
                .background(IosColors.card),
        ) { content() }
    }
}

@Composable
fun IosListRow(
    title: String,
    modifier: Modifier = Modifier,
    value: String? = null,
    titleColor: Color = IosColors.label,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Row(
        modifier
            .fillMaxWidth()
            // iOS 列表行按压整行灰底高亮，无涟漪
            .background(if (pressed) Color(0xFFE5E5EA) else Color.Transparent)
            .then(
                if (onClick != null) {
                    Modifier.clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        role = Role.Button,
                        onClick = onClick,
                    )
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 18.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IosText(title, color = titleColor, fontSize = 17.sp, modifier = Modifier.weight(1f))
        if (value != null) {
            IosText(value, color = IosColors.secondaryLabel, fontSize = 17.sp)
        }
        if (trailing != null) {
            trailing()
        } else if (onClick != null) {
            // iOS disclosure chevron
            IosText(
                "›",
                color = IosColors.tertiaryLabel,
                fontSize = 20.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 6.dp),
            )
        }
    }
}

/** iOS 26 开关：液态玻璃 toggle（可拖动，滑块按压折射）。 */
@Composable
fun IosSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier) {
    // 开关在内容层内，只采样自身轨道，不采样所在屏图层（递归绘制闪退）
    LiquidToggle(
        selected = { checked },
        onSelect = onCheckedChange,
        modifier = modifier.size(width = 64.dp, height = 28.dp),
    )
}

/** iOS 活动指示器：12 根辐条渐隐旋转（UIActivityIndicatorView）。 */
@Composable
fun IosProgress(modifier: Modifier = Modifier, color: Color = IosColors.secondaryLabel) {
    val transition = rememberInfiniteTransition(label = "ios-progress")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(1000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "ios-progress-angle",
    )
    Canvas(modifier.size(20.dp)) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val outer = size.minDimension / 2f
        val inner = outer * 0.55f
        val step = (angle / 30f).toInt()
        for (i in 0 until 12) {
            val rad = Math.toRadians((i * 30).toDouble())
            val alpha = ((i - step + 12) % 12) / 11f * 0.85f + 0.15f
            drawLine(
                color = color.copy(alpha = alpha),
                start = Offset(
                    center.x + (inner * kotlin.math.cos(rad)).toFloat(),
                    center.y + (inner * kotlin.math.sin(rad)).toFloat(),
                ),
                end = Offset(
                    center.x + (outer * kotlin.math.cos(rad)).toFloat(),
                    center.y + (outer * kotlin.math.sin(rad)).toFloat(),
                ),
                strokeWidth = size.minDimension / 10f,
                cap = StrokeCap.Round,
            )
        }
    }
}

/** iOS chip：浅灰胶囊，选中蓝底白字。 */
@Composable
fun IosChip(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val pressed by interactionSource.collectIsPressedAsState()
    Box(
        modifier
            .graphicsLayer {
                val scale = if (pressed) 0.94f else 1f
                scaleX = scale
                scaleY = scale
                alpha = if (pressed) 0.75f else 1f
            }
            .clip(RoundedCornerShape(50))
            .background(if (selected) IosColors.blue else IosColors.chipBackground)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
    ) {
        IosText(
            text,
            color = if (selected) Color.White else IosColors.label,
            fontSize = 15.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

/**
 * iOS 26 sheet：浮动内嵌玻璃卡（四边留距、大圆角、高光边）+ 抓手 + 遮罩，
 * 点遮罩或下滑关闭。无采样源时退高透白底。
 */
@Composable
fun IosSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    content: @Composable () -> Unit,
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(spring(dampingRatio = 0.9f, stiffness = 300f)) { it } +
            fadeIn(tween(150)),
        exit = slideOutVertically(tween(220)) { it } + fadeOut(tween(180)),
    ) {
        var dragOffset by remember { mutableFloatStateOf(0f) }
        // 两档位：半屏 0.62 / 全屏 0.92，上滑展开、下滑收起或关闭
        var expanded by remember { mutableStateOf(false) }
        val heightFraction by animateFloatAsState(
            targetValue = if (expanded) 0.92f else 0.62f,
            animationSpec = tween(280),
            label = "sheet-detent",
        )
        Box(
            Modifier.fillMaxSize()
                .background(Color(0x3D000000))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss,
                ),
        ) {
            val backdrop = LocalGlassBackdrop.current
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp)
                    .fillMaxHeight(heightFraction)
                    .offset { IntOffset(0, dragOffset.roundToInt().coerceAtLeast(0)) }
                    .then(
                        if (backdrop != null) {
                            Modifier.glassPanel(
                                backdrop,
                                cornerRadius = 34.dp,
                                surfaceColor = IosColors.sheetPanel,
                            )
                        } else {
                            Modifier
                                .clip(RoundedRectangle(34.dp))
                                .background(IosColors.solidPanel)
                        },
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {},
                    ),
            ) {
                // 拖拽只在顶部条区域，内容区滚动不抢手势（iOS sheet）
                Box(
                    Modifier.fillMaxWidth()
                        .pointerInput(Unit) {
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    when {
                                        dragOffset < -80f -> expanded = true
                                        dragOffset > 160f && !expanded -> onDismiss()
                                        dragOffset > 80f -> expanded = false
                                    }
                                    dragOffset = 0f
                                },
                                onDragCancel = { dragOffset = 0f },
                            ) { _, dragAmount ->
                                dragOffset = (dragOffset + dragAmount).coerceIn(-240f, 480f)
                            }
                        }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        Modifier.size(width = 36.dp, height = 5.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(IosColors.separator),
                    )
                }
                content()
            }
        }
    }
}

/** 底部 toast（替代 Material Snackbar）：玻璃胶囊。 */
/** 自动更新局内通知：一条横幅原地更新下载进度，不连弹多条。 */
@Composable
fun IosUpdateBanner(text: String, progress: Float?, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = progress != null,
        enter = fadeIn(tween(200)) + slideInVertically(tween(200)) { -it / 2 },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { -it / 2 },
        modifier = modifier,
    ) {
        val backdrop = LocalGlassBackdrop.current
        Column(
            Modifier
                .fillMaxWidth()
                .then(
                    if (backdrop != null) {
                        Modifier.glassPanel(
                            backdrop,
                            cornerRadius = 24.dp,
                            surfaceColor = IosColors.glassPanel,
                        )
                    } else {
                        Modifier
                            .clip(RoundedRectangle(24.dp))
                            .background(IosColors.solidPanel)
                    },
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            IosText(text, color = IosColors.label, fontSize = 14.sp)
            Box(
                Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(IosColors.label.copy(alpha = 0.12f)),
            ) {
                val fraction = (progress ?: 0f).coerceIn(0f, 1f)
                if (fraction > 0f) {
                    Box(
                        Modifier
                            .fillMaxWidth(fraction)
                            .height(4.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(IosColors.blue),
                    )
                }
            }
        }
    }
}

@Composable
fun IosToast(message: String?, modifier: Modifier = Modifier) {
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn(tween(200)) + slideInVertically(tween(200)) { it / 2 },
        exit = fadeOut(tween(200)) + slideOutVertically(tween(200)) { it / 2 },
        modifier = modifier,
    ) {
        val backdrop = LocalGlassBackdrop.current
        Box(
            Modifier
                .then(
                    if (backdrop != null) {
                        Modifier.glassCapsule(
                            backdrop,
                            surfaceColor = IosColors.glassPanel,
                        )
                    } else {
                        Modifier
                            .clip(RoundedCornerShape(50))
                            .background(IosColors.solidPanel)
                    },
                )
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            IosText(message ?: "", color = IosColors.label, fontSize = 14.sp)
        }
    }
}

/**
 * 下拉刷新（替代 Material PullToRefreshBox）：列表在顶部时下拉，
 * 内容跟随下移、顶部显活动指示器，松手超过阈值触发刷新。
 */
@Composable
fun IosPullRefresh(
    refreshing: Boolean,
    canPull: () -> Boolean,
    onRefresh: () -> Unit,
    modifier: Modifier = Modifier,
    indicatorTopPadding: androidx.compose.ui.unit.Dp = 10.dp,
    content: @Composable () -> Unit,
) {
    var pull by remember { mutableFloatStateOf(0f) }
    val haptics = rememberIosHaptics()
    var thresholdArmed by remember { mutableStateOf(false) }
    LaunchedEffect(pull) {
        // 拉过刷新阈值时一下刻度感（iOS 下拉刷新手感），回落重新武装
        if (pull > 72f && !thresholdArmed) {
            thresholdArmed = true
            haptics.threshold()
        } else if (pull <= 72f) {
            thresholdArmed = false
        }
    }
    val connection = remember(canPull, onRefresh) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source != NestedScrollSource.Drag) return Offset.Zero
                if (available.y > 0 && canPull()) {
                    pull = (pull + available.y * 0.5f).coerceAtMost(160f)
                    return Offset(0f, available.y)
                }
                if (available.y < 0 && pull > 0f) {
                    pull = (pull + available.y * 0.5f).coerceAtLeast(0f)
                    return Offset(0f, available.y)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                if (pull > 72f) onRefresh()
                pull = 0f
                return androidx.compose.ui.unit.Velocity.Zero
            }
        }
    }
    Box(modifier.nestedScroll(connection)) {
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = pull }) {
            content()
        }
        if (pull > 8f || refreshing) {
            Box(
                Modifier.align(Alignment.TopCenter)
                    .padding(top = indicatorTopPadding)
                    .alpha(if (refreshing) 1f else (pull / 72f).coerceIn(0f, 1f)),
            ) {
                IosProgress()
            }
        }
    }
}
