package com.krishinirnay.core.designsystem.strings

import java.util.Locale

val AppStrings.offlineAiTitle get() = tr("AI without internet (optional)", "बिना इंटरनेट का AI (वैकल्पिक)", "इंटरनेटशिवाय AI (ऐच्छिक)")
val AppStrings.offlineAiWhat get() = tr(
    "The app gives its advice without this. It only lets the assistant chat with you when there is no internet. It needs about 530 MB of space. Leave it out on a small or slow phone.",
    "ऐप इसके बिना भी सलाह देता है। इससे सिर्फ़ इंटरनेट न होने पर भी सहायक से बातचीत हो सकती है। इसे लगभग 530 MB जगह चाहिए। छोटे या धीमे फ़ोन पर इसे न लें।",
    "अ‍ॅप याशिवायही सल्ला देते. यामुळे फक्त इंटरनेट नसतानाही सहाय्यकाशी बोलता येते. यासाठी सुमारे 530 MB जागा लागते. लहान किंवा हळू फोनवर हे घेऊ नका.",
)
val AppStrings.offlineAiDownload get() = tr("Download on Wi-Fi (about 530 MB)", "Wi-Fi पर डाउनलोड करें (लगभग 530 MB)", "Wi-Fi वर डाउनलोड करा (सुमारे 530 MB)")
val AppStrings.offlineAiNeedsWifi get() = tr(
    "Connect to Wi-Fi first. This is too big for mobile data.",
    "पहले Wi-Fi से जुड़ें। मोबाइल डेटा के लिए यह बहुत बड़ा है।",
    "आधी Wi-Fi ला जोडा. मोबाइल डेटासाठी हे खूप मोठे आहे.",
)

fun AppStrings.offlineAiProgress(done: Long, total: Long): String {
    val text = String.format(Locale.ENGLISH, "%d / %d MB", done / 1_000_000, total / 1_000_000)
    return tr("Downloading: $text", "डाउनलोड हो रहा है: $text", "डाउनलोड होत आहे: $text")
}

val AppStrings.offlineAiReady get() = tr("Ready. The assistant works without internet.", "तैयार। सहायक बिना इंटरनेट काम करता है।", "तयार. सहाय्यक इंटरनेटशिवाय चालतो.")
val AppStrings.offlineAiRemove get() = tr("Remove and free the space", "हटाएँ और जगह खाली करें", "काढा आणि जागा मोकळी करा")
