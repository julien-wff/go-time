package com.julien_wff.tothehome.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.julien_wff.tothehome.domain.TransitLine
import com.julien_wff.tothehome.domain.badgeColors

@Composable
fun LineBadge(line: TransitLine) {
    val (backgroundHex, foregroundHex) = line.badgeColors
    val background = badgeColor(backgroundHex) ?: MaterialTheme.colorScheme.primaryContainer
    val suppliedForeground = badgeColor(foregroundHex)
    val foreground = suppliedForeground?.takeIf {
        (maxOf(background.luminance(), it.luminance()) + 0.05f) /
            (minOf(background.luminance(), it.luminance()) + 0.05f) >= 4.5f
    } ?: if (background.luminance() > 0.179f) Color.Black else Color.White
    Box(Modifier.widthIn(min = 32.dp).clip(RoundedCornerShape(9.dp)).background(background)
        .padding(horizontal = 8.dp, vertical = 3.dp), contentAlignment = Alignment.Center) {
        Text(line.code, color = foreground, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
    }
}

private fun badgeColor(hex: String): Color? = hex.takeIf { it.matches(Regex("[0-9a-fA-F]{6}")) }
    ?.toLong(16)?.let { Color(it or 0xFF000000L) }
