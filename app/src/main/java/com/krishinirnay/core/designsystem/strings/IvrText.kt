package com.krishinirnay.core.designsystem.strings

import com.krishinirnay.core.gov.FARMER_HELPLINE

val AppStrings.helplineTitle get() = tr("Ask by phone", "फ़ोन पर पूछें", "फोनवर विचारा")
val AppStrings.helplineNow get() = tr(
    "Talk to the government's free farmer helpline now. It works from any phone, also without internet.",
    "अभी सरकार की मुफ़्त किसान हेल्पलाइन से बात करें। यह किसी भी फ़ोन से, बिना इंटरनेट भी चलती है।",
    "आत्ता सरकारच्या मोफत शेतकरी हेल्पलाइनशी बोला. ही कोणत्याही फोनवरून, इंटरनेटशिवायही चालते.",
)
val AppStrings.callHelpline get() = tr("Call $FARMER_HELPLINE", "$FARMER_HELPLINE पर कॉल करें", "$FARMER_HELPLINE वर कॉल करा")
val AppStrings.ivrComingSoon get() = tr("KrishiNirnay by phone: coming soon", "फ़ोन पर कृषिनिर्णय: जल्द आ रहा है", "फोनवर कृषिनिर्णय: लवकरच")
val AppStrings.ivrPreviewNote get() = tr(
    "This number does not exist yet and no call is made. Here you can only try how it will sound, with sample sentences.",
    "यह नंबर अभी चालू नहीं है और कोई कॉल नहीं होती। यहाँ आप सिर्फ़ नमूना वाक्यों के साथ सुन सकते हैं कि यह कैसा होगा।",
    "हा नंबर अजून सुरू नाही आणि कोणताही कॉल होत नाही. येथे तुम्ही फक्त नमुना वाक्यांसह ते कसे असेल ते ऐकू शकता.",
)
val AppStrings.ivrTry get() = tr("Try the sample", "नमूना सुनें", "नमुना ऐका")
val AppStrings.ivrListenAgain get() = tr("Listen again", "फिर सुनें", "पुन्हा ऐका")
val AppStrings.ivrVoiceMissing get() = tr(
    "This phone has no voice for this language, so another voice is used.",
    "इस फ़ोन में इस भाषा की आवाज़ नहीं है, इसलिए दूसरी आवाज़ इस्तेमाल हुई।",
    "या फोनमध्ये या भाषेचा आवाज नाही, म्हणून दुसरा आवाज वापरला.",
)
