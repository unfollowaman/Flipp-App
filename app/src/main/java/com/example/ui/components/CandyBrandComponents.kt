package com.example.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.FlippSpacing
import com.example.ui.theme.FlippTheme
import com.example.ui.theme.InkColor
import com.example.ui.theme.ToolIconBadgeBg
import com.example.ui.theme.ToolIconBadgeBorder
import com.example.ui.theme.rememberPrefersReducedMotion

/**
 * Candy Brutalism loading indicator: crisp #111111 ink ring with Candy Pink & Mint rotating arcs
 * and reduced-motion static fallback.
 */
@Composable
fun CandyLoadingSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp
) {
    val colors = FlippTheme.colors
    val reducedMotion = rememberPrefersReducedMotion()
    val angle = if (reducedMotion) {
        0f
    } else {
        val transition = rememberInfiniteTransition(label = "candySpinner")
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "candySpinnerAngle"
        ).value
    }

    Canvas(
        modifier = modifier
            .size(size)
            .semantics { contentDescription = "Processing" }
    ) {
        val strokePx = 4.dp.toPx()
        val inset = strokePx / 2f
        val arcSize = Size(this.size.width - strokePx, this.size.height - strokePx)
        val topLeft = Offset(inset, inset)

        drawArc(
            color = colors.outlineVariant,
            startAngle = 0f,
            sweepAngle = 360f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx)
        )
        drawArc(
            color = colors.ink,
            startAngle = angle,
            sweepAngle = 120f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
        drawArc(
            color = colors.candyPink,
            startAngle = angle + 145f,
            sweepAngle = 80f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
        drawArc(
            color = colors.candyMint,
            startAngle = angle + 250f,
            sweepAngle = 80f,
            useCenter = false,
            topLeft = topLeft,
            size = arcSize,
            style = Stroke(width = strokePx, cap = StrokeCap.Round)
        )
    }
}

/**
 * Signature 3-stroke pink comic spark accent (`16dp x 16dp`) used beside the Flipp wordmark.
 */
@Composable
fun CandyComicSpark(
    modifier: Modifier = Modifier,
    color: Color = FlippTheme.colors.shadowPink
) {
    Canvas(modifier = modifier.size(16.dp)) {
        val sx = size.width / 16f
        val sy = size.height / 16f
        val strokePx = 2f * sx
        drawLine(
            color = color,
            start = Offset(2f * sx, 5f * sy),
            end = Offset(7f * sx, 2f * sy),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(3f * sx, 9f * sy),
            end = Offset(10f * sx, 8f * sy),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )
        drawLine(
            color = color,
            start = Offset(4f * sx, 13f * sy),
            end = Offset(9f * sx, 14f * sy),
            strokeWidth = strokePx,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Flipp wordmark with 4dp #FF4D94 pink underline + comic spark accent.
 */
@Composable
fun FlippWordmark(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val wordmarkShape = RoundedCornerShape(8.dp)
    Row(
        modifier = modifier
            .then(
                if (onClick != null) {
                    Modifier
                        .sizeIn(minHeight = FlippSpacing.MinTouchTarget)
                        .clip(wordmarkShape)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(
                                bounded = true,
                                color = MaterialTheme.colorScheme.onSurface
                            ),
                            role = Role.Button,
                            onClickLabel = "Go to Home screen",
                            onClick = onClick
                        )
                        .padding(horizontal = 4.dp)
                } else {
                    Modifier
                }
            ),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(FlippSpacing.GutterXs)
    ) {
        Column(modifier = Modifier.width(IntrinsicSize.Max)) {
            Text(
                text = "Flipp",
                style = FlippTheme.typography.headlineLg,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(modifier = Modifier.height(2.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .background(FlippTheme.colors.shadowPink, CircleShape)
            )
        }
        CandyComicSpark(
            modifier = Modifier.offset(y = (-8).dp)
        )
    }
}

/**
 * Dark rounded feature icon badge container (`45dp x 45dp`, `10dp` radius, `#0D0D0D` fill,
 * `1dp` `#1AFFFFFF` inner border, soft ambient/spot elevation shadow) displaying a `26dp x 26dp`
 * un-tinted PNG icon centered cleanly. When [isActivated] is true (card pressed or focused),
 * only the inner `26dp` image subtly scales to `1.05f` and rotates `+2f` degrees over `200ms`.
 */
@Composable
fun ToolIconBadge(
    @DrawableRes iconRes: Int,
    modifier: Modifier = Modifier,
    isActivated: Boolean = false,
    testTag: String? = null
) {
    val reducedMotion = rememberPrefersReducedMotion()
    val badgeShape = RoundedCornerShape(10.dp)
    var everActivated by remember { mutableStateOf(false) }
    if (isActivated) everActivated = true
    val activationProgress by if (everActivated) {
        animateFloatAsState(
            targetValue = if (isActivated && !reducedMotion) 1f else 0f,
            animationSpec = if (reducedMotion) {
                snap()
            } else {
                tween(durationMillis = 200, easing = FastOutSlowInEasing)
            },
            label = "toolBadgeActivation"
        )
    } else {
        remember { mutableFloatStateOf(0f) }
    }
    val iconScale = 1f + 0.05f * activationProgress
    val iconRotation = 2f * activationProgress

    Box(
        modifier = modifier
            .requiredSize(45.dp)
            .shadow(
                elevation = 4.dp,
                shape = badgeShape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.24f),
                spotColor = Color.Black.copy(alpha = 0.34f)
            )
            .background(ToolIconBadgeBg, badgeShape)
            .border(1.dp, ToolIconBadgeBorder, badgeShape)
            .then(if (!testTag.isNullOrEmpty()) Modifier.testTag(testTag) else Modifier)
            .padding(9.5.dp),
        contentAlignment = Alignment.Center
    ) {
        Image(
            painter = painterResource(id = iconRes),
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(26.dp)
                .graphicsLayer {
                    scaleX = iconScale
                    scaleY = iconScale
                    rotationZ = iconRotation
                }
        )
    }
}
