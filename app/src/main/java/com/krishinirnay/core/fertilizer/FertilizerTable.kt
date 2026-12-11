package com.krishinirnay.core.fertilizer

import com.krishinirnay.core.crop.Crop
import com.krishinirnay.core.data.model.IrrigationMethod

enum class DoseWater { IRRIGATED, RAINFED, ANY }

enum class DoseKind { ALL, HYBRID, VARIETY, SHORT_VARIETY, LONG_VARIETY, SMALL_ONION, COMMON_ONION }

/** One share of the nitrogen. Exactly one of the two says when: days after sowing, or at flowering. */
data class NitrogenPart(val daysAfterSowing: Int?, val percent: Int)

/** One row of `assets/data/fertilizer_doses.csv`: the general dose when there is no soil test, in kg per hectare. */
data class FertilizerDose(
    val crop: Crop,
    val water: DoseWater,
    val kind: DoseKind,
    val nitrogen: Float,
    val phosphate: Float,
    val potash: Float,
    /** Empty when the source gives no days. Rice is special: see [inFourStages]. */
    val nitrogenParts: List<NitrogenPart>,
    /** Rice: nitrogen and potash in four equal parts at sowing, tillering, panicle start and heading. */
    val inFourStages: Boolean,
    val source: String,
    val url: String,
) {
    val nitrogenPerAcre get() = nitrogen / ACRES_PER_HECTARE
    val phosphatePerAcre get() = phosphate / ACRES_PER_HECTARE
    val potashPerAcre get() = potash / ACRES_PER_HECTARE

    private companion object {
        const val ACRES_PER_HECTARE = 2.471f
    }
}

/** What to buy, in kg per acre. Phosphate comes from DAP, or from SSP when DAP alone would give too much nitrogen. */
data class BagsPerAcre(val urea: Float, val dap: Float, val ssp: Float, val mop: Float)

object FertilizerTable {
    // Nutrient content fixed by the Fertiliser (Control) Order, 1985, Schedule I:
    // urea 46 % N; DAP 18 % N + 46 % P2O5; SSP 16 % P2O5; MOP 60 % K2O.
    private const val UREA_N = 0.46f
    private const val DAP_N = 0.18f
    private const val DAP_P = 0.46f
    private const val SSP_P = 0.16f
    private const val MOP_K = 0.60f

    fun parse(csv: String): List<FertilizerDose> = csv.lineSequence().drop(1).filter { it.isNotBlank() }.map { line ->
        val c = line.trim().split(",", limit = 9)
        FertilizerDose(
            crop = Crop.valueOf(c[0]),
            water = DoseWater.valueOf(c[1]),
            kind = DoseKind.valueOf(c[2]),
            nitrogen = c[3].toFloat(),
            phosphate = c[4].toFloat(),
            potash = c[5].toFloat(),
            nitrogenParts = if (c[6].isEmpty() || c[6] == FOUR_STAGES) emptyList() else c[6].split(";").map(::part),
            inFourStages = c[6] == FOUR_STAGES,
            source = c[7],
            url = c[8],
        )
    }.toList()

    private fun part(text: String): NitrogenPart {
        val (time, percent) = text.split(":")
        return NitrogenPart(if (time == "FLOWERING") null else time.removePrefix("D").toInt(), percent.toInt())
    }

    fun rowsFor(table: List<FertilizerDose>, crop: Crop, method: IrrigationMethod?): List<FertilizerDose> {
        val water = when (method) {
            IrrigationMethod.RAIN_FED -> DoseWater.RAINFED
            IrrigationMethod.IRRIGATED, IrrigationMethod.DRIP, IrrigationMethod.SPRINKLER -> DoseWater.IRRIGATED
            IrrigationMethod.OTHER, null -> null
        }
        return table.filter { it.crop == crop && (water == null || it.water == DoseWater.ANY || it.water == water) }
    }

    fun bagsFor(dose: FertilizerDose): BagsPerAcre {
        val mop = dose.potashPerAcre / MOP_K
        val dap = dose.phosphatePerAcre / DAP_P
        val nitrogenInDap = dap * DAP_N
        return if (nitrogenInDap <= dose.nitrogenPerAcre) {
            BagsPerAcre(urea = (dose.nitrogenPerAcre - nitrogenInDap) / UREA_N, dap = dap, ssp = 0f, mop = mop)
        } else {
            BagsPerAcre(urea = dose.nitrogenPerAcre / UREA_N, dap = 0f, ssp = dose.phosphatePerAcre / SSP_P, mop = mop)
        }
    }

    private const val FOUR_STAGES = "STAGES4"
}
