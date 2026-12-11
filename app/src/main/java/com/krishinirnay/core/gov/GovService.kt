package com.krishinirnay.core.gov

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.krishinirnay.core.designsystem.strings.AppStrings
import com.krishinirnay.core.designsystem.strings.tr

const val FARMER_HELPLINE = "155261"
const val CROP_INSURANCE_HELPLINE = "14447"

/**
 * Government services the app links to instead of copying. A phone number opens the dialler; an app opens if it is
 * installed, else its Play Store page. [packageName] is null where the exact Play Store id could not be confirmed:
 * then [web] is used.
 */
enum class GovService(val title: String, val phone: String? = null, val packageName: String? = null, val web: String? = null) {
    HELPLINE("Bharat-VISTAAR $FARMER_HELPLINE", phone = FARMER_HELPLINE),
    CROP_INSURANCE("PMFBY $CROP_INSURANCE_HELPLINE", phone = CROP_INSURANCE_HELPLINE),
    CROP_INSURANCE_APP("Crop Insurance (PMFBY)", packageName = "in.farmguide.farmerapp.central"),
    NPSS("NPSS", packageName = "com.npss"),
    METEOROLOGY("Meghdoot", packageName = "com.aas.meghdoot"),
    // TODO(user): confirm Damini's Play Store id; a search page is used until then.
    DAMINI("Damini", web = "https://play.google.com/store/search?q=Damini%20Lightning%20Alert&c=apps"),
    KISAN_E_MITRA("Kisan e-Mitra", web = "https://kisanemitra.gov.in/");

    fun line(s: AppStrings): String = when (this) {
        HELPLINE -> s.tr("Free call. Ask any farming question.", "मुफ़्त कॉल। खेती का कोई भी सवाल पूछें।", "मोफत कॉल. शेतीचा कोणताही प्रश्न विचारा.")
        CROP_INSURANCE -> s.tr("Free call. Report crop loss or ask about crop insurance.", "मुफ़्त कॉल। फसल नुकसान बताएँ या फसल बीमा के बारे में पूछें।", "मोफत कॉल. पीक नुकसान कळवा किंवा पीक विम्याबद्दल विचारा.")
        CROP_INSURANCE_APP -> s.tr("Report crop loss with photos.", "फोटो के साथ फसल नुकसान बताएँ।", "फोटोसह पीक नुकसान कळवा.")
        NPSS -> s.tr("Government pest and disease check.", "सरकारी कीट और रोग जाँच।", "सरकारी कीड व रोग तपासणी.")
        METEOROLOGY -> s.tr("Weather advice for your district.", "आपके ज़िले के लिए मौसम सलाह।", "तुमच्या जिल्ह्यासाठी हवामान सल्ला.")
        DAMINI -> s.tr("Lightning warning near you.", "आपके पास बिजली गिरने की चेतावनी।", "तुमच्या जवळ वीज पडण्याचा इशारा.")
        KISAN_E_MITRA -> s.tr("Questions about PM-KISAN and other schemes.", "पीएम-किसान और दूसरी योजनाओं के सवाल।", "पीएम-किसान आणि इतर योजनांचे प्रश्न.")
    }

    /** Opens it; the farmer still presses "call" or "send" there. False when the phone can do neither. */
    fun open(context: Context): Boolean = when {
        phone != null -> context.launch(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")))
        packageName != null ->
            context.packageManager.getLaunchIntentForPackage(packageName)?.let(context::launch) == true ||
                context.launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$packageName")))
        else -> context.launch(Intent(Intent.ACTION_VIEW, Uri.parse(web)))
    }
}

/** Starts another app; false instead of a crash when the phone has none for it. */
fun Context.launch(intent: Intent): Boolean = try {
    startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    true
} catch (_: ActivityNotFoundException) {
    false
}
