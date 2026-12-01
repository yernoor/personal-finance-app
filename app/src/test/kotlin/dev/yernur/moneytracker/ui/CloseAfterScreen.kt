package dev.yernur.moneytracker.ui

import androidx.room.RoomDatabase
import org.junit.rules.ExternalResource

/**
 * Closes the test database only after the Compose rule has removed the screen: a query from a live screen on a closed database throws.
 * Lower order is the outer rule and finishes last, so use `order = 0` here and `order = 1` on the Compose rule (both, never the default).
 */
class CloseAfterScreen(private val db: () -> RoomDatabase) : ExternalResource() {
    override fun after() = db().close()
}
