package com.krishinirnay.feature.privacy

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.agreeAndStart
import com.krishinirnay.core.designsystem.strings.consentChange
import com.krishinirnay.core.designsystem.strings.consentLines
import com.krishinirnay.core.designsystem.strings.consentTitle
import com.krishinirnay.core.designsystem.strings.optional
import com.krishinirnay.core.designsystem.strings.remindersTitle
import com.krishinirnay.core.designsystem.strings.remindersWhy
import com.krishinirnay.core.designsystem.strings.sharePestTitle
import com.krishinirnay.core.designsystem.strings.sharePestWhy
import com.krishinirnay.core.designsystem.strings.useLocationTitle
import com.krishinirnay.core.designsystem.strings.useLocationWhy
import com.krishinirnay.core.privacy.PrivacyChoices
import com.krishinirnay.feature.field.CardHead

/** Shown once, before anything is asked or saved: what is kept and why, with separate switches for the extras. */
@Composable
fun ConsentScreen(viewModel: PrivacyViewModel = hiltViewModel()) {
    val s = LocalAppStrings.current
    val language by viewModel.language.collectAsStateWithLifecycle()
    val choices = viewModel.choices.collectAsStateWithLifecycle().value ?: PrivacyChoices()
    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            KnButton(
                s.agreeAndStart, { viewModel.change { it.copy(agreedAtMillis = System.currentTimeMillis()) } },
                Modifier.fillMaxWidth().padding(16.dp), icon = Icons.Rounded.Check,
            )
        },
    ) { innerPadding ->
        Column(
            Modifier.fillMaxSize().padding(innerPadding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // Language first: consent only counts when it can be read.
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("en" to "English", "hi" to "हिन्दी", "mr" to "मराठी").forEach { (tag, name) ->
                    FilterChip(language == tag, { viewModel.setLanguage(tag) }, { Text(name) }, Modifier.heightIn(min = 48.dp))
                }
            }
            KnCard(Modifier.fillMaxWidth()) {
                CardHead(Icons.Rounded.Lock, s.consentTitle, (listOf(s.consentTitle) + s.consentLines + s.consentChange).joinToString(". "))
                Spacer(Modifier.size(8.dp))
                val icons = listOf(Icons.Rounded.PhoneAndroid, Icons.Rounded.CloudUpload, Icons.Rounded.Dns, Icons.Rounded.Lock)
                s.consentLines.forEachIndexed { i, line ->
                    Row(Modifier.padding(vertical = 6.dp)) {
                        Icon(icons[i], contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
                        Spacer(Modifier.size(12.dp))
                        Text(line, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }
            KnCard(Modifier.fillMaxWidth()) {
                Text(s.optional, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                OptIns(choices, viewModel::change)
            }
            Text(s.consentChange, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The separate switches; the same ones are in Settings. */
@Composable
fun OptIns(choices: PrivacyChoices, change: ((PrivacyChoices) -> PrivacyChoices) -> Unit) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    var notificationsOn by remember { mutableStateOf(NotificationManagerCompat.from(context).areNotificationsEnabled()) }
    val askNotifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notificationsOn = it }
    // A refusal leaves the switch on and the location empty: photos are then saved without a place, and say so.
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {}

    OptInRow(s.useLocationTitle, s.useLocationWhy, choices.useLocation) { on ->
        change { it.copy(useLocation = on) }
        if (on) askLocation.launch(arrayOf(Manifest.permission.ACCESS_COARSE_LOCATION, Manifest.permission.ACCESS_FINE_LOCATION))
    }
    OptInRow(s.sharePestTitle, s.sharePestWhy, choices.sharePestReports) { on -> change { it.copy(sharePestReports = on) } }
    // Before Android 13 notifications need no permission; afterwards only Android can switch them off again.
    if (Build.VERSION.SDK_INT >= 33 && !notificationsOn) {
        OptInRow(s.remindersTitle, s.remindersWhy, false) { askNotifications.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }
}

@Composable
private fun OptInRow(title: String, why: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(why, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.size(12.dp))
        Switch(checked, onCheckedChange = null)
    }
}
