package com.carlauncher.ct200h

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Lime = Color(0xFFC6E51F)
val LimeDark = Color(0xFF9DBB12)
val Ink = Color(0xFF16180F)
val Bg = Color(0xFF1B1B1B)
val White = Color(0xFFF4F4F4)
val Muted = Color(0xFFA6A6A6)
val Red = Color(0xFFFF4A45)
val CardBrush = Brush.linearGradient(listOf(Color(0xFF505050), Color(0xFF2B2B2B)))
val CentreBrush = Brush.verticalGradient(listOf(Color(0xFF464646), Color(0xFF2E2E2E), Color(0xFF1D1D1D)))
val PurpleBrush = Brush.linearGradient(listOf(Color(0xFF8E50CB), Color(0xFF4530B8)))
val CardShape = RoundedCornerShape(22.dp)
val BarShape = RoundedCornerShape(13.dp)

val Outfit = FontFamily(
    Font(R.font.outfit_light, FontWeight.Light), Font(R.font.outfit_regular, FontWeight.Normal),
    Font(R.font.outfit_medium, FontWeight.Medium), Font(R.font.outfit_semibold, FontWeight.SemiBold),
)

@Composable
fun Label(
    text: String, size: Int, modifier: Modifier = Modifier, color: Color = White,
    weight: FontWeight = FontWeight.Normal, align: TextAlign? = null, lines: Int = 1, spacing: Float = 0.2f,
) = Text(text, modifier, color, style = TextStyle(fontFamily = Outfit, fontSize = size.sp, lineHeight = (size * 1.2f).sp, fontWeight = weight,
    letterSpacing = spacing.sp, fontFeatureSettings = "tnum"), textAlign = align, maxLines = lines, overflow = TextOverflow.Ellipsis)

fun Modifier.tap(shape: Shape = CircleShape, onLong: (() -> Unit)? = null, onClick: () -> Unit) =
    clip(shape).combinedClickable(onLongClick = onLong, onClick = onClick)

/** Icon with a touch target big enough to hit while the car is moving. */
@Composable
fun IconBtn(
    icon: ImageVector, desc: String, modifier: Modifier = Modifier, target: Dp = 44.dp, size: Dp = 24.dp,
    tint: Color = White, onLong: (() -> Unit)? = null, onClick: () -> Unit,
) = Box(modifier.size(target).tap(onLong = onLong, onClick = onClick), Alignment.Center) { Icon(icon, desc, Modifier.size(size), tint) }

@Composable
fun Panel(modifier: Modifier = Modifier, shape: Shape = CardShape, brush: Brush = CardBrush, content: @Composable BoxScope.() -> Unit) =
    Box(modifier.clip(shape).background(brush), content = content)
