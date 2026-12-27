package `in`.goldenskaraoke.sankalp

import android.content.Context
import android.content.Intent
import android.net.Uri
import `in`.goldenskaraoke.sankalp.model.CrossAppStepResult

/** Partner shortcuts can launch a named app. Model suggestions are advisory only. */
object CrossAppActionAgent {

    data class PartnerTarget(val packageName: String, val webUrl: String, val label: String)

    val PARTNERS = mapOf(
        "bookmyshow" to PartnerTarget("com.bt.bms", "https://in.bookmyshow.com/explore/movies", "BookMyShow"),
        "swiggy" to PartnerTarget("in.swiggy.android", "https://www.swiggy.com", "Swiggy"),
        "zomato" to PartnerTarget("com.application.zomato", "https://www.zomato.com", "Zomato"),
        "irctc" to PartnerTarget("cris.org.in.prs.ima", "https://www.irctc.co.in", "IRCTC Rail"),
        "uber" to PartnerTarget("com.ubercab", "https://m.uber.com", "Uber"),
        "nammayatri" to PartnerTarget("in.juspay.nammayatri", "https://nammayatri.in", "Namma Yatri"),
        "digilocker" to PartnerTarget("com.digilocker.android", "https://www.digilocker.gov.in", "DigiLocker"),
        "gdrive" to PartnerTarget("com.google.android.apps.docs", "https://drive.google.com", "Google Drive PDF")
    )

    fun launchPartner(context: Context, appKey: String): Boolean {
        val target = PARTNERS[appKey.lowercase()] ?: return false
        return runCatching {
            val launch = context.packageManager.getLaunchIntentForPackage(target.packageName)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
            } else {
                val web = Intent(Intent.ACTION_VIEW, Uri.parse(target.webUrl))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(web)
            }
            true
        }.getOrDefault(false)
    }

    // No accessibility handle, gesture dispatch or coordinates. Do not echo model text in a capsule.
    fun executeGuardedStep(step: CrossAppStepResult, screenText: String): String =
        NativeActionPolicy.advisory(step.ok, step.isPaymentGuard, step.actionType, step.targetLabel,
            screenText, step.prismNoulProb)
}
