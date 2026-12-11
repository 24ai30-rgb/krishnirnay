package com.krishinirnay.core.data.mock

import com.krishinirnay.core.data.model.DataSourceStatus
import com.krishinirnay.core.data.model.MandiPrice
import com.krishinirnay.core.data.model.MarketState
import com.krishinirnay.core.data.model.MarketTrend
import com.krishinirnay.core.data.repository.MarketRepository
import com.krishinirnay.core.market.PricePoint
import java.time.Instant
import java.time.LocalDate
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Static demo market snapshot, explicitly [DataSourceStatus.MOCK] — no real market-price API is wired up. */
@Singleton
class MockMarketRepositoryImpl @Inject constructor() : MarketRepository {

    private val demoMarkets = listOf(
        MandiPrice(
            market = "Nagpur APMC", district = "Nagpur", state = "Maharashtra", commodity = "Cotton",
            variety = "H-4", grade = "FAQ", arrivalDate = "Demo data",
            minPricePerQuintal = 6800f, maxPricePerQuintal = 7600f, modalPricePerQuintal = 7200f, distanceKm = 0,
        ),
        MandiPrice(
            market = "Wardha APMC", district = "Wardha", state = "Maharashtra", commodity = "Cotton",
            variety = "H-4", grade = "FAQ", arrivalDate = "Demo data",
            minPricePerQuintal = 6700f, maxPricePerQuintal = 7500f, modalPricePerQuintal = 7150f, distanceKm = 68,
        ),
        MandiPrice(
            market = "Akola APMC", district = "Akola", state = "Maharashtra", commodity = "Cotton",
            variety = "H-4", grade = "FAQ", arrivalDate = "Demo data",
            minPricePerQuintal = 6900f, maxPricePerQuintal = 7700f, modalPricePerQuintal = 7300f, distanceKm = 221,
        ),
    )

    /** Made-up prices for the demo: 5 weeks, slowly rising. Every one is shown with the Demo badge. */
    private fun demoHistory() = listOf(35 to 6700f, 30 to 6750f, 21 to 6700f, 14 to 6760f, 7 to 6790f, 3 to 7050f, 0 to 7200f)
        .map { (daysAgo, price) -> PricePoint("Nagpur APMC", "H-4", LocalDate.now().toEpochDay() - daysAgo, price) }

    private val _market = MutableStateFlow(
        MarketState(
            crop = "Cotton",
            market = "Akola APMC",
            location = "Akola, Maharashtra",
            currentPricePerQuintal = 7300f,
            minPricePerQuintal = 6900f,
            maxPricePerQuintal = 7700f,
            averagePricePerQuintal = 7150f,
            fetchedAt = Instant.now(),
            source = "Demo data",
            status = DataSourceStatus.MOCK,
            arrivalDate = "Demo data",
            variety = "H-4",
            grade = "FAQ",
            district = "Akola",
            state = "Maharashtra",
            markets = demoMarkets,
            trend = MarketTrend.RISING,
            history = demoHistory(),
        ),
    )
    override val market: StateFlow<MarketState> = _market.asStateFlow()

    override suspend fun refresh() = Unit
}
