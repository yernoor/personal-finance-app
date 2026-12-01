package dev.yernur.moneytracker.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import dev.yernur.moneytracker.AppContainer
import dev.yernur.moneytracker.LocalAppContainer
import dev.yernur.moneytracker.data.db.AppDatabase
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class WidgetLaunchTest {
    @get:Rule(order = 0) val closeDb = CloseAfterScreen { db }
    @get:Rule(order = 1) val compose = createComposeRule()
    private val db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), AppDatabase::class.java).allowMainThreadQueries().build()

    @Test
    fun aQuickAddWidgetTap_opensTheFullAddScreenOnItsKind() {
        var launch by mutableStateOf<AppLaunch?>(null)
        compose.setContent {
            CompositionLocalProvider(LocalAppContainer provides AppContainer(db)) { AppTheme { AppRoot(launch = launch) } }
        }
        compose.runOnIdle { launch = AppLaunch("transfer", null) } // the tap arrives once the app is up (MainActivity.onNewIntent)
        compose.waitUntil(10_000) { compose.onAllNodesWithTag("save").fetchSemanticsNodes().isNotEmpty() } // the regular add screen, with its pinned Add button
        compose.onNodeWithTag("kind-Transfer").assertIsSelected()
    }

    @Test
    fun twoTapsOnTheSameWidget_areTwoLaunches() {
        org.junit.Assert.assertNotEquals(AppLaunch("expense", null), AppLaunch("expense", null))
    }
}
