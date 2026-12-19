package de.justify87.ladiesexplorer.ui

import de.justify87.ladiesexplorer.core.Preference

/** Native CAS owns persistence; the admitted deck owns traversal. */
internal suspend fun commitProfilePreference(
    listingId: Long,
    ownerId: Long,
    expected: Preference,
    preference: Preference,
    write: suspend (Long, Preference?, Preference) -> Preference,
    visit: (SwipeStep) -> Unit,
    fromSwipe: Boolean,
    presentation: SwipePresentation? = null,
    runId: Long? = null,
) {
    val previous = write(listingId, expected, preference)
    if (fromSwipe && preference != Preference.NONE)
        visit(SwipeStep(listingId, ownerId, previous, preference,
            presentation = presentation?.takeIf { it.matches(listingId, ownerId, runId) }))
}

/** Change session only after native CAS or skip-owner validation succeeds. */
internal suspend fun undoSwipeStep(
    step: SwipeStep,
    write: suspend (Long, Preference?, Preference) -> Preference,
    owner: suspend (Long) -> Long,
    undo: (SwipeStep) -> Unit,
) {
    check(step.undoable)
    val previous = step.before
    if (previous != null) {
        write(step.listingId, checkNotNull(step.after), previous)
    } else {
        check(owner(step.listingId) == step.personId) {
            "Personenzuordnung geändert; Undo nicht möglich. Deck zurücksetzen."
        }
    }
    undo(step)
}
