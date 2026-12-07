package com.moneytracker.data.local

import com.moneytracker.domain.model.CategoryGroup

/**
 * First-run seed. Deliberately only *groups* with one starter category each and no amounts:
 * every rupee figure, account and sender is the user's to enter.
 */
object Seeder {

    suspend fun seedIfEmpty(db: MoneyDatabase) {
        val categories = db.categories()
        if (categories.count() == 0) {
            listOf(
                CategoryEntity(group = CategoryGroup.DAILY, name = "Daily"),
                CategoryEntity(group = CategoryGroup.FUN, name = "Fun"),
                CategoryEntity(group = CategoryGroup.BILLS, name = "Bills"),
                CategoryEntity(group = CategoryGroup.ONE_OFF, name = "One-off"),
            ).forEach { categories.upsert(it) }
        }
    }
}
