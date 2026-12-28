package com.liskovsoft.bilibili

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.LocalScrollbarStyle
import androidx.compose.foundation.TooltipArea
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.platform.Font
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

internal data class Palette(
    val name: String, val canvas: Color, val panel: Color, val surface: Color,
    val highlight: Color, val ink: Color, val muted: Color, val focus: Color,
    val action: Color, val radius: Int
) {
    val corners = RoundedCornerShape(radius.dp)
    val small = RoundedCornerShape((radius * 0.62f).dp)
}

private fun elements(resource: String, tag: String): List<Element> {
    val xml = DocumentBuilderFactory.newInstance().apply {
        setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
    }.newDocumentBuilder()
    val nodes = checkNotNull(Palette::class.java.getResourceAsStream("/$resource")).use {
        xml.parse(it).getElementsByTagName(tag)
    }
    return List(nodes.length) { nodes.item(it) as Element }
}

internal val themes by lazy {
    val names = elements("desktop_names.xml", "string").associate { it.getAttribute("name") to it.textContent }
    elements("desktop_themes.xml", "style").mapNotNull { style ->
        val key = "desk_" + style.getAttribute("name").removePrefix("Desk").lowercase()
        val title = names[key] ?: return@mapNotNull null
        val items = style.getElementsByTagName("item")
        val data = List(items.length) { items.item(it) as Element }.associate { it.getAttribute("name") to it.textContent }
        fun color(suffix: String) = Color(0xff000000L or data.getValue("desk$suffix").removePrefix("#").toLong(16))
        Palette(title, color("Canvas"), color("Panel"), color("Surface"), color("Highlight"),
            color("Ink"), color("Muted"), color("Focus"), color("Action"), data.getValue("deskRadius").removeSuffix("dp").toInt())
    }.also { check(it.isNotEmpty()) }
}

internal val LocalPalette = staticCompositionLocalOf { themes.first() }
internal val palette: Palette @Composable get() = LocalPalette.current

private val glyphFont by lazy {
    val fonts = File(System.getenv("WINDIR"), "Fonts")
    val file = listOf("SegoeIcons.ttf", "segmdl2.ttf").map { File(fonts, it) }.firstOrNull { it.isFile }
    file?.let { FontFamily(Font(it)) }
}

@Composable
internal fun DesktopTheme(theme: Palette, content: @Composable () -> Unit) {
    val colors = if (theme.canvas.luminance() < 0.4f) darkColorScheme() else lightColorScheme()
    val scrollbar = LocalScrollbarStyle.current.copy(
        unhoverColor = theme.muted.copy(alpha = 0.75f), hoverColor = theme.focus
    )
    CompositionLocalProvider(LocalPalette provides theme, LocalScrollbarStyle provides scrollbar) {
        MaterialTheme(colorScheme = colors.copy(
            primary = theme.focus, onPrimary = theme.canvas, primaryContainer = theme.action,
            onPrimaryContainer = Color.White, background = theme.canvas, onBackground = theme.ink,
            surface = theme.surface, surfaceContainer = theme.surface, onSurface = theme.ink,
            surfaceVariant = theme.highlight, onSurfaceVariant = theme.muted, outline = theme.muted.copy(alpha = 0.4f)
        )) {
            CompositionLocalProvider(LocalContentColor provides theme.ink, content = content)
        }
    }
}

@Composable
internal fun Glyph(code: Int, size: Int = 18, tint: Color = LocalContentColor.current) {
    Text(if (glyphFont == null) "•" else code.toChar().toString(), fontFamily = glyphFont,
        fontSize = size.sp, lineHeight = (size + 2).sp, color = tint, maxLines = 1)
}

@Composable
internal fun Modifier.actionSurface(
    active: Boolean = false,
    idle: Color = Color.Transparent,
    shape: RoundedCornerShape = palette.small,
    action: () -> Unit
): Modifier {
    val source = remember { MutableInteractionSource() }
    val hover by source.collectIsHoveredAsState()
    val focus by source.collectIsFocusedAsState()
    return clip(shape).background(when {
        active -> palette.highlight
        hover || focus -> palette.focus.copy(alpha = 0.10f)
        else -> idle
    }).then(if (focus) Modifier.border(2.dp, palette.focus, shape) else Modifier)
        .pointerHoverIcon(PointerIcon.Hand).hoverable(source)
        .clickable(interactionSource = source, indication = null, role = Role.Button, onClick = action)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun Tool(icon: Int, label: String, selected: Boolean = false, click: () -> Unit) {
    TooltipArea(tooltip = {
        Surface(shape = palette.small, color = palette.ink, contentColor = palette.canvas, shadowElevation = 4.dp) {
            Text(label, Modifier.padding(horizontal = 10.dp, vertical = 6.dp), fontSize = 13.sp)
        }
    }) {
        Box(Modifier.size(38.dp).semantics { contentDescription = label }.actionSurface(selected, action = click),
            contentAlignment = Alignment.Center) {
            Glyph(icon, 18, if (selected) palette.focus else palette.ink)
        }
    }
}

@Composable
internal fun Chip(label: String, selected: Boolean = false, icon: Int? = null, click: () -> Unit) {
    Row(Modifier.heightIn(min = 35.dp).actionSurface(selected, palette.surface, action = click)
        .padding(horizontal = 13.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        val tint = if (selected) palette.focus else palette.muted
        if (icon != null) Glyph(icon, 15, tint)
        Text(label, color = tint, fontSize = 14.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun Primary(label: String, enabled: Boolean = true, click: () -> Unit) {
    Button(onClick = click, enabled = enabled, shape = palette.small,
        colors = ButtonDefaults.buttonColors(containerColor = palette.action, contentColor = Color.White)) {
        Text(label, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
internal fun Status(message: String, retry: String = "重新載入", action: (() -> Unit)? = null) {
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally) {
        if (message.isBlank()) CircularProgressIndicator(Modifier.size(30.dp), strokeWidth = 3.dp)
        else {
            Text(message, color = palette.muted)
            if (action != null) Primary(retry, click = action)
        }
    }
}
