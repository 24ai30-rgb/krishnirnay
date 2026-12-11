package com.krishinirnay.feature.crophealth

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Help
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.designsystem.components.HeroCard
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnButtonStyle
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.components.StatusBadge
import com.krishinirnay.core.designsystem.strings.AppStrings
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.checkingPhoto
import com.krishinirnay.core.designsystem.strings.choosePhoto
import com.krishinirnay.core.designsystem.strings.confirmBeforeSpraying
import com.krishinirnay.core.designsystem.strings.demoNotSure
import com.krishinirnay.core.designsystem.strings.demoResults
import com.krishinirnay.core.designsystem.strings.demoSure
import com.krishinirnay.core.designsystem.strings.noCamera
import com.krishinirnay.core.designsystem.strings.photoUnreadable
import com.krishinirnay.core.designsystem.strings.scanFailed
import com.krishinirnay.core.designsystem.strings.sureText
import com.krishinirnay.core.designsystem.strings.takePhoto
import com.krishinirnay.core.designsystem.strings.tr
import com.krishinirnay.core.designsystem.theme.KrishiTheme
import com.krishinirnay.core.network.PhotoRejectedException
import com.krishinirnay.core.photo.rememberPhotoPicker
import com.krishinirnay.feature.field.CardHead
import com.krishinirnay.feature.gov.ExpertButtons
import kotlin.math.roundToInt

/** Title, the chosen photo, and the two big ways to add one. Shared by the leaf and the pest screen. */
@Composable
fun ScanPhotoCard(icon: ImageVector, title: String, hint: String, photo: Uri?, onPhoto: (Uri) -> Unit, blockedBecause: String? = null) {
    val s = LocalAppStrings.current
    val picker = rememberPhotoPicker(onPhoto)
    var cameraMissing by remember { mutableStateOf(false) }
    HeroCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(52.dp).background(Color.White.copy(alpha = 0.16f), CircleShape), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = KrishiTheme.colors.lime, modifier = Modifier.size(28.dp))
            }
            Spacer(Modifier.size(14.dp))
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, color = Color.White)
                Text(blockedBecause ?: hint, style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.9f))
            }
        }
        if (photo != null) {
            Spacer(Modifier.size(14.dp))
            AsyncImage(photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(16.dp)))
        }
        if (blockedBecause == null) {
            Spacer(Modifier.size(14.dp))
            KnButton(s.takePhoto, { cameraMissing = !picker.camera() }, Modifier.fillMaxWidth(), icon = Icons.Rounded.CameraAlt)
            Spacer(Modifier.size(8.dp))
            KnButton(s.choosePhoto, picker.gallery, Modifier.fillMaxWidth(), KnButtonStyle.Secondary, icon = Icons.Rounded.PhotoLibrary)
            if (cameraMissing) Text(s.noCamera, style = MaterialTheme.typography.bodyMedium, color = Color.White)
        }
    }
}

@Composable
fun ScanningCard() {
    KnCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 3.dp)
            Spacer(Modifier.size(14.dp))
            Text(LocalAppStrings.current.checkingPhoto, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** The answer: name, how sure, and always "confirm before you spray". [healthy] needs no expert. */
@Composable
fun ScanResultCard(icon: ImageVector, name: String, confidence: Float?, demo: Boolean, healthy: Boolean, nextStep: String) {
    val s = LocalAppStrings.current
    val sure = confidence?.let { s.sureText((it * 100).roundToInt()) }
    val lines = listOfNotNull(sure, nextStep, s.confirmBeforeSpraying.takeUnless { healthy })
    KnCard(Modifier.fillMaxWidth()) {
        CardHead(
            icon, name, (listOf(name) + lines).joinToString(". "),
            tint = if (healthy) KrishiTheme.colors.riskLow else KrishiTheme.colors.riskHigh,
            status = DataSourceStatus.MOCK.takeIf { demo },
        )
        Spacer(Modifier.size(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            lines.forEach { Text(it, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface) }
        }
        if (!healthy) {
            Spacer(Modifier.size(12.dp))
            ExpertButtons()
        }
    }
}

/** No name given: why, what it may be, and who can tell. */
@Composable
fun NotSureCard(refused: PhotoRejectedException, nameOf: AppStrings.(String) -> String, demo: Boolean = false) {
    val s = LocalAppStrings.current
    val possible = refused.possible.map { s.nameOf(it) }
    val text = refused.reason.text(s)
    KnCard(Modifier.fillMaxWidth()) {
        CardHead(
            Icons.AutoMirrored.Rounded.Help,
            if (refused.reason.askExpert) s.tr("Not sure", "पक्का नहीं है", "खात्री नाही") else s.tr("Take a new photo", "नई फोटो लें", "नवीन फोटो घ्या"),
            (listOf(text) + possible).joinToString(". "),
            tint = KrishiTheme.colors.accent,
            status = DataSourceStatus.MOCK.takeIf { demo },
        )
        Spacer(Modifier.size(8.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
        possible.forEach { Text("• $it", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface) }
        if (refused.reason.askExpert) {
            Spacer(Modifier.size(12.dp))
            ExpertButtons()
        }
    }
}

@Composable
fun ScanErrorCard(error: ScanError, technicalDetail: String?, onRetry: () -> Unit) {
    val s = LocalAppStrings.current
    var details by remember(technicalDetail) { mutableStateOf(false) }
    val text = if (error == ScanError.UNREADABLE) s.photoUnreadable else s.scanFailed
    KnCard(Modifier.fillMaxWidth()) {
        CardHead(Icons.Rounded.CloudOff, text, text, tint = MaterialTheme.colorScheme.error)
        if (error == ScanError.FAILED) KnButton(s.actionRetry, onRetry, Modifier.fillMaxWidth(), KnButtonStyle.Secondary, icon = Icons.Rounded.Refresh)
        if (technicalDetail != null) {
            KnButton(s.tr("Details", "विवरण", "तपशील"), { details = !details }, style = KnButtonStyle.Text)
            if (details) Text(technicalDetail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Mock Mode: both kinds of answer without a server. Their cards carry the Demo badge. */
@Composable
fun DemoAnswers(onDemo: (sure: Boolean) -> Unit) {
    val s = LocalAppStrings.current
    KnCard(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(s.demoResults, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            StatusBadge(DataSourceStatus.MOCK)
        }
        Spacer(Modifier.size(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            KnButton(s.demoSure, { onDemo(true) }, Modifier.weight(1f), KnButtonStyle.Secondary)
            KnButton(s.demoNotSure, { onDemo(false) }, Modifier.weight(1f), KnButtonStyle.Secondary)
        }
    }
}
