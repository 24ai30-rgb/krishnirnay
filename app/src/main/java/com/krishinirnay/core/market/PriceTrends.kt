package com.krishinirnay.core.market

import com.krishinirnay.core.data.model.MandiPrice
import java.time.LocalDate
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.serialization.Serializable

/** One mandi's reported price on one real day. */
@Serializable
data class PricePoint(val market: String, val variety: String? = null, val epochDay: Long, val price: Float)

/** [slack]: mandis close on holidays, so a price from a day or two beside the exact day is used. */
enum class PriceSpan(val days: Int, val slack: Int) { WEEK(7, 2), MONTH(30, 5) }

object PriceTrends {
    const val KEEP_DAYS = 35L
    private const val NEWEST_MAX_AGE_DAYS = 3L

    /** What the phone already knew plus what just arrived; the newer answer wins for the same day. */
    fun merge(saved: List<PricePoint>, fresh: List<PricePoint>, today: LocalDate): List<PricePoint> =
        (fresh + saved)
            .filter { it.epochDay >= today.toEpochDay() - KEEP_DAYS }
            .distinctBy { Triple(it.market, it.variety, it.epochDay) }
            .sortedBy { it.epochDay }

    /** Change in percent, or null when there is no real price from that long ago. Same mandi, same variety. */
    fun changePct(history: List<PricePoint>, market: String, variety: String?, span: PriceSpan, today: LocalDate): Int? {
        val points = history.filter { it.market == market && it.variety == variety }
        val newest = points.maxByOrNull { it.epochDay } ?: return null
        if (today.toEpochDay() - newest.epochDay > NEWEST_MAX_AGE_DAYS) return null
        val target = newest.epochDay - span.days
        val then = points.minByOrNull { abs(it.epochDay - target) } ?: return null
        if (abs(then.epochDay - target) > span.slack || then.price <= 0f) return null
        return ((newest.price / then.price - 1) * 100).roundToInt()
    }

    /** One row per mandi (its best-paid variety), nearest first; unknown distances last, best price first. */
    fun nearest(markets: List<MandiPrice>, limit: Int = 3): List<MandiPrice> =
        markets.filter { it.modalPricePerQuintal != null }
            .groupBy { it.market }
            .map { (_, rows) -> rows.maxBy { it.modalPricePerQuintal!! } }
            .sortedWith(compareBy<MandiPrice> { it.distanceKm ?: Int.MAX_VALUE }.thenByDescending { it.modalPricePerQuintal })
            .take(limit)
}
