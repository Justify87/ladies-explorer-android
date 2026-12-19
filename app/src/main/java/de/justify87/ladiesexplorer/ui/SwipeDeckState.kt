package de.justify87.ladiesexplorer.ui

import de.justify87.ladiesexplorer.core.DiscoveryCard
import de.justify87.ladiesexplorer.core.DiscoveryVisibility
import de.justify87.ladiesexplorer.core.Preference

internal fun DiscoveryVisibility.allows(preference: Preference): Boolean = when (this) {
    DiscoveryVisibility.UNRATED -> preference == Preference.NONE
    DiscoveryVisibility.LIKED_OR_FAVORITE -> preference == Preference.LIKE || preference == Preference.FAVORITE
    DiscoveryVisibility.ALL -> preference != Preference.DISLIKE
}

/** The executed run owns membership and filtering; the deck only traverses. */
internal data class SwipeStep(
    val listingId: Long,
    val personId: Long,
    val before: Preference? = null,
    val after: Preference? = null,
    val undoable: Boolean = true,
    val presentation: SwipePresentation? = null,
    val explicitEntry: Boolean = false,
)

internal class SwipeSession {
    private val history = mutableListOf<SwipeStep>()
    private val skippedIds = mutableSetOf<Long>()
    private var restoredListingId: Long? = null
    private var explicitStart: Pair<Long, Long>? = null
    private var restoredPosition: SwipePresentation? = null
    private val mergedOwners = mutableMapOf<Long, Long>()
    val last: SwipeStep? get() = history.lastOrNull()?.takeIf { it.undoable }
    private fun canonicalOwner(personId: Long): Long {
        var owner = personId
        while (mergedOwners.containsKey(owner)) owner = mergedOwners.getValue(owner)
        return owner
    }
    val excludedPeople: List<Long> get() = history.map { canonicalOwner(it.personId) }.distinct()

    /** Undo steps bound to an old owner cannot mutate the merged person. */
    fun reconcileMerge(source: Long, target: Long, preferredListing: Long?) {
        val affected = history.indices.filter { canonicalOwner(history[it].personId) in setOf(source, target) }
        affected.forEach { history[it] = history[it].copy(undoable = false, presentation = null) }
        if (restoredPosition?.ownerId in setOf(source, target)) restoredPosition = null
        mergedOwners[source] = target
        explicitStart = explicitStart?.let { (listing, owner) ->
            if (owner == source) (listing to target).takeIf { preferredListing == listing }
            else listing to owner
        }
        if (preferredListing != null) restoredListingId = preferredListing
    }

    fun focus(cards: List<DiscoveryCard>, listingId: Long, ownerId: Long): Boolean {
        if (cards.none { it.listingId == listingId && it.personId == ownerId }) return false
        explicitStart = listingId to ownerId
        restoredListingId = null
        restoredPosition = null
        return true
    }

    fun skip(listingId: Long, ownerId: Long, presentation: SwipePresentation? = null) =
        visit(SwipeStep(listingId, ownerId, presentation = presentation))

    fun visit(step: SwipeStep) {
        // Clearing a preference is a local user-state mutation, never deck traversal.
        if (step.after == Preference.NONE) return
        if (step.before == null && step.after == null) skippedIds.add(step.listingId)
        history.add(step.copy(explicitEntry = explicitStart == (step.listingId to step.personId)))
        explicitStart = null
        // Bound presentation history without changing traversal/undo.
        val old = history.lastIndex - 16
        if (old >= 0) history[old] = history[old].copy(presentation = null)
        restoredListingId = null
        restoredPosition = null
    }

    fun undo(step: SwipeStep) {
        if (last != step) return
        history.removeAt(history.lastIndex)
        if (step.before == null && step.after == null &&
            history.none { it.listingId == step.listingId && it.before == null && it.after == null }) {
            skippedIds.remove(step.listingId)
        }
        restoredListingId = step.listingId
        explicitStart = if (step.explicitEntry) step.listingId to step.personId else null
        restoredPosition = step.presentation?.takeIf { it.listingId == step.listingId && it.ownerId == step.personId }
    }

    fun restoredPresentation(card: DiscoveryCard?): SwipePresentation? {
        val position = restoredPosition ?: return null
        // Called only for a successful projection (including an empty result).
        if (card == null || card.listingId != position.listingId || card.personId != position.ownerId) {
            restoredPosition = null
            return null
        }
        return position
    }

    fun consumePresentation(position: SwipePresentation) {
        if (restoredPosition == position) restoredPosition = null
    }

    fun reset() {
        history.clear()
        skippedIds.clear()
        explicitStart = null
        mergedOwners.clear()
        restoredListingId = null
        restoredPosition = null
    }

    fun queue(
        cards: List<DiscoveryCard>,
        visibility: DiscoveryVisibility = DiscoveryVisibility.ALL,
    ): List<DiscoveryCard> {
        val people = excludedPeople.toHashSet()
        val listings = history.mapTo(hashSetOf()) { it.listingId } + skippedIds
        cards.filter { it.listingId in listings }.forEach { people.add(it.personId) }
        val eligible = cards.filter {
            it.personId !in people && it.listingId !in listings && visibility.allows(it.preference)
        }
        // Undo restores the just-visited listing even if a later refresh changed ordering.
        val restored = eligible.firstOrNull { it.listingId == restoredListingId }
        // An explicit open is not a visit, and may target a previously traversed card.
        // It is still restricted to the current membership and exact owner.
        val focused = cards.firstOrNull {
            explicitStart == (it.listingId to it.personId) && visibility.allows(it.preference)
        }
        if (focused == null) explicitStart = null
        return (listOfNotNull(focused, restored) + eligible).distinctBy { it.personId }
    }
}

internal const val SWIPE_WINDOW_SIZE = 6

internal fun swipeReadWindow(cards: List<DiscoveryCard>): List<DiscoveryCard> = cards.take(SWIPE_WINDOW_SIZE)

internal fun matchesSwipeCard(card: DiscoveryCard, profile: ProfileReadModel): Boolean =
    profile.profile.listingId == card.listingId &&
        profile.identity.personId == card.personId &&
        profile.person.personId == card.personId

internal fun currentSwipeProfileCard(
    state: DiscoverUiState,
    searchLoading: Boolean,
    profile: ProfileReadModel,
): DiscoveryCard? {
    if (state.busy || state.loading || searchLoading) return null
    return state.cards.firstOrNull()?.takeIf {
        matchesSwipeCard(it, profile) && it.preference == profile.person.preference
    }
}
