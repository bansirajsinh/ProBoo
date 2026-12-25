package com.proboo.app.focus

import androidx.room.Room
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.proboo.app.data.ProDatabase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WalletRoomTest {
    @Test fun concurrentConfirmPurchaseAndConsumptionAreEachAppliedOnce() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, ProDatabase::class.java).build()
        try {
            runBlocking {
                val repo = FocusRepository(db, context)
                val id = db.focus().insert(FocusSession(
                    started = System.currentTimeMillis() - 1_500_000, status = "REVIEW",
                    objective = "Complete application", kind = "Work", pkg = "career", label = "Career",
                    elapsed = 1_500_000, target = 1_500_000, boot = 1, blockMinutes = 25, awardMinutes = 5
                ))
                val credits = List(4) { async(Dispatchers.IO) { repo.finish(id, "Submitted", true) } }.awaitAll()
                assertEquals(5, credits.sum())
                assertEquals(5, repo.balance.first())
                val purchases = List(4) {
                    async(Dispatchers.IO) { repo.spend("fun", "Fun", flowOf(setOf("fun"))) }
                }.awaitAll()
                assertEquals(1, purchases.count { it })
                assertEquals(0, repo.balance.first())
                assertEquals(2, repo.transactions.first().size)
                assertFalse(repo.consume("other"))
                val uses = List(4) { async(Dispatchers.IO) { repo.consume("fun") } }.awaitAll()
                assertEquals(1, uses.count { it })
                assertTrue(repo.pending.first().isEmpty())
            }
        } finally {
            db.close()
        }
    }

    @Test fun expiredTicketsAndCreditsCannotBeUsed() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = Room.inMemoryDatabaseBuilder(context, ProDatabase::class.java).build()
        try {
            runBlocking {
                val repo = FocusRepository(db, context)
                val id = db.focus().book(RewardTransaction(at = 1, day = "1970-01-01", expiresAt = 2, minutes = 10, source = "Study"))
                db.focus().issue(RewardPass("fun", id, "1970-01-01", 2))
                assertEquals(0, repo.balance.first())
                assertFalse(repo.consume("fun"))
                assertFalse(repo.spend("fun", "Fun", flowOf(setOf("fun"))))
            }
        } finally {
            db.close()
        }
    }
}
