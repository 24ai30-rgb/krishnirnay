package com.krishinirnay.feature.ivr

import android.content.Context
import android.speech.tts.TextToSpeech
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.krishinirnay.core.designsystem.components.DrillDownTopBar
import com.krishinirnay.core.designsystem.components.KnCard
import com.krishinirnay.core.designsystem.theme.KrishiTheme
import java.util.Locale

private enum class IvrStep { WELCOME, LANGUAGE, MENU, ADVISORY }

private enum class IvrLang(val label: String, val tag: String) {
    HI("हिन्दी (Hindi)", "hi-IN"),
    MR("मराठी (Marathi)", "mr-IN"),
    EN("English", "en-IN"),
}

private data class IvrOption(val title: String, val advisory: String)

private const val WELCOME_TEXT = "Welcome to KrishiNirnay Farmer Voice Helpline."
private const val LANGUAGE_PROMPT = "Please select your language. Hindi, Marathi, or English."

// Sample demo text only — NOT live weather or mandi data.
private fun optionsFor(lang: IvrLang): List<IvrOption> = when (lang) {
    IvrLang.EN -> listOf(
        IvrOption("Press 1 — Weather Advisory", "Demo advisory. Check the sky before irrigating. If rain is expected, delay watering to save water and electricity."),
        IvrOption("Press 2 — Mandi Prices", "Demo advisory. Prices change daily and differ between mandis. Compare two or three nearby mandis before deciding where to sell. This is not a live price."),
        IvrOption("Press 3 — Crop Disease Help", "Demo advisory. If leaves show spots or yellowing, remove badly affected leaves and avoid overhead watering. Use the Crop Health screen to scan a leaf photo."),
        IvrOption("Press 4 — Farming Advice", "Demo advisory. Check soil moisture by hand before watering. Irrigate early morning or evening to reduce water loss."),
    )
    IvrLang.HI -> listOf(
        IvrOption("1 दबाएं — मौसम सलाह", "डेमो सलाह। सिंचाई से पहले आसमान देखें। बारिश की संभावना हो तो पानी और बिजली बचाने के लिए सिंचाई टाल दें।"),
        IvrOption("2 दबाएं — मंडी भाव", "डेमो सलाह। भाव रोज़ बदलते हैं और मंडियों में अलग होते हैं। बेचने से पहले दो-तीन पास की मंडियों के भाव की तुलना करें। यह लाइव भाव नहीं है।"),
        IvrOption("3 दबाएं — फसल रोग सहायता", "डेमो सलाह। पत्तियों पर धब्बे या पीलापन दिखे तो ज़्यादा प्रभावित पत्तियां हटा दें और ऊपर से पानी न दें। पत्ती की फोटो स्कैन करने के लिए फसल स्वास्थ्य स्क्रीन देखें।"),
        IvrOption("4 दबाएं — खेती सलाह", "डेमो सलाह। पानी देने से पहले हाथ से मिट्टी की नमी जांचें। पानी की हानि कम करने के लिए सुबह जल्दी या शाम को सिंचाई करें।"),
    )
    IvrLang.MR -> listOf(
        IvrOption("१ दाबा — हवामान सल्ला", "डेमो सल्ला. पाणी देण्यापूर्वी आकाश पाहा. पावसाची शक्यता असल्यास पाणी आणि वीज वाचवण्यासाठी सिंचन पुढे ढकला."),
        IvrOption("२ दाबा — बाजारभाव", "डेमो सल्ला. भाव रोज बदलतात आणि बाजार समित्यांमध्ये वेगळे असतात. विकण्यापूर्वी जवळच्या दोन-तीन बाजारांतील भावांची तुलना करा. हे थेट भाव नाहीत."),
        IvrOption("३ दाबा — पीक रोग मदत", "डेमो सल्ला. पानांवर डाग किंवा पिवळेपणा दिसल्यास जास्त बाधित पाने काढून टाका आणि वरून पाणी देऊ नका. पानाचा फोटो स्कॅन करण्यासाठी पीक आरोग्य स्क्रीन पाहा."),
        IvrOption("४ दाबा — शेती सल्ला", "डेमो सल्ला. पाणी देण्यापूर्वी हाताने मातीतील ओलावा तपासा. पाण्याचे नुकसान कमी करण्यासाठी सकाळी लवकर किंवा संध्याकाळी सिंचन करा."),
    )
}

private fun menuPrompt(lang: IvrLang) = when (lang) {
    IvrLang.EN -> "Please choose an option from one to four."
    IvrLang.HI -> "कृपया एक से चार में से कोई विकल्प चुनें।"
    IvrLang.MR -> "कृपया एक ते चार पैकी एक पर्याय निवडा."
}

/** Owns a private TextToSpeech (the shared singleton must not be shut down from here). */
private class IvrVoice(context: Context) {
    private var ready = false
    private var pending: Pair<String, String>? = null
    var fallbackUsed by mutableStateOf(false)
        private set
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
        val queued = pending
        pending = null
        if (ready && queued != null) speak(queued.first, queued.second)
    }

    fun speak(text: String, tag: String) {
        if (!ready) {
            pending = text to tag
            return
        }
        val ok = tts.setLanguage(Locale.forLanguageTag(tag)) >= TextToSpeech.LANG_AVAILABLE
        if (!ok) {
            // Fall back: Indian English, then the device default voice.
            val en = tts.setLanguage(Locale.forLanguageTag("en-IN")) >= TextToSpeech.LANG_AVAILABLE
            if (!en) tts.setLanguage(Locale.getDefault())
        }
        fallbackUsed = !ok
        tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "ivr-demo")
    }

    fun stop() {
        pending = null
        tts.stop()
    }

    fun shutdown() {
        pending = null
        tts.stop()
        tts.shutdown()
    }
}

@Composable
fun IvrDemoScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val voice = remember { IvrVoice(context) }
    DisposableEffect(Unit) { onDispose { voice.shutdown() } }

    var step by remember { mutableStateOf(IvrStep.WELCOME) }
    var lang by remember { mutableStateOf(IvrLang.EN) }
    var selected by remember { mutableStateOf<IvrOption?>(null) }
    var spoken by remember { mutableStateOf(WELCOME_TEXT to "en-IN") }

    fun say(text: String, tag: String) {
        spoken = text to tag
        voice.speak(text, tag)
    }

    LaunchedEffect(Unit) { say(WELCOME_TEXT, "en-IN") }

    fun goBack() {
        when (step) {
            IvrStep.WELCOME -> onBack()
            IvrStep.LANGUAGE -> { step = IvrStep.WELCOME; say(WELCOME_TEXT, "en-IN") }
            IvrStep.MENU -> { step = IvrStep.LANGUAGE; say(LANGUAGE_PROMPT, "en-IN") }
            IvrStep.ADVISORY -> { step = IvrStep.MENU; selected = null; say(menuPrompt(lang), lang.tag) }
        }
    }
    BackHandler { goBack() }

    Scaffold(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.background,
        topBar = { DrillDownTopBar(title = "Farmer Voice Helpline", onBack = { goBack() }) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(KrishiTheme.colors.infoContainer, RoundedCornerShape(12.dp))
                    .padding(12.dp),
            ) {
                Text(
                    "IVR DEMO — simulated helpline. Advisories are sample text, not live weather or mandi data.",
                    style = MaterialTheme.typography.labelLarge,
                    color = KrishiTheme.colors.info,
                )
            }

            when (step) {
                IvrStep.WELCOME -> {
                    InfoCard(WELCOME_TEXT)
                    BigButton("Start") { step = IvrStep.LANGUAGE; say(LANGUAGE_PROMPT, "en-IN") }
                }
                IvrStep.LANGUAGE -> {
                    InfoCard("Select language / भाषा चुनें / भाषा निवडा")
                    IvrLang.entries.forEach { l ->
                        BigButton(l.label) { lang = l; step = IvrStep.MENU; say(menuPrompt(l), l.tag) }
                    }
                }
                IvrStep.MENU -> {
                    InfoCard(menuPrompt(lang))
                    optionsFor(lang).forEach { o ->
                        BigButton(o.title) { selected = o; step = IvrStep.ADVISORY; say(o.advisory, lang.tag) }
                    }
                }
                IvrStep.ADVISORY -> selected?.let { o ->
                    Text(o.title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    InfoCard(o.advisory)
                }
            }

            if (voice.fallbackUsed) {
                Text(
                    "Voice for this language is not installed on this device; using a fallback voice.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.size(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { goBack() }, modifier = Modifier.weight(1f)) { Text("Back") }
                Button(onClick = { voice.speak(spoken.first, spoken.second) }, modifier = Modifier.weight(1f)) { Text("Replay Voice") }
            }
        }
    }
}

@Composable
private fun InfoCard(text: String) {
    KnCard(modifier = Modifier.fillMaxWidth()) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
    }
}

@Composable
private fun BigButton(text: String, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth().height(64.dp),
        shape = RoundedCornerShape(16.dp),
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium)
    }
}
