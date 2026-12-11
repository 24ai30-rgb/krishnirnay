package com.krishinirnay.core.decision

/**
 * Threshold table backing [DecisionEngine]. Named constants, not magic
 * numbers, so the rules are easy to defend to judges and easy to
 * unit-test as a table (see DecisionEngineTest).
 */
object DecisionRules {
    // Water stress — soil moisture percent. Used as the rule-based
    // fallback when Model 1's on-device prediction is unavailable.
    const val SOIL_MOISTURE_HIGH_RISK_BELOW_PCT = 20f
    const val SOIL_MOISTURE_MEDIUM_RISK_BELOW_PCT = 40f

    // Heat — temperature in Celsius. Phase 1 has no dedicated heat model
    // (that's Model 4, Phase 2 risk fusion), so this is rule-only.
    const val TEMPERATURE_HIGH_RISK_AT_OR_ABOVE_C = 38f
    const val TEMPERATURE_MEDIUM_RISK_AT_OR_ABOVE_C = 33f

    /**
     * How much the app trusts a decision made from estimated moisture. Not an agronomic number: it only lowers the
     * confidence shown to the farmer below a measured reading's 1.0.
     */
    const val ESTIMATED_MOISTURE_CONFIDENCE = 0.5f

    // NPK / pH — Phase 2 sensors. Rules exist so the architecture has
    // room for them without blocking Phase 1; they're only applied when
    // the corresponding reading is non-null.
    const val PH_LOW_RISK_MIN = 6.0f
    const val PH_LOW_RISK_MAX = 7.5f
    const val PH_MEDIUM_RISK_MIN = 5.5f
    const val PH_MEDIUM_RISK_MAX = 8.0f

    // Disease/pest x weather integration (Phase 2). Damp, humid conditions with rain
    // expected genuinely favor fungal/bacterial spread — a well-established agronomy
    // fact, not a region-specific guess, so this lives here rather than in a
    // RegionCropRuleSet override.
    const val HUMIDITY_DISEASE_ESCALATION_AT_OR_ABOVE_PCT = 70f

    // Weather -> RainOutlook (Phase 3A). A generic "more likely than not" cutoff on
    // WeatherState.rainChancePct — not region-specific, so it lives here rather than
    // in a RegionCropRuleSet override.
    const val RAIN_EXPECTED_SOON_AT_OR_ABOVE_PCT = 60f

    /**
     * "Heavy rain" as the India Meteorological Department defines it: 64.5 to 115.5 mm in 24 hours, for example in
     * https://internal.imd.gov.in/press_release/20241203_pr_3455.pdf
     */
    const val HEAVY_RAIN_MM_PER_DAY = 64.5f

    /**
     * Spraying stops above 3 m/s = 10.8 km/h: ICAR-Indian Institute of Rice Research in "Indian Farming", June 2026, p. 20,
     * https://epubs.icar.org.in/index.php/IndFarm/article/download/174270/67831/552293
     */
    const val SPRAY_MAX_WIND_KPH = 10.8f

    /** Rain within these hours washes the spray off. TODO(source): 6 hours is from the project brief, no Indian source found yet. */
    const val SPRAY_DRY_HOURS = 6L

    /** TODO(source): no citable limit found, so the humidity is shown but not judged. */
    val SPRAY_MAX_HUMIDITY_PCT: Float? = null
}
