package br.com.jhonatan.avalon.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Texto no estilo "terminal" da nave. */
@Composable
fun Mono(
    text: String,
    color: Color,
    size: Int,
    modifier: Modifier = Modifier,
    bold: Boolean = false,
    align: TextAlign? = null,
    spacing: Float = 0.5f,
    maxLines: Int = Int.MAX_VALUE
) {
    Text(
        text = text,
        modifier = modifier,
        color = color,
        fontSize = size.sp,
        fontFamily = FontFamily.Monospace,
        fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
        letterSpacing = spacing.sp,
        textAlign = align,
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis
    )
}

/** Botão holográfico (borda colorida, sem ripple). */
@Composable
fun GameButton(
    text: String,
    color: Color,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(if (filled) color.copy(alpha = 0.22f) else Color(0x66041A2A))
            .border(1.5.dp, color.copy(alpha = if (enabled) 0.95f else 0.3f), shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                onClick = onClick
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Mono(
            text = text,
            color = if (enabled) color else color.copy(alpha = 0.4f),
            size = 14,
            bold = true,
            spacing = 2f,
            align = TextAlign.Center
        )
    }
}

/** Barra de status: nome, barra preenchida e valor. */
@Composable
fun StatBar(
    label: String,
    pct: Float,
    color: Color,
    valueText: String,
    modifier: Modifier = Modifier
) {
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Mono(label, Pal.Muted, 11, Modifier.width(64.dp), spacing = 1.5f, maxLines = 1)
        Box(
            modifier = Modifier
                .weight(1f)
                .height(10.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Pal.Cyan.copy(alpha = 0.12f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(fraction = (pct / 100f).coerceIn(0f, 1f))
                    .background(color)
            )
        }
        Mono(valueText, color, 12, Modifier.width(48.dp), bold = true, align = TextAlign.End, maxLines = 1)
    }
}

/** Ícone de ação do topo (silenciar, pausar, reiniciar). */
@Composable
fun TopIconButton(kind: TopIcon, active: Boolean = false, onClick: () -> Unit) {
    val color = if (active) Pal.Amber else Pal.Cyan
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .border(1.dp, color.copy(alpha = 0.5f), CircleShape)
            .background(Color(0x55041A2A))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(22.dp)) {
            val s = size.minDimension
            when (kind) {
                TopIcon.PAUSE -> {
                    drawRoundRect(color, Offset(s * 0.22f, s * 0.15f), Size(s * 0.2f, s * 0.7f), CornerRadius(2f))
                    drawRoundRect(color, Offset(s * 0.58f, s * 0.15f), Size(s * 0.2f, s * 0.7f), CornerRadius(2f))
                }
                TopIcon.PLAY -> {
                    val p = Path().apply {
                        moveTo(s * 0.28f, s * 0.15f)
                        lineTo(s * 0.85f, s * 0.5f)
                        lineTo(s * 0.28f, s * 0.85f)
                        close()
                    }
                    drawPath(p, color)
                }
                TopIcon.RESTART -> {
                    drawIcon(Icons.Rotate, color, Offset.Zero, s)
                    drawIcon(Icons.RotateArrow, color, Offset.Zero, s)
                }
                TopIcon.SOUND_ON -> {
                    drawIcon(Icons.Speaker, color, Offset.Zero, s, filled = true)
                    drawIcon(Icons.Waves, color, Offset.Zero, s)
                }
                TopIcon.SOUND_OFF -> {
                    drawIcon(Icons.Speaker, color, Offset.Zero, s, filled = true)
                    drawIcon(Icons.Slash, color, Offset.Zero, s, strokeUnits = 2.2f)
                }
            }
        }
    }
}

enum class TopIcon { PAUSE, PLAY, RESTART, SOUND_ON, SOUND_OFF }

/** Linha pequena com espaço entre itens, usada nas telas de texto. */
@Composable
fun SpacedRow(content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) { content() }
}
