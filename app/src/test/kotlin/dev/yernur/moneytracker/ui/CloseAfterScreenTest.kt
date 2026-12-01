package dev.yernur.moneytracker.ui

import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.yernur.moneytracker.data.db.AppDatabase
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class CloseAfterScreenTest {
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).build()

    @get:Rule(order = 0) val closeDb = CloseAfterScreen { events += "database closed"; db }
    @get:Rule(order = 1) val compose = createComposeRule()

    @Test
    fun theScreenIsRemovedBeforeTheDatabaseCloses() = compose.setContent {
        DisposableEffect(Unit) { onDispose { events += "screen removed" } }
    }

    companion object {
        private val events = mutableListOf<String>()

        @JvmStatic
        @AfterClass
        fun order() = assertEquals(listOf("screen removed", "database closed"), events)
    }
}
