package com.moneytracker.domain.text

import com.moneytracker.domain.model.AccountType
import com.moneytracker.domain.model.CategoryGroup
import com.moneytracker.domain.model.IncomeKind
import com.moneytracker.domain.model.MoveKind
import com.moneytracker.domain.model.TxKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MerchantAndMoveTest {

    @Test
    fun inferMoveKindCoversHubSpendAndCard() {
        assertEquals(MoveKind.HUB_TO_SPEND, Capture.inferMoveKind(AccountType.HUB, AccountType.SPEND))
        assertEquals(MoveKind.CARD_PAYMENT, Capture.inferMoveKind(AccountType.HUB, AccountType.CARD))
        assertEquals(MoveKind.CARD_PAYMENT, Capture.inferMoveKind(AccountType.SPEND, AccountType.CARD))
        assertEquals(MoveKind.OTHER_TRANSFER, Capture.inferMoveKind(AccountType.SPEND, AccountType.HUB))
        assertEquals(MoveKind.OTHER_TRANSFER, Capture.inferMoveKind(null, AccountType.SPEND))
    }

    @Test
    fun merchantMatcherPrefersMostSpecificPattern() {
        val rules = listOf(
            MerchantRule(1, "ZOMATO", TxKind.SPENDING, CategoryGroup.FUN),
            MerchantRule(2, "ZOMATO PRO", TxKind.SPENDING, CategoryGroup.BILLS),
            MerchantRule(3, "DMRC", TxKind.SPENDING, CategoryGroup.DAILY),
        )
        assertEquals(2L, MerchantMatcher.match("Zomato Pro Membership", inflow = false, rules)?.id)
        assertEquals(1L, MerchantMatcher.match("  zomato   order ", inflow = false, rules)?.id)
        assertEquals(3L, MerchantMatcher.match("DMRC METRO", inflow = false, rules)?.id)
    }

    @Test
    fun merchantMatcherRespectsDirectionAndDisabledRules() {
        val rules = listOf(
            MerchantRule(1, "ACME CORP", TxKind.MONEY_IN, incomeKind = IncomeKind.SALARY),
            MerchantRule(2, "ZEPTO", TxKind.SPENDING, CategoryGroup.FUN, enabled = false),
            MerchantRule(3, "RAJU", TxKind.SPENDING, CategoryGroup.DAILY),
        )
        assertEquals(1L, MerchantMatcher.match("ACME CORP SALARY", inflow = true, rules)?.id)
        assertNull(MerchantMatcher.match("ACME CORP", inflow = false, rules))
        assertNull(MerchantMatcher.match("ZEPTO NOW", inflow = false, rules))
        assertNull(MerchantMatcher.match("RAJU TEA", inflow = true, rules))
    }
}
