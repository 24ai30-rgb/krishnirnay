package com.krishinirnay.feature.dashboard

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Agriculture
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CurrencyRupee
import androidx.compose.material.icons.rounded.Error
import androidx.compose.material.icons.rounded.Grass
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Spa
import androidx.compose.material.icons.rounded.Thermostat
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.krishinirnay.core.common.toRelativeLabel
import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.FeedbackAction
import com.krishinirnay.core.data.model.FeedbackResult
import com.krishinirnay.core.data.model.MarketMatchLevel
import com.krishinirnay.core.data.model.MarketTrend
import com.krishinirnay.core.data.model.RiskLevel
import com.krishinirnay.core.data.model.matchLevel
import com.krishinirnay.core.decision.RecommendationOutcome
import com.krishinirnay.core.designsystem.components.EqualGrid
import com.krishinirnay.core.designsystem.components.GaugeFormat
import com.krishinirnay.core.designsystem.components.HeroCard
import com.krishinirnay.core.designsystem.components.KnButton
import com.krishinirnay.core.designsystem.components.KnButtonStyle
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.components.KnTopBar
import com.krishinirnay.core.designsystem.components.LocalSpeaker
import com.krishinirnay.core.designsystem.components.QuickActionTile
import com.krishinirnay.core.designsystem.components.RingGauge
import com.krishinirnay.core.designsystem.components.RiskBadge
import com.krishinirnay.core.designsystem.components.RiskBadgeSize
import com.krishinirnay.core.designsystem.components.SectionHeader
import com.krishinirnay.core.designsystem.components.StatusBadge
import com.krishinirnay.core.designsystem.components.largeFont
import com.krishinirnay.core.designsystem.motion.enterStagger
import com.krishinirnay.core.designsystem.motion.pressClickable
import com.krishinirnay.core.designsystem.motion.pulse
import com.krishinirnay.core.designsystem.strings.AppStrings
import com.krishinirnay.core.designsystem.strings.LocalAppStrings
import com.krishinirnay.core.designsystem.strings.acresText
import com.krishinirnay.core.designsystem.strings.cropName
import com.krishinirnay.core.designsystem.strings.diseaseName
import com.krishinirnay.core.designsystem.strings.helplineTitle
import com.krishinirnay.core.designsystem.strings.marketSummary
import com.krishinirnay.core.designsystem.strings.nameFor
import com.krishinirnay.core.designsystem.strings.pestName
import com.krishinirnay.core.designsystem.strings.textFor
import com.krishinirnay.core.designsystem.theme.KrishiTheme
import com.krishinirnay.core.explain.DecisionExplainer
import com.krishinirnay.feature.feedback.FeedbackViewModel
import com.krishinirnay.feature.field.CardHead
import com.krishinirnay.feature.field.FieldCareCards
import com.krishinirnay.feature.followup.FollowUpCard
import com.krishinirnay.feature.howitworks.HowItWorksDialog
import com.krishinirnay.feature.pump.PumpCard
import com.krishinirnay.feature.savings.SavingsCard
import com.krishinirnay.feature.server.ServerBanner
import com.krishinirnay.navigation.Destination
import kotlin.math.roundToInt

@Composable
fun DashboardScreen(
    onNavigateToInsights: () -> Unit,
    onNavigateToChatbot: () -> Unit,
    onNavigateToOfflineMode: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToAlerts: () -> Unit,
    onNavigateToAdvisory: () -> Unit,
    onNavigateToWeather: () -> Unit,
    onNavigateToMonitoring: () -> Unit,
    onNavigateToSchemes: () -> Unit,
    onNavigateToIvrDemo: () -> Unit,
    /** Any drill-down screen; new cards use this instead of one more parameter each. */
    onOpen: (Destination) -> Unit,
    onNavigateToCropHealth: () -> Unit,
    onNavigateToPestDetection: () -> Unit,
    onNavigateToFarmSetup: () -> Unit,
    onNavigateToCalibration: () -> Unit,
    onViewMoreMarkets: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: DashboardViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val strings = LocalAppStrings.current
    var showHowItWorks by remember { mutableStateOf(false) }

    if (showHowItWorks) {
        HowItWorksDialog {
            showHowItWorks = false
        }
    }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            KnTopBar(
                // The rich, personalized greeting (name + avatar + location)
                // now lives in HomeGreetingHeader below — this stays a short,
                // fixed section title so it never wraps/overlaps the action
                // icons the way the full "Namaste, Farmer!" string could.
                title = strings.navHome,
                isOnline = uiState.isDeviceOnline,
                onSyncChipClick = onNavigateToOfflineMode,
                onHelpClick = { showHowItWorks = true },
                onSettingsClick = onNavigateToSettings,
                onAlertsClick = onNavigateToAlerts,
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onNavigateToChatbot,
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = strings.contentDescOpenChatbot,
                )
            }
        },
    ) { innerPadding ->

        DashboardContent(
            uiState = uiState,
            strings = strings,
            onViewFullAnalysis = onNavigateToInsights,
            onNavigateToAdvisory = onNavigateToAdvisory,
            onNavigateToWeather = onNavigateToWeather,
            onNavigateToMonitoring = onNavigateToMonitoring,
            onNavigateToSchemes = onNavigateToSchemes,
            onNavigateToIvrDemo = onNavigateToIvrDemo,
            onOpen = onOpen,
            onNavigateToCropHealth = onNavigateToCropHealth,
            onNavigateToPestDetection = onNavigateToPestDetection,
            onRetryWeather = viewModel::retryWeather,
            onRetryMarket = viewModel::retryMarket,
            onNavigateToFarmSetup = onNavigateToFarmSetup,
            onViewMoreMarkets = onViewMoreMarkets,
            onNavigateToChatbot = onNavigateToChatbot,
            onNavigateToCalibration = onNavigateToCalibration,
            modifier = Modifier.padding(innerPadding),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DashboardContent(
    uiState: DashboardUiState,
    strings: AppStrings,
    onViewFullAnalysis: () -> Unit,
    onNavigateToAdvisory: () -> Unit,
    onNavigateToWeather: () -> Unit,
    onNavigateToMonitoring: () -> Unit,
    onNavigateToSchemes: () -> Unit,
    onNavigateToIvrDemo: () -> Unit,
    /** Any drill-down screen; new cards use this instead of one more parameter each. */
    onOpen: (Destination) -> Unit,
    onNavigateToCropHealth: () -> Unit,
    onNavigateToPestDetection: () -> Unit,
    onRetryWeather: () -> Unit,
    onRetryMarket: () -> Unit,
    onNavigateToFarmSetup: () -> Unit,
    onViewMoreMarkets: () -> Unit,
    onNavigateToChatbot: () -> Unit,
    onNavigateToCalibration: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // One gesture refreshes both provider-backed cards.
    val isRefreshing = uiState.weather?.status == DataSourceStatus.LOADING ||
        uiState.market?.status == DataSourceStatus.LOADING
    // Hoisted so the hero's "Mark done" jumps the feedback card straight to "What happened?".
    var feedbackAction by remember { mutableStateOf<FeedbackAction?>(null) }
    var feedbackSubmitted by remember { mutableStateOf(false) }

    PullToRefreshBox(
        isRefreshing = isRefreshing,
        onRefresh = { onRetryWeather(); onRetryMarket() },
        modifier = modifier.fillMaxSize(),
    ) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 16.dp, top = 4.dp, end = 16.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            item(key = "greeting") {
                HomeGreetingHeader(uiState, strings, Modifier.enterStagger(0))
            }

            item(key = "server") { ServerBanner() }

            item(key = "hero") {
                DecisionHero(
                    uiState = uiState,
                    strings = strings,
                    markedDone = feedbackAction == FeedbackAction.YES || feedbackSubmitted,
                    onMarkDone = { if (!feedbackSubmitted) feedbackAction = FeedbackAction.YES },
                    onOpenInsights = onViewFullAnalysis,
                    modifier = Modifier.enterStagger(1),
                )
            }

            item(key = "pump") { PumpCard(onOpen = { onOpen(Destination.Pump) }) }

            item(key = "savings") { SavingsCard(onNavigateToFarmSetup, onOpenInsights = onViewFullAnalysis) }

            item(key = "care") {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    FollowUpCard()
                    FieldCareCards(onOpenFarmSetup = onNavigateToFarmSetup, onOpenCalibration = onNavigateToCalibration)
                }
            }

            if (uiState.decision != null) {
                item(key = "feedback") {
                    KnCard(modifier = Modifier.fillMaxWidth().enterStagger(2)) {
                        FeedbackWidget(
                            strings = strings,
                            action = feedbackAction,
                            onAction = { feedbackAction = it },
                            submitted = feedbackSubmitted,
                            onSubmitted = { feedbackSubmitted = true },
                        )
                    }
                }
            }

            item(key = "gauges") {
                SensorGaugesCard(uiState, strings, onNavigateToMonitoring, Modifier.enterStagger(3))
            }

            item(key = "qa") {
                Column(modifier = Modifier.enterStagger(4), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(strings.dashboardQuickAccess)
                    val c = KrishiTheme.colors
                    EqualGrid(
                        listOf(
                            { QuickActionTile(Icons.Rounded.CameraAlt, strings.dashboardQaDisease, onNavigateToCropHealth, it) },
                            { QuickActionTile(Icons.Rounded.BugReport, strings.dashboardQaPests, onNavigateToPestDetection, it, tint = c.riskHigh) },
                            { QuickActionTile(Icons.Rounded.Cloud, strings.navWeather, onNavigateToWeather, it, tint = c.info) },
                            { QuickActionTile(Icons.Rounded.AccountBalance, strings.dashboardQaSchemes, onNavigateToSchemes, it, tint = c.accent) },
                            { QuickActionTile(Icons.Rounded.CurrencyRupee, strings.dashboardQaMarket, onViewMoreMarkets, it, tint = c.accent) },
                            { QuickActionTile(Icons.Rounded.Spa, strings.dashboardQaAdvisory, onNavigateToAdvisory, it) },
                            { QuickActionTile(Icons.Rounded.AutoAwesome, strings.dashboardQaAssistant, onNavigateToChatbot, it, tint = c.secondary) },
                            { QuickActionTile(Icons.Rounded.Agriculture, strings.dashboardQaFarmSetup, onNavigateToFarmSetup, it, tint = c.riskUnknown) },
                        ),
                        columns = 4,
                    )
                    KnCard(modifier = Modifier.fillMaxWidth(), onClick = onNavigateToIvrDemo) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Call, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.size(12.dp))
                            Text(strings.helplineTitle, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            item(key = "subrisks") {
                val c = KrishiTheme.colors
                EqualGrid(
                    listOf(
                        { SubRiskCard(Icons.Rounded.WaterDrop, c.info, c.infoContainer, strings.dashboardWaterStress, uiState.waterStressRisk, it) },
                        { SubRiskCard(Icons.Rounded.Thermostat, c.accent, c.accentContainer, strings.dashboardHeat, uiState.heatRisk, it) },
                        { SubRiskCard(Icons.Rounded.Grass, MaterialTheme.colorScheme.primary, MaterialTheme.colorScheme.primaryContainer, strings.dashboardCropHealth, uiState.cropHealthRisk, it) },
                    ),
                    columns = 3, modifier = Modifier.enterStagger(5), largeColumns = 1, gap = 12.dp,
                )
            }

            uiState.weather?.let { weather ->
                item(key = "weather") {
                    Box(Modifier.enterStagger(6)) { WeatherDetailCard(weather, uiState, strings, onNavigateToWeather, onRetryWeather) }
                }
            }

            uiState.market?.let { market ->
                item(key = "market") {
                    Box(Modifier.enterStagger(7)) { MarketDetailCard(market, uiState, strings, onRetryMarket, onNavigateToFarmSetup, onViewMoreMarkets) }
                }
            }

            uiState.decision?.fertilizerRecommendation?.let { fertilizer ->
                item(key = "fertilizer") {
                    KnCard(modifier = Modifier.fillMaxWidth().enterStagger(8)) {
                        CardHead(Icons.Rounded.Grass, strings.dashboardFertilizerLabel, strings.textFor(fertilizer))
                        Text(strings.textFor(fertilizer), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                    }
                }
            }

            if (uiState.diseaseResult != null || uiState.pestResult != null) {
                item(key = "scan") {
                    KnCard(modifier = Modifier.fillMaxWidth()) {
                        Text(strings.dashboardLatestScan, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.size(6.dp))
                        uiState.diseaseResult?.let { disease ->
                            Text("${strings.diseaseName(disease.displayName)} · ${(disease.confidence * 100).toInt()}%", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
                        }
                        uiState.pestResult?.let { pest ->
                            Text(
                                text = if (pest.detected) "${pest.label?.let { strings.pestName(it) } ?: strings.dashboardQaPests} · ${(pest.confidence * 100).toInt()}%" else "${strings.dashboardQaPests}: —",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }

            item(key = "device") {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier.size(8.dp).pulse(uiState.isDeviceOnline).clip(CircleShape)
                            .background(if (uiState.isDeviceOnline) KrishiTheme.colors.riskLow else KrishiTheme.colors.riskUnknown),
                    )
                    Spacer(Modifier.size(8.dp))
                    Text(
                        text = if (uiState.isDeviceOnline) strings.dashboardDeviceOnline else strings.dashboardDeviceOffline,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.weight(1f))
                    Text(
                        text = String.format(strings.dashboardSyncedTemplate, uiState.lastSyncedAt.toRelativeLabel(strings)),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

// =================================================================
// DECISION HERO — today's one answer, on the brand gradient
// =================================================================

@Composable
private fun DecisionHero(
    uiState: DashboardUiState,
    strings: AppStrings,
    markedDone: Boolean,
    onMarkDone: () -> Unit,
    onOpenInsights: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = KrishiTheme.colors
    // Made on the phone from the engine's own reasons: full text and voice even in airplane mode.
    val explanation = uiState.decision?.let { DecisionExplainer.explain(it, strings) } ?: listOf(strings.dashboardGatheringReading)
    val decision = explanation.first()
    val reasons = explanation.drop(1)
    val speak = LocalSpeaker.current
    val crop = strings.cropName(uiState.profile?.primaryCrop)
    HeroCard(modifier = modifier.pressClickable(onClick = onOpenInsights)) {
        Text(
            text = listOfNotNull(strings.dashboardTodaysDecision, crop).joinToString(" · ").uppercase(),
            style = MaterialTheme.typography.labelMedium,
            color = Color.White.copy(alpha = 0.85f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.size(6.dp))
        // Short decisions get the big display size; full-sentence ones step down so they never take 4+ lines.
        Text(
            text = decision,
            style = if (decision.length <= 32) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        // "Not enough information" and "no action needed" must not stand next to each other.
        uiState.decision?.takeIf { it.recommendation != RecommendationOutcome.NotEnoughData }?.let {
            Spacer(Modifier.size(4.dp))
            Text(strings.textFor(it.timing), style = MaterialTheme.typography.bodyMedium, color = Color.White.copy(alpha = 0.9f))
        }
        Spacer(Modifier.size(10.dp))
        Row(
            modifier = Modifier.pulse(uiState.overallRisk == RiskLevel.HIGH).clip(RoundedCornerShape(50)).background(c.lime)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = when (uiState.overallRisk) {
                    RiskLevel.HIGH -> Icons.Rounded.Error
                    RiskLevel.MEDIUM -> Icons.Rounded.Warning
                    RiskLevel.LOW -> Icons.Rounded.CheckCircle
                    RiskLevel.UNKNOWN -> Icons.Rounded.HelpOutline
                },
                contentDescription = null,
                tint = c.onLime,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.size(4.dp))
            Text(
                text = "${strings.dashboardOverallRisk}: ${strings.nameFor(uiState.overallRisk)}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = c.onLime,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (reasons.isNotEmpty()) {
            Spacer(Modifier.size(10.dp))
            reasons.forEach { reason ->
                Text(reason, style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.95f))
            }
        }
        if (uiState.decision != null) {
            Spacer(Modifier.size(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                HeroPillButton(
                    icon = if (markedDone) Icons.Rounded.CheckCircle else Icons.Rounded.Check,
                    label = if (markedDone) strings.feedbackYes else strings.dashboardMarkDone,
                    container = c.lime,
                    content = c.onLime,
                    onClick = onMarkDone,
                    modifier = Modifier.weight(1f),
                )
                HeroPillButton(
                    icon = Icons.Rounded.VolumeUp,
                    label = strings.dashboardListen,
                    container = Color.White.copy(alpha = 0.16f),
                    content = Color.White,
                    onClick = { speak(explanation.joinToString(" ")) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun HeroPillButton(icon: ImageVector, label: String, container: Color, content: Color, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.clip(RoundedCornerShape(50)).background(container).pressClickable(onClick = onClick)
            .padding(vertical = 11.dp, horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = content, modifier = Modifier.size(18.dp))
        Spacer(Modifier.size(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold, color = content, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

// =================================================================
// SENSOR GAUGES — three rings that sweep in; "—" when there's no reading
// =================================================================

@Composable
private fun SensorGaugesCard(uiState: DashboardUiState, strings: AppStrings, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val soil = uiState.soilMoisturePct
    val temp = uiState.temperatureC
    val humidity = uiState.humidityPct
    KnCard(modifier = modifier.fillMaxWidth(), onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Text(strings.dashboardLiveSensors, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.size(8.dp))
            Spacer(Modifier.weight(1f))
            if (!largeFont) StatusBadge(uiState.dataSourceStatus)
        }
        if (largeFont) StatusBadge(uiState.dataSourceStatus)
        Spacer(Modifier.size(14.dp))
        EqualGrid(
            listOf(
                { RingGauge(GaugeFormat.fraction(soil, 100f), GaugeFormat.percent(soil), strings.soilMoisture, riskColor(uiState.waterStressRisk), it) },
                { RingGauge(GaugeFormat.fraction(temp, 50f), temp?.let { t -> "${t.roundToInt()}°" } ?: "—", strings.temperature, riskColor(uiState.heatRisk), it) },
                { RingGauge(GaugeFormat.fraction(humidity, 100f), GaugeFormat.percent(humidity), strings.humidity, MaterialTheme.colorScheme.primary, it) },
            ),
            columns = 3,
        )
    }
}

@Composable
private fun riskColor(level: RiskLevel): Color = when (level) {
    RiskLevel.LOW -> KrishiTheme.colors.riskLow
    RiskLevel.MEDIUM -> KrishiTheme.colors.riskMedium
    RiskLevel.HIGH -> KrishiTheme.colors.riskHigh
    RiskLevel.UNKNOWN -> MaterialTheme.colorScheme.primary
}

// =================================================================
// WEATHER DETAIL CARD
// =================================================================

@Composable
private fun WeatherDetailCard(
    weather: com.krishinirnay.core.data.model.WeatherState,
    uiState: DashboardUiState,
    strings: AppStrings,
    onNavigateToWeather: () -> Unit,
    onRetryWeather: () -> Unit,
) {
    KnCard(modifier = Modifier.fillMaxWidth().clickable(onClick = onNavigateToWeather)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Cloud, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text(strings.weatherTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
            if (weather.status == DataSourceStatus.LIVE || weather.status == DataSourceStatus.CACHED) {
                StatusBadge(status = weather.status)
            }
        }
        Spacer(Modifier.size(8.dp))
        when (weather.status) {
            DataSourceStatus.LOADING -> Text(strings.weatherLoading, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            DataSourceStatus.UNAVAILABLE -> {
                val hasLocation = uiState.profile?.farmLocation?.isUsable() == true
                Text(
                    text = if (hasLocation) strings.weatherFetchFailed else strings.weatherNoLocation,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (hasLocation) {
                    Spacer(Modifier.size(8.dp))
                    KnButton(strings.actionRetry, onRetryWeather, style = KnButtonStyle.Secondary)
                }
            }
            else -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("${weather.currentTempC}°C", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.size(8.dp))
                    Text(conditionLabel(weather.condition, strings), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.size(4.dp))
                val statParts = buildList {
                    weather.feelsLikeC?.let { add("${strings.weatherFeelsLike} ${it}°C") }
                    add("${strings.humidity} ${weather.humidityPct}%")
                    add("${strings.weatherWind} ${weather.windKph} km/h")
                    add("${strings.weatherRainChance} ${weather.rainChancePct}%")
                    weather.uvIndex?.let { add("${strings.weatherUvIndex} ${it.toInt()}") }
                }
                Text(statParts.joinToString("  •  "), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

// =================================================================
// MARKET DETAIL CARD
// =================================================================

@Composable
private fun MarketDetailCard(
    market: com.krishinirnay.core.data.model.MarketState,
    uiState: DashboardUiState,
    strings: AppStrings,
    onRetryMarket: () -> Unit,
    onNavigateToFarmSetup: () -> Unit,
    onViewMoreMarkets: () -> Unit,
) {
    KnCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.CurrencyRupee, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
            Spacer(Modifier.size(8.dp))
            Text(strings.marketTitle, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurface)
        }
        Spacer(Modifier.size(8.dp))
        when {
            market.status == DataSourceStatus.LOADING -> Text(strings.marketLoading, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            market.status == DataSourceStatus.NO_DATA -> {
                Text(strings.marketNoDataToday, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.size(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KnButton(strings.actionRetry, onRetryMarket, style = KnButtonStyle.Secondary, modifier = Modifier.weight(1f))
                    KnButton(strings.marketChangeCropOrLocation, onNavigateToFarmSetup, style = KnButtonStyle.Text)
                }
            }
            market.status == DataSourceStatus.UNAVAILABLE || market.currentPricePerQuintal == null -> {
                Text(strings.marketFetchFailed, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.size(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    KnButton(strings.actionRetry, onRetryMarket, style = KnButtonStyle.Secondary, modifier = Modifier.weight(1f))
                    KnButton(strings.marketChangeCropOrLocation, onNavigateToFarmSetup, style = KnButtonStyle.Text)
                }
            }
            else -> {
                Text(strings.marketLatestAvailable, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    text = "${market.crop}: ₹${market.currentPricePerQuintal.toInt()} / quintal" + (market.market?.let { " ($it)" } ?: ""),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                market.location?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                listOfNotNull(market.variety, market.grade).takeIf { it.isNotEmpty() }?.let { details ->
                    Text(details.joinToString(" · "), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    market.minPricePerQuintal?.let { Text("${strings.marketMinLabel} ₹${it.toInt()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    market.maxPricePerQuintal?.let { Text("${strings.marketMaxLabel} ₹${it.toInt()}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    marketTrendLabel(market.trend, strings)?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                market.arrivalDate?.let { Text("${strings.marketDateLabel}: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                Spacer(Modifier.size(6.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    StatusBadge(status = market.status)
                    val farmerDistrict = uiState.profile?.farmLocation?.district.orEmpty()
                    when (market.matchLevel(farmerDistrict)) {
                        MarketMatchLevel.SAME_DISTRICT -> Text(strings.marketSameDistrict, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        MarketMatchLevel.SAME_STATE -> Text(strings.marketSameState, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        MarketMatchLevel.UNKNOWN -> Unit
                    }
                }
                if (market.markets.isNotEmpty()) {
                    Spacer(Modifier.size(8.dp))
                    strings.marketSummary(market).forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface) }
                    KnButton(strings.marketViewMoreMarkets, onViewMoreMarkets, style = KnButtonStyle.Text)
                }
            }
        }
    }
}

// =================================================================
// SUB RISK CARD
// =================================================================

@Composable
private fun SubRiskCard(icon: ImageVector, iconColor: Color, iconBg: Color, label: String, risk: RiskLevel, modifier: Modifier = Modifier) {
    KnCard(modifier = modifier, contentPadding = PaddingValues(12.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
            Box(modifier = Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(iconBg), contentAlignment = Alignment.Center) {
                Icon(icon, contentDescription = null, tint = iconColor, modifier = Modifier.size(18.dp))
            }
            Spacer(Modifier.size(8.dp))
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
            Spacer(Modifier.size(6.dp))
            RiskBadge(level = risk, size = RiskBadgeSize.Compact)
        }
    }
}

// =================================================================
// GREETING HEADER
// =================================================================

/**
 * Time-of-day greeting + real saved name/location + an avatar initial +
 * an honest live/last-available status. The greeting bucket comes from the
 * device clock — real, not fabricated — never from a guessed farm condition.
 */
@Composable
private fun HomeGreetingHeader(uiState: DashboardUiState, strings: AppStrings, modifier: Modifier = Modifier) {
    val profile = uiState.profile
    val name = profile?.name?.trim()?.substringBefore(" ")?.takeIf { it.isNotBlank() }
    val greeting = name?.let { String.format(greetingTemplateFor(strings), it) } ?: strings.dashboardGreeting
    val location = profile?.farmLocation?.let { loc ->
        listOf(loc.district, loc.state).filter { it.isNotBlank() }.joinToString(", ")
    }?.takeIf { it.isNotBlank() } ?: profile?.location
    val initial = (profile?.name?.trim()?.firstOrNull() ?: 'K').uppercaseChar()

    Row(verticalAlignment = Alignment.CenterVertically, modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.weight(1f)) {
            Text(greeting, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onBackground)
            if (!location.isNullOrBlank()) {
                Spacer(Modifier.size(2.dp))
                Text(location, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.size(8.dp))
            val isAnythingLive = uiState.weather?.status == DataSourceStatus.LIVE || uiState.market?.status == DataSourceStatus.LIVE
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(if (isAnythingLive) KrishiTheme.colors.riskLow else KrishiTheme.colors.riskUnknown))
                Text(
                    text = if (isAnythingLive) strings.dashboardLiveToday else strings.dashboardShowingLastAvailable,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (profile != null && profile.primaryCrop != null) {
                Spacer(Modifier.size(6.dp))
                Text(
                    text = listOfNotNull(strings.cropName(profile.primaryCrop), strings.acresText(formatAcres(profile.farmSizeAcres)), strings.nameFor(profile.irrigationMethod)).joinToString(" • "),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Box(
            modifier = Modifier.size(48.dp).clip(CircleShape).background(Brush.linearGradient(listOf(KrishiTheme.colors.heroStart, KrishiTheme.colors.heroEnd))),
            contentAlignment = Alignment.Center,
        ) {
            Text(initial.toString(), style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = KrishiTheme.colors.lime)
        }
    }
}

private fun conditionLabel(condition: com.krishinirnay.core.data.model.WeatherCondition, strings: AppStrings): String =
    when (condition) {
        com.krishinirnay.core.data.model.WeatherCondition.SUNNY -> strings.weatherConditionSunny
        com.krishinirnay.core.data.model.WeatherCondition.PARTLY_CLOUDY -> strings.weatherConditionPartlyCloudy
        com.krishinirnay.core.data.model.WeatherCondition.CLOUDY -> strings.weatherConditionCloudy
        com.krishinirnay.core.data.model.WeatherCondition.RAIN -> strings.weatherConditionRain
        com.krishinirnay.core.data.model.WeatherCondition.STORM -> strings.weatherConditionStorm
    }

private fun greetingTemplateFor(strings: AppStrings): String {
    val hour = java.time.LocalTime.now().hour
    return when {
        hour < 12 -> strings.dashboardGreetingMorning
        hour < 17 -> strings.dashboardGreetingAfternoon
        else -> strings.dashboardGreetingEvening
    }
}

/** Drops a trailing ".0" for whole-number acreage (e.g. 2f -> "2" not "2.0") — same convention as ProfileScreen. */
private fun formatAcres(acres: Float): String =
    if (acres == acres.toInt().toFloat()) acres.toInt().toString() else acres.toString()

/**
 * "Did you follow this recommendation?" -> "What happened?" -> stored via
 * FeedbackRepository (see FeedbackViewModel) — never alters DecisionEngine's
 * rules. Result options are deliberately simplified to 4 farmer-friendly
 * buckets (kept simple per the farmer-first UI principle) while still
 * recording a real FeedbackResult value, never a fabricated one.
 */
@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
private fun FeedbackWidget(
    strings: AppStrings,
    action: FeedbackAction?,
    onAction: (FeedbackAction) -> Unit,
    submitted: Boolean,
    onSubmitted: () -> Unit,
    viewModel: FeedbackViewModel = hiltViewModel(),
) {
    if (submitted) {
        Text(strings.feedbackThanks, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        return
    }
    Text(
        text = if (action == null) strings.feedbackDidYouFollow else strings.feedbackWhatHappened,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.size(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (action == null) {
            FeedbackChip(strings.feedbackYes) { onAction(FeedbackAction.YES) }
            FeedbackChip(strings.feedbackNo) { onAction(FeedbackAction.NO) }
            FeedbackChip(strings.feedbackPartially) { onAction(FeedbackAction.PARTIALLY) }
        } else {
            FeedbackChip(strings.feedbackResultImproved) { viewModel.submit(action, FeedbackResult.CROP_IMPROVED); onSubmitted() }
            FeedbackChip(strings.feedbackResultNoChange) { viewModel.submit(action, FeedbackResult.NO_CHANGE); onSubmitted() }
            FeedbackChip(strings.feedbackResultWorse) { viewModel.submit(action, FeedbackResult.CROP_WORSE); onSubmitted() }
            FeedbackChip(strings.feedbackResultOther) { viewModel.submit(action, FeedbackResult.OTHER); onSubmitted() }
        }
    }
}

@Composable
private fun FeedbackChip(label: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .border(1.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(50))
            .pressClickable(onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

/** Null for UNKNOWN — a trend the provider couldn't determine is left unshown, never guessed. */
private fun marketTrendLabel(trend: MarketTrend, strings: AppStrings): String? = when (trend) {
    MarketTrend.RISING -> strings.marketTrendRising
    MarketTrend.FALLING -> strings.marketTrendFalling
    MarketTrend.STABLE -> strings.marketTrendStable
    MarketTrend.UNKNOWN -> null
}
