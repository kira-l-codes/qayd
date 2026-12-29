package lb.kiral.qayd

import lb.kiral.qayd.data.SaleIds
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The ids a sale derives are fixed by the contract: the phone and the server must agree on them
 * exactly, or a credit sale would be counted twice. These are the contract's own test vectors.
 */
class SaleIdsTest {

    @Test
    fun theContractsVectorsForTheDerivedRows() {
        assertEquals(
            "6e1b6bbc-4348-58e8-9af2-bed681da1e99",
            SaleIds.debtEntry("11111111-1111-4111-8111-111111111111")
        )
        assertEquals(
            "678df0bf-02bb-5819-9398-08cf06939c93",
            SaleIds.voidEntry("11111111-1111-4111-8111-111111111111")
        )
        assertEquals(
            "0aacf68b-329c-524d-89e0-37fa9f309b8a",
            SaleIds.debtEntry("9f8e7d6c-5b4a-4392-8170-6f5e4d3c2b1a")
        )
        assertEquals(
            "54dce001-a00f-5620-a029-65295db32683",
            SaleIds.voidEntry("9f8e7d6c-5b4a-4392-8170-6f5e4d3c2b1a")
        )
    }

    @Test
    fun itIsAVersionFiveUuidAndTheSameEveryTime() {
        val id = SaleIds.debtEntry("11111111-1111-4111-8111-111111111111")
        assertEquals('5', id[14])
        assertEquals(id, SaleIds.debtEntry("11111111-1111-4111-8111-111111111111"))
    }
}
