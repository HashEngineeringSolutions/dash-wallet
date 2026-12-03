/*
 * Copyright 2026 Dash Core Group.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>.
 */

package org.dash.wallet.features.exploredash

import kotlinx.coroutines.test.runTest
import org.dash.wallet.features.exploredash.data.dashspend.piggycards.model.Giftcard
import org.dash.wallet.features.exploredash.data.dashspend.piggycards.model.GiftcardResponse
import org.dash.wallet.features.exploredash.network.service.piggycards.PiggyCardsApi
import org.dash.wallet.features.exploredash.repository.PiggyCardsRepository
import org.dash.wallet.features.exploredash.utils.PiggyCardsConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock

/**
 * Covers the one distinction that decides whether the PiggyCards catalogue is allowed to call
 * itself complete: a brand that sells nothing, versus a brand we failed to ask about.
 *
 * Getting it wrong is not a local mistake. An answer wrongly called a failure makes the whole
 * PiggyCards catalogue partial, which disarms removal for every other PiggyCards merchant and
 * sends the sync worker through all of its retries on every run.
 */
class PiggyCardsBrandCatalogTest {
    private val config = mock<PiggyCardsConfig>()

    private fun card(id: Int, name: String) = Giftcard(
        id = id,
        name = name,
        description = "",
        image = "",
        priceType = "Fixed",
        currency = "USD",
        discountPercentage = 5.0,
        minDenomination = 25.0,
        maxDenomination = 25.0,
        denomination = "25",
        fee = 0,
        quantity = 100,
        brandId = 25
    )

    @Test
    fun `a success envelope with no cards is an empty brand, not a failure`() = runTest {
        // Exactly what api.piggy.cards answers for brand 25, on every sync:
        // {"code":200,"message":"success","data":null}
        val api = mock<PiggyCardsApi> {
            onBlocking { getGiftCards("US", "25") } doReturn GiftcardResponse(200, "success", null)
        }

        val cards = PiggyCardsRepository(api, config).getGiftCardsForBrand("25")

        assertTrue("a brand that carries nothing is still an answer about that brand", cards.isEmpty())
    }

    @Test
    fun `an unsuccessful envelope with no cards is a failure`() = runTest {
        val api = mock<PiggyCardsApi> {
            onBlocking { getGiftCards("US", "25") } doReturn GiftcardResponse(500, "server error", null)
        }

        val ex = assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking { PiggyCardsRepository(api, config).getGiftCardsForBrand("25") }
        }

        assertTrue("the envelope should be quoted so the log says why", ex.message!!.contains("500"))
    }

    @Test
    fun `no response at all is a failure`() = runTest {
        val api = mock<PiggyCardsApi> {
            onBlocking { getGiftCards("US", "25") } doReturn null
        }

        assertThrows(IllegalStateException::class.java) {
            kotlinx.coroutines.runBlocking { PiggyCardsRepository(api, config).getGiftCardsForBrand("25") }
        }
    }

    @Test
    fun `globally disabled cards are still removed from a populated brand`() = runTest {
        val api = mock<PiggyCardsApi> {
            onBlocking { getGiftCards("US", "174") } doReturn GiftcardResponse(
                200,
                "success",
                listOf(card(1, "Xbox Live 12 Month"), card(2, "Nintendo eShop"))
            )
        }

        val cards = PiggyCardsRepository(api, config).getGiftCardsForBrand("174")

        assertEquals(1, cards.size)
        assertEquals("Nintendo eShop", cards.first().name)
    }
}
