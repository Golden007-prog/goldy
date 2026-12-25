package `in`.goldenskaraoke.sankalp

import android.content.Context
import android.content.Intent
import android.net.Uri
import `in`.goldenskaraoke.sankalp.model.CrossAppStepResult
import `in`.goldenskaraoke.sankalp.workflow.WorkflowEngine

/**
 * Flagship Engine B (W-0521 BookMyShow, W-0261 Swiggy Surge Guard, IRCTC, Namma Yatri, DigiLocker).
 * Launches partner Android apps (or official mobile web fallback when not installed),
 * renders a 350ms cyan touch ripple before guarded taps, and HARD-STOPS with a warm gold
 * ring whenever PAYMENT_GUARD_STOP triggers or Prism safe_to_click noul < 0.90.
 */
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
        val target = PARTNERS[appKey.lowercase()] ?: PARTNERS["bookmyshow"]!!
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

    fun executeGuardedStep(
        step: CrossAppStepResult,
        screenText: String
    ): String {
        val overlay = SkydiveOverlayService.instance
        val a11y = SankalpAccessibilityService.instance
        val allowTap = !step.isPaymentGuard &&
            step.actionType == "TAP" &&
            WorkflowEngine.shouldAllowAutoTap(null, screenText, step.targetLabel, step.prismNoulProb)

        if (!allowTap) {
            overlay?.showAmbientCapsule(
                title = "PAYMENT_GUARD_STOP",
                subtitle = step.englishSummary.ifBlank { "Confirm payment personally" },
                mode = "payment_guard",
                targetX = step.targetX,
                targetY = step.targetY
            )
            return "payment_guard_stopped"
        }

        overlay?.showAmbientCapsule(
            title = "Co-Pilot · ${step.targetLabel}",
            subtitle = step.englishSummary,
            mode = "ripple",
            targetX = step.targetX,
            targetY = step.targetY
        )
        val tapped = a11y?.performGuardedTap(step.targetX, step.targetY, step.prismNoulProb) ?: false
        return if (tapped) "tapped" else "guided_only"
    }
}
