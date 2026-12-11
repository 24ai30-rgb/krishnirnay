package com.krishinirnay.core.designsystem.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The farmer set a clearly larger font on the phone: things that sit side by side then go below each other. */
val largeFont: Boolean
    @Composable @ReadOnlyComposable get() = LocalDensity.current.fontScale >= 1.3f

/** [items] in equal columns: [columns] per row, [largeColumns] per row with a large font. */
@Composable
fun EqualGrid(
    items: List<@Composable (Modifier) -> Unit>,
    columns: Int,
    modifier: Modifier = Modifier,
    largeColumns: Int = 2,
    gap: Dp = 10.dp,
) {
    val perRow = if (largeFont) largeColumns else columns
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(gap)) {
        items.chunked(perRow).forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                row.forEach { it(Modifier.weight(1f)) }
                repeat(perRow - row.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}
