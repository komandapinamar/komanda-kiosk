package com.komanda.kiosk.ui

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.TextUnit

/** Keep every digit visible, reducing the size only when the available width requires it. */
@Composable
internal fun AmountText(text: String, fontSize: TextUnit, color: Color, fontWeight: FontWeight = FontWeight.Normal) {
    val measurer = rememberTextMeasurer()
    val style = LocalTextStyle.current.copy(fontSize = fontSize, fontWeight = fontWeight)
    BoxWithConstraints {
        val width = measurer.measure(text, style = style, softWrap = false).size.width
        val scale = if (width > 0 && constraints.hasBoundedWidth && constraints.maxWidth > 0) {
            (constraints.maxWidth.toFloat() / width).coerceAtMost(1f)
        } else 1f
        var fitted = style.copy(fontSize = fontSize * scale)
        while (constraints.hasBoundedWidth && constraints.maxWidth > 0 &&
            measurer.measure(text, style = fitted, softWrap = false).size.width > constraints.maxWidth &&
            fitted.fontSize.value > 1f
        ) {
            fitted = fitted.copy(fontSize = fitted.fontSize * 0.95f)
        }
        Text(text, style = fitted, color = color, softWrap = false, maxLines = 1)
    }
}
