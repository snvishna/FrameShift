package io.github.snvishna.frameshift.data.storage

/** What [StorageBudget.enforce] removed. */
data class EvictionReport(
    val removedCount: Int = 0,
    val freedBytes: Long = 0L,
    /** Starred photos alone use more than the limit, so it could not be met. */
    val overLimitByFavorites: Boolean = false
) {
    val isEmpty: Boolean get() = removedCount == 0 && !overLimitByFavorites
}

/**
 * Keeps photos FrameShift owns under the user's storage limit. Called after every import.
 * The 4.0 foundation is a no-op; the limit and eviction policy are implemented separately.
 */
open class StorageBudget {
    open suspend fun enforce(): EvictionReport = EvictionReport()
}
