package com.krishinirnay.core.designsystem.components

import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.krishinirnay.core.designsystem.strings.LocalAppStrings

/** Reads a text aloud in the farmer's language. Provided once for the whole app by `AppStringsProvider`. */
val LocalSpeaker = staticCompositionLocalOf<(String) -> Unit> { {} }

/** The speaker every decision card carries, so nothing important has to be read. */
@Composable
fun SpeakButton(text: String, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.primary) {
    val speak = LocalSpeaker.current
    IconButton(onClick = { speak(text) }, modifier = modifier.size(48.dp)) {
        Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = LocalAppStrings.current.dashboardListen, tint = tint)
    }
}
