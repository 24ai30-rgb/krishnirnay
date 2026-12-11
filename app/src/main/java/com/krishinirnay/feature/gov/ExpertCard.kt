package com.krishinirnay.feature.gov

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Call
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnButtonStyle
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.tr
import com.krishinirnay.core.gov.FARMER_HELPLINE
import com.krishinirnay.core.gov.GovService

/** "Ask an expert": the free helpline and the government's own pest app. Shown wherever the app itself is not sure. */
@Composable
fun ExpertButtons(modifier: Modifier = Modifier) {
    val s = LocalAppStrings.current
    val context = LocalContext.current
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        KnButton(
            s.tr("Ask an expert: call $FARMER_HELPLINE", "विशेषज्ञ से पूछें: $FARMER_HELPLINE पर कॉल करें", "तज्ज्ञांना विचारा: $FARMER_HELPLINE वर कॉल करा"),
            { GovService.HELPLINE.open(context) }, Modifier.fillMaxWidth(), icon = Icons.Rounded.Call,
        )
        KnButton(
            s.tr("Check in the NPSS app", "NPSS ऐप में जाँचें", "NPSS अ‍ॅपमध्ये तपासा"),
            { GovService.NPSS.open(context) }, Modifier.fillMaxWidth(), KnButtonStyle.Secondary, icon = Icons.AutoMirrored.Rounded.OpenInNew,
        )
    }
}
