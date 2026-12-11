package com.krishinirnay.core.designsystem.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button as M3Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.krishinirnay.core.designsystem.motion.pressScale

/**
 * One consistent button family for the whole app — every screen previously
 * reached for raw M3 `Button`/`TextButton` independently, which is why
 * button height/shape drifted screen to screen. [Primary] for the one main
 * action on a screen, [Secondary] for a supporting action that still needs
 * real visual weight (retry, view more), [Text] for the lowest-emphasis
 * action (e.g. "Skip").
 *
 * At least 52dp high on Primary/Secondary (taller when a large phone font wraps the text) — a real touch target, not just
 * "big enough" — matches this app's large-touch-target accessibility
 * principle (see Type.kt's bodyLarge floor). Press feedback comes from
 * Material's own state-layer/ripple — never re-implemented here.
 */
/** [OnHero] is [Secondary] for the dark green HeroCard, where the normal green outline can't be seen. */
enum class KnButtonStyle { Primary, Secondary, OnHero, Text }

@Composable
fun KnButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: KnButtonStyle = KnButtonStyle.Primary,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
) {
    val source = remember { MutableInteractionSource() }
    val pressModifier = modifier.pressScale(source)
    val outlineColor = if (style == KnButtonStyle.OnHero) Color.White else MaterialTheme.colorScheme.primary
    val content: @Composable () -> Unit = {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.height(18.dp),
                strokeWidth = 2.dp,
                color = if (style == KnButtonStyle.Primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
            )
        } else {
            icon?.let {
                Icon(it, contentDescription = null, modifier = Modifier.height(18.dp))
                Spacer(Modifier.width(8.dp))
            }
            Text(text, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
        }
    }

    when (style) {
        KnButtonStyle.Primary -> M3Button(
            onClick = onClick,
            enabled = enabled && !loading,
            modifier = pressModifier.heightIn(min = 52.dp),
            interactionSource = source,
            shape = RoundedCornerShape(50),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        ) { content() }

        KnButtonStyle.Secondary, KnButtonStyle.OnHero -> OutlinedButton(
            onClick = onClick,
            enabled = enabled && !loading,
            modifier = pressModifier.heightIn(min = 52.dp),
            interactionSource = source,
            shape = RoundedCornerShape(50),
            border = BorderStroke(1.5.dp, outlineColor),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = outlineColor),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        ) { content() }

        KnButtonStyle.Text -> TextButton(
            onClick = onClick,
            enabled = enabled && !loading,
            modifier = pressModifier,
            interactionSource = source,
            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.primary),
        ) { content() }
    }
}
