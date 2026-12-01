package dev.yernur.moneytracker.widget

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.yernur.moneytracker.data.AppSettings
import dev.yernur.moneytracker.data.ForecastRepository
import dev.yernur.moneytracker.data.LedgerRepository
import dev.yernur.moneytracker.data.TransactionDraft
import dev.yernur.moneytracker.data.db.AccountEntity
import dev.yernur.moneytracker.data.db.AppDatabase
import dev.yernur.moneytracker.data.db.CategoryEntity
import dev.yernur.moneytracker.data.db.TransactionType
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
class WidgetDataTest {
    private lateinit var db: AppDatabase
    private val today = LocalDate.now()

    @Before
    fun setUp() = runBlocking {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).allowMainThreadQueries().build()
        db.accountDao().insertAll(listOf(AccountEntity("main", "Main", "KZT", "cash", null, 0, null, false, true, false, false, "", "")))
        db.categoryDao().insertAll(
            listOf(
                // "Кафе" has a 1,000 limit: spending 2,000 puts it over
                CategoryEntity("cafe", "Кафе", TransactionType.Expense, "cafe", null, 0, null, 100_000, 0, false, "", ""),
                CategoryEntity("salary", "Зарплата", TransactionType.Income, "cash", null, 0, null, null, 1, false, "", ""),
            )
        )
        val ledger = LedgerRepository(db)
        ledger.saveTransaction(TransactionDraft(null, TransactionType.Expense, "main", "cafe", 150_000, today.toString(), "lunch", emptySet()))
        ledger.saveTransaction(TransactionDraft(null, TransactionType.Expense, "main", "cafe", 50_000, today.toString(), null, emptySet()))
        ledger.saveTransaction(TransactionDraft(null, TransactionType.Income, "main", "salary", 9_000_000, today.toString(), null, emptySet()))
    }

    @After
    fun tearDown() = db.close()

    @Test
    fun widgetNumbers_matchTheLedger_andIncomeIsNotSpending() = runBlocking {
        val data = loadWidgetData(db, ForecastRepository(db, AppSettings()), showAll = false, today)
        assertEquals(200_000L, data.monthSpent)
        assertEquals(200_000L, data.todaySpent)
        assertEquals(2, data.todayCount)
        assertTrue(data.overLimit)
        assertEquals(listOf(LimitBar("Кафе", 200_000, 100_000)), data.limits)
        assertEquals(listOf(CategorySpend("Кафе", 200_000)), data.topCategories)
        assertEquals(3, data.recent.size)
        assertTrue(data.recent.any { it.isIncome && it.title == "Зарплата" })
    }

    @Test
    fun hiddenAccountsCountOnlyWhenAllAreShown_butLimitsAlwaysCountThem() = runBlocking {
        db.accountDao().insertAll(listOf(AccountEntity("deposit", "Deposit", "KZT", "cash", null, 1, null, true, true, false, false, "", "")))
        LedgerRepository(db).saveTransaction(TransactionDraft(null, TransactionType.Expense, "deposit", "cafe", 70_000, today.toString(), "secret", emptySet()))
        val forecasts = ForecastRepository(db, AppSettings())

        val visible = loadWidgetData(db, forecasts, showAll = false, today)
        assertEquals(200_000L, visible.monthSpent)
        assertEquals(forecasts.current(setOf("deposit")).projected, visible.projected)
        assertEquals(200_000L, visible.todaySpent)
        assertEquals(2, visible.todayCount)
        assertEquals(listOf(CategorySpend("Кафе", 200_000)), visible.topCategories)
        assertTrue(visible.recent.none { it.subtitle == "secret" })

        val all = loadWidgetData(db, forecasts, showAll = true, today)
        assertEquals(270_000L, all.monthSpent)
        assertEquals(forecasts.current().projected, all.projected)
        assertEquals(270_000L, all.todaySpent)
        assertEquals(3, all.todayCount)
        assertEquals(listOf(CategorySpend("Кафе", 270_000)), all.topCategories)
        assertTrue(all.recent.any { it.subtitle == "secret" })

        val limits = listOf(LimitBar("Кафе", 270_000, 100_000))
        assertEquals(limits, visible.limits)
        assertEquals(limits, all.limits)
    }

    @Test
    fun monthSpent_countsTheWholeMonthLikeHome() = runBlocking {
        val first = LocalDate.of(2031, 6, 1)
        LedgerRepository(db).saveTransaction(TransactionDraft(null, TransactionType.Expense, "main", "cafe", 30_000, "2031-06-20", null, emptySet()))
        val data = loadWidgetData(db, ForecastRepository(db, AppSettings()) { first }, showAll = false, first)
        assertEquals(30_000L, data.monthSpent)
        assertEquals(listOf(CategorySpend("Кафе", 30_000)), data.topCategories)
        assertEquals(0L, data.todaySpent)
    }

    @Test
    fun aHiddenAccountsOlderHistoryDoesNotDiluteTheProjection() = runBlocking {
        db.accountDao().insertAll(listOf(AccountEntity("deposit", "Deposit", "KZT", "cash", null, 1, null, true, true, false, false, "", "")))
        val ledger = LedgerRepository(db)
        ledger.saveTransaction(TransactionDraft(null, TransactionType.Expense, "deposit", "cafe", 1_000, "2021-01-05", null, emptySet()))
        repeat(4) { ledger.saveTransaction(TransactionDraft(null, TransactionType.Expense, "main", "cafe", 10_000, "2021-05-1$it", null, emptySet())) }
        val cafe = ForecastRepository(db, AppSettings()) { LocalDate.of(2021, 6, 10) }.current(setOf("deposit")).categories.single()
        assertEquals(40_000L, cafe.average) // one visible month of history, not three
    }

    @Test
    fun wholeUnits_dropsTheMinorUnits_andGroupsThousandsWithASpace() {
        assertEquals("412 300", wholeUnits(41_230_099))
        assertEquals("0", wholeUnits(19))
        assertEquals("8 450", wholeUnits(845_000))
    }

    @Test
    fun sampleDataFillsEveryWidgetAndHasNoBalances() {
        val sample = sampleWidgetData(today)
        assertTrue(sample.monthSpent > 0 && sample.todayCount > 0)
        assertTrue(sample.limits.size >= 3 && sample.topCategories.size >= 5 && sample.recent.size >= 8)
        assertTrue(sample.limits.any { it.spent > it.limit })
    }
}
