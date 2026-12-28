package com.dearly.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal val Ink = Color(0xFF162750)
internal val Muted = Color(0xFF506080)
internal val Blue = Color(0xFF294EC6)
internal val Wash = Color(0xFFE9EEFF)
internal val Paper = Color(0xFFF6F7FD)
internal val Sky = Color(0xFFFFF3E6)
internal val Coral = Color(0xFFFF7956)
internal val AlertInk = Color(0xFFAB362C)

@Composable
internal fun Wordmark() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(33.dp)) {
            scale(size.width / 34f, pivot = Offset.Zero) {
                drawCircle(Coral, 7f, Offset(21f, 10f))
                drawPath(Path().apply {
                    moveTo(2f, 8f)
                    cubicTo(17f, 8f, 17f, 23f, 29f, 23f)
                    cubicTo(24f, 35f, 1f, 35f, 2f, 8f)
                }, Blue)
                drawPath(Path().apply {
                    moveTo(18f, 20f)
                    quadraticBezierTo(24f, 13f, 33f, 14f)
                    quadraticBezierTo(31f, 27f, 18f, 20f)
                }, Color(0xFF6485F4))
            }
        }
        Text("Dearly", Modifier.padding(start = 6.dp), color = Ink, fontSize = 24.sp,
            letterSpacing = (-1).sp, fontWeight = FontWeight.Bold)
    }
}

// A 390 × 156 landscape. Keep the sun round and let the hills run to the edges.
@Composable
internal fun Riverside(modifier: Modifier = Modifier) {
    Canvas(modifier.fillMaxWidth().aspectRatio(390f / 156f)) {
        scale(size.width / 390f, pivot = Offset.Zero) {
            fun shape(color: Color, block: Path.() -> Unit) = drawPath(Path().apply(block), color)
            fun line(color: Color, x: Float, y: Float, end: Float, width: Float) =
                drawLine(color, Offset(x, y), Offset(end, y), width, StrokeCap.Round)
            drawRect(Brush.verticalGradient(listOf(Sky, Color(0xFFFFC4A4)), endY = 107f),
                size = androidx.compose.ui.geometry.Size(390f, 156f))
            val sun = Offset(249f, 66f)
            drawCircle(Color(0xFFFFD79C), 53f, sun)
            drawCircle(Color(0xFFFFA15F), 40f, sun)
            drawCircle(Coral, 34f, sun)
            line(Sky, 264f, 53f, 311f, 4f)
            line(Sky, 275f, 46f, 294f, 3f)
            line(Sky, 115f, 54f, 168f, 4f)
            line(Sky, 141f, 47f, 158f, 3f)
            for ((x, y) in listOf(139f to 30f, 163f to 20f, 178f to 36f)) {
                drawPath(Path().apply {
                    moveTo(x - 6, y - 3)
                    quadraticBezierTo(x - 2, y - 3, x, y)
                    quadraticBezierTo(x + 2, y - 5, x + 7, y - 5)
                }, Ink, style = Stroke(1.7f, cap = StrokeCap.Round))
            }
            shape(Color(0xFFC4AADE)) {
                moveTo(0f, 79f)
                cubicTo(90f, 32f, 109f, 111f, 173f, 74f)
                cubicTo(222f, 44f, 243f, 124f, 316f, 65f)
                lineTo(390f, 61f); lineTo(390f, 108f); lineTo(0f, 108f)
            }
            shape(Color(0xFF848DDC)) {
                moveTo(0f, 34f)
                cubicTo(66f, 18f, 66f, 75f, 122f, 79f)
                cubicTo(177f, 80f, 178f, 103f, 249f, 99f)
                cubicTo(313f, 95f, 320f, 22f, 390f, 32f)
                lineTo(390f, 106f); lineTo(0f, 106f)
            }
            shape(Color(0xFF445DC0)) {
                moveTo(0f, 55f)
                cubicTo(68f, 42f, 57f, 98f, 185f, 103f)
                lineTo(0f, 105f)
                moveTo(390f, 46f)
                cubicTo(345f, 42f, 353f, 91f, 277f, 105f)
                lineTo(390f, 108f)
            }
            drawRect(Brush.verticalGradient(listOf(Color(0xFFFFD2AF), Color(0xFFB4CEFF)), 103f, 156f),
                Offset(0f, 103f), androidx.compose.ui.geometry.Size(390f, 53f))
            listOf(32f, 18f, 27f, 12f, 17f, 6f).forEachIndexed { i, half ->
                line(Color(0xFFFFF4CE), 249 - half, 106f + i * 5, 249 + half, 2.5f)
            }
            shape(Ink) {
                moveTo(72f, 114f); quadraticBezierTo(95f, 120f, 125f, 113f)
                quadraticBezierTo(103f, 132f, 72f, 114f)
            }
            drawCircle(Ink, 2.7f, Offset(94f, 107f))
            line(Ink, 94f, 111f, 96f, 8f)
            shape(Color(0xFFFFF1B7)) {
                moveTo(86f, 106f); lineTo(93f, 100f); lineTo(101f, 106f)
            }
            drawLine(Ink, Offset(95f, 110f), Offset(112f, 124f), 1.7f)
            line(Color(0xFF7386D6), 86f, 126f, 103f, 2f)
            for (right in listOf(false, true)) {
                scale(if (right) -1f else 1f, 1f, Offset(195f, 0f)) {
                    shape(Ink) {
                        moveTo(0f, 106f); quadraticBezierTo(33f, 108f, 86f, 156f)
                        lineTo(0f, 156f)
                    }
                    for (i in 0..8) {
                        val x = i * 7f
                        val h = 10f + (i * 13 % 23)
                        val y = 118f + i * 4
                        drawLine(Ink, Offset(x, y), Offset(x + 6, y - h), 2f)
                        drawOval(Ink, Offset(x, y - h - 7), androidx.compose.ui.geometry.Size(13f, 20f))
                        drawCircle(Coral, 2.5f, Offset(x + 3, y - h + 7))
                    }
                }
            }
        }
    }
}

@Composable
internal fun RowScope.DayTab(icon: ImageVector, label: String, active: Boolean, select: () -> Unit) {
    val tint = if (active) Blue else Muted
    Column(Modifier.weight(1f).clip(RoundedCornerShape(18.dp))
        .selectable(active, role = Role.Tab, onClick = select).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(58.dp, 34.dp).background(if (active) Wash else Color.Transparent, CircleShape),
            contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(24.dp), tint = tint)
        }
        Text(label, color = tint, textAlign = TextAlign.Center, fontSize = 14.sp, lineHeight = 20.sp,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium)
    }
}
