package com.krishinirnay.core.designsystem.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/**
 * One series, one bar per month, all from zero. The whole column is the touch target; the caller shows the value of
 * the [picked] one in words, so no number has to be squeezed over a bar.
 */
@Composable
fun MonthBars(values: List<Float>, labels: List<String>, spoken: List<String>, picked: Int, onPick: (Int) -> Unit, modifier: Modifier = Modifier) {
    val top = values.maxOrNull()?.takeIf { it > 0f } ?: return
    val bar = MaterialTheme.colorScheme.primary
    Column(modifier) {
        Row(Modifier.fillMaxWidth()) {
            values.forEachIndexed { i, value ->
                Column(
                    Modifier.weight(1f).selectable(i == picked) { onPick(i) }.semantics { contentDescription = spoken[i] },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(Modifier.height(CHART_HEIGHT), contentAlignment = Alignment.BottomCenter) {
                        Box(
                            Modifier.width(22.dp).fillMaxHeight(value / top).heightIn(min = 2.dp)
                                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp))
                                .background(if (i == picked) bar else bar.copy(alpha = 0.6f)),
                        )
                    }
                    Box(Modifier.fillMaxWidth().height(1.dp).background(MaterialTheme.colorScheme.outlineVariant))
                    Text(
                        labels[i], Modifier.padding(top = 6.dp, bottom = 8.dp).clearAndSetSemantics { },
                        style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
                        fontWeight = if (i == picked) FontWeight.Bold else FontWeight.Normal,
                        color = if (i == picked) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

private val CHART_HEIGHT = 120.dp
