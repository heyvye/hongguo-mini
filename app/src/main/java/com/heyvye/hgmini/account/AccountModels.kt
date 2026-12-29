package com.heyvye.hgmini.account

import com.heyvye.hgmini.DramaCard
import com.heyvye.hgmini.LibraryEntry

enum class AccountSessionStatus { SIGNED_OUT, RESTORING, NEEDS_VERIFICATION, LOGGED_IN, WEBSITE_ONLY }
enum class AccountSection { HISTORY, FAVORITES, LIKES, RESERVATIONS }
enum class PhoneStep { IDLE, CODE_SENT }

data class CloudProfile(val id: String, val nickname: String, val avatarUrl: String = "")
data class WebsiteProfile(val nickname: String? = null, val avatarUrl: String? = null)

/** A saved core account slot that can be switched back to without logging in again. */
data class SavedAccount(
    val id: String,
    val uid: String,
    val name: String,
    val avatarUrl: String = "",
    val vip: Boolean = false,
    val daysLeft: Int = 0,
    val active: Boolean = false,
    val lastUsedAt: Long = 0L,
)

/** A transient, credential-free result of an explicit reservation action. */
data class ReservationResult(val seriesId: String, val title: String, val message: String)

/** Presentation state never contains a cookie, verification code or device credential. */
data class AccountState(
    val profile: CloudProfile? = null,
    val websiteProfile: WebsiteProfile? = null,
    val savedAccounts: List<SavedAccount> = emptyList(),
    val sessionStatus: AccountSessionStatus = AccountSessionStatus.SIGNED_OUT,
    val busy: Boolean = false,
    val qrBytes: ByteArray? = null,
    val qrExpiresAt: Long = 0,
    val qrRemainingSeconds: Int = 0,
    val phoneStep: PhoneStep = PhoneStep.IDLE,
    val phoneRemainingSeconds: Int = 0,
    val phoneMasked: String = "",
    val mfaNumber: String = "",
    val mfaContent: String = "",
    val history: List<LibraryEntry> = emptyList(),
    val favorites: List<LibraryEntry> = emptyList(),
    val likes: List<LibraryEntry> = emptyList(),
    val stats: CloudStats? = null,
    val reservations: List<LibraryEntry> = emptyList(),
    val reservationOnlineIds: Set<String> = emptySet(),
    val reservationItemIds: Map<String, String> = emptyMap(),
    val reservationReleaseTexts: Map<String, String> = emptyMap(),
    val historyError: String? = null,
    val likesError: String? = null,
    val favoritesError: String? = null,
    val reservationsError: String? = null,
    val message: String? = null,
    val selectedSection: AccountSection = AccountSection.FAVORITES,
    val favoriteUncertainIds: Set<String> = emptySet(),
    val favoriteBusyIds: Set<String> = emptySet(),
    val reservationBusyIds: Set<String> = emptySet(),
    val reservationResult: ReservationResult? = null,
    val localReservationIds: Map<String, String> = emptyMap(),
    val localReservationAliases: Map<String, String> = emptyMap(),
    val cloudReservationCards: Map<String, DramaCard> = emptyMap(),
    val lastSyncAt: Long = 0,
    val localClearFailed: Boolean = false,
    val localReadFailed: Boolean = false,
    val waitingForNetwork: Boolean = false,
    val sessionExpired: Boolean = false,
    val loginDiagnostic: String? = null,
) {
    internal fun reservationCard(seriesId: String): DramaCard? = reservations.firstOrNull {
        it.card.id.removePrefix("reservation:") == seriesId || reservationItemIds[it.card.id] == seriesId ||
            localReservationIds[it.card.id] == seriesId || localReservationAliases[seriesId] == it.card.id
    }?.card
}

data class CloudStats(val follows: Int? = null, val fans: Int? = null, val likes: Int? = null, val signature: String = "")

internal fun validContentId(value: String): Boolean = value.matches(Regex("[0-9]{1,30}")) && value.any { it != '0' }
