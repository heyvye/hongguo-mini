package com.heyvye.hgmini

import android.app.Application
import com.heyvye.hgmini.account.AccountRepository
import com.heyvye.hgmini.core.CoreClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class HongguoApplication : Application() {
    val accountRepository: AccountRepository by lazy { AccountRepository(this) }

    internal val localReservations by lazy {
        val reminders = ReservationReminder(this)
        LocalReservationController(
            CoroutineScope(SupervisorJob() + Dispatchers.IO),
            LocalReservationFile(noBackupFilesDir.resolve("local_reservations.json")),
            ReservationLookup(DramaRepository())::check, reminders::post, reminders::cancel,
        )
    }

    // Phone and TV activities hand off the same device-level viewing session.
    internal val watchStats by lazy { WatchStatsStore(this) }
    internal val watchTimeTracker by lazy { WatchTimeTracker(watchStats) }

    override fun onCreate() {
        super.onCreate()
        // All upstream protocols, signing, decryption and account state live in lvguo-core.
        CoreClient.initialize(this)
    }
}
