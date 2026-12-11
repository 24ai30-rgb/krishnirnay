package com.krishinirnay.core.privacy

import kotlinx.serialization.Serializable

/** What the farmer agreed to (India's DPDP Act 2023). The two extras are off until switched on, and each stands alone. */
@Serializable
data class PrivacyChoices(
    /** When "I agree" was tapped; null = not asked yet. */
    val agreedAtMillis: Long? = null,
    /** Phone location on crop-damage photos and for pest warnings nearby. */
    val useLocation: Boolean = false,
    /** Send and receive pest warnings with farmers nearby, without names. */
    val sharePestReports: Boolean = false,
)
