package com.krishinirnay.core.designsystem.strings

val AppStrings.consentTitle get() = tr("Your data, your choice", "आपकी जानकारी, आपका फैसला", "तुमची माहिती, तुमचा निर्णय")

/** What is kept, where and why. Each line must stay true: change it together with the code it describes. */
val AppStrings.consentLines: List<String> get() = listOf(
    tr(
        "On this phone: your farm details, sensor readings, decisions, photos of damage and your feedback. Why: to advise you, also without internet.",
        "इस फ़ोन पर: आपके खेत की जानकारी, सेंसर के आँकड़े, फैसले, नुकसान की फोटो और आपकी राय। क्यों: आपको सलाह देने के लिए, बिना इंटरनेट भी।",
        "या फोनवर: तुमच्या शेताची माहिती, सेन्सरचे आकडे, निर्णय, नुकसानीचे फोटो आणि तुमचे मत. का: तुम्हाला सल्ला देण्यासाठी, इंटरनेट नसतानाही.",
    ),
    tr(
        "In your online account: your profile (name, phone, village, crops). Why: to get it back on a new phone.",
        "आपके ऑनलाइन खाते में: आपकी प्रोफ़ाइल (नाम, फ़ोन, गाँव, फसलें)। क्यों: नए फ़ोन पर वापस पाने के लिए।",
        "तुमच्या ऑनलाइन खात्यात: तुमची प्रोफाइल (नाव, फोन, गाव, पिके). का: नवीन फोनवर परत मिळण्यासाठी.",
    ),
    tr(
        "Sent to our server only when you use it: leaf and pest photos, your question to the assistant, and your crop and district for weather and prices. Photos are not kept there. Without our server the photos stay on this phone, and only your area (to about 1 km) goes to the weather service Open-Meteo.",
        "हमारे सर्वर पर सिर्फ़ इस्तेमाल के समय जाता है: पत्ती और कीट की फोटो, सहायक से आपका सवाल, और मौसम व भाव के लिए फसल और ज़िला। फोटो वहाँ नहीं रखी जाती। सर्वर न हो तो फोटो इसी फ़ोन पर रहती है, और मौसम सेवा Open-Meteo को सिर्फ़ आपका इलाका (करीब 1 किमी तक) जाता है।",
        "आमच्या सर्व्हरवर फक्त वापरताना जाते: पान व किडीचे फोटो, सहाय्यकाला विचारलेला प्रश्न, आणि हवामान व भावासाठी पीक व जिल्हा. फोटो तिथे ठेवले जात नाहीत. सर्व्हर नसेल तर फोटो याच फोनवर राहतात, आणि हवामान सेवा Open-Meteo ला फक्त तुमचा परिसर (सुमारे 1 किमीपर्यंत) जातो.",
    ),
    tr(
        "We never sell your data. Other farmers never see your name, phone number or exact place.",
        "हम आपकी जानकारी कभी नहीं बेचते। दूसरे किसान आपका नाम, फ़ोन नंबर या सही जगह कभी नहीं देखते।",
        "आम्ही तुमची माहिती कधीही विकत नाही. इतर शेतकऱ्यांना तुमचे नाव, फोन नंबर किंवा नेमके ठिकाण कधीही दिसत नाही.",
    ),
)
val AppStrings.consentChange get() = tr(
    "You can change this, download everything or delete everything at any time in Settings.",
    "आप इसे कभी भी सेटिंग्स में बदल सकते हैं, सब कुछ डाउनलोड कर सकते हैं या मिटा सकते हैं।",
    "तुम्ही हे कधीही सेटिंग्जमध्ये बदलू शकता, सर्व डाउनलोड करू शकता किंवा पुसून टाकू शकता.",
)
val AppStrings.agreeAndStart get() = tr("I agree, start", "मैं सहमत हूँ, शुरू करें", "मी सहमत आहे, सुरू करा")

val AppStrings.optional get() = tr("Only if you want", "सिर्फ़ अगर आप चाहें", "फक्त तुम्हाला हवे असल्यास")
val AppStrings.useLocationTitle get() = tr("Use my location", "मेरी जगह का इस्तेमाल करें", "माझे ठिकाण वापरा")
val AppStrings.useLocationWhy get() = tr(
    "Marks the place on crop-damage photos and finds pest warnings near you.",
    "फसल नुकसान की फोटो पर जगह लिखता है और आपके पास की कीट चेतावनी ढूँढता है।",
    "पीक नुकसानीच्या फोटोवर ठिकाण नोंदवते आणि तुमच्या जवळचे किडीचे इशारे शोधते.",
)
val AppStrings.sharePestTitle get() = tr("Pest warnings with farmers nearby", "पास के किसानों के साथ कीट चेतावनी", "जवळच्या शेतकऱ्यांसोबत किडीचे इशारे")
val AppStrings.sharePestWhy get() = tr(
    "Shares only the crop, the pest, the date and an area of about 5 km. Never your name.",
    "सिर्फ़ फसल, कीट, तारीख और लगभग 5 किमी का इलाका साझा होता है। आपका नाम कभी नहीं।",
    "फक्त पीक, कीड, तारीख आणि सुमारे ५ किमीचा परिसर शेअर होतो. तुमचे नाव कधीही नाही.",
)
val AppStrings.remindersTitle get() = tr("Reminders and storm warnings", "याद दिलाना और तूफ़ान की चेतावनी", "आठवण आणि वादळाचे इशारे")
val AppStrings.remindersWhy get() = tr("At most one question a day, and warnings when there is danger.", "दिन में ज़्यादा से ज़्यादा एक सवाल, और खतरा होने पर चेतावनी।", "दिवसातून जास्तीत जास्त एक प्रश्न, आणि धोका असल्यास इशारा.")

val AppStrings.privacyTitle get() = tr("Privacy and my data", "गोपनीयता और मेरी जानकारी", "गोपनीयता आणि माझी माहिती")
val AppStrings.downloadMyData get() = tr("Download my data", "मेरी जानकारी डाउनलोड करें", "माझी माहिती डाउनलोड करा")
val AppStrings.feedbackAsTable get() = tr("My feedback as a table (CSV)", "मेरी राय तालिका में (CSV)", "माझे मत तक्त्यात (CSV)")
val AppStrings.deleteMyData get() = tr("Delete my data", "मेरी जानकारी मिटाएँ", "माझी माहिती पुसा")
val AppStrings.deleteWarning get() = tr(
    "This deletes your online profile and everything the app has saved on this phone. It cannot be undone. The app closes afterwards. Pest warnings you shared carry no name, so they cannot be found and deleted.",
    "इससे आपकी ऑनलाइन प्रोफ़ाइल और इस फ़ोन पर ऐप का सब कुछ मिट जाएगा। इसे वापस नहीं लाया जा सकता। इसके बाद ऐप बंद हो जाएगा। आपकी साझा की हुई कीट चेतावनी में नाम नहीं होता, इसलिए उन्हें ढूँढकर मिटाया नहीं जा सकता।",
    "यामुळे तुमची ऑनलाइन प्रोफाइल आणि या फोनवरील अ‍ॅपचे सर्व काही पुसले जाईल. हे परत आणता येणार नाही. त्यानंतर अ‍ॅप बंद होईल. तुम्ही शेअर केलेल्या किडीच्या इशाऱ्यांत नाव नसते, त्यामुळे ते शोधून पुसता येत नाहीत.",
)
val AppStrings.deleteFailed get() = tr(
    "The online copy could not be deleted, so nothing was deleted. Check the internet and try again.",
    "ऑनलाइन कॉपी मिट नहीं सकी, इसलिए कुछ भी नहीं मिटाया गया। इंटरनेट देखें और फिर कोशिश करें।",
    "ऑनलाइन प्रत पुसता आली नाही, म्हणून काहीही पुसले नाही. इंटरनेट पहा आणि पुन्हा प्रयत्न करा.",
)
val AppStrings.cancel get() = tr("Cancel", "रद्द करें", "रद्द करा")
val AppStrings.working get() = tr("Please wait...", "कृपया रुकें...", "कृपया थांबा...")
