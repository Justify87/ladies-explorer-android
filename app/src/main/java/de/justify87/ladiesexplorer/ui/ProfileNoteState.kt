package de.justify87.ladiesexplorer.ui

/** The last input wins: a read never overwrites a dirty draft, autosave writes it. */
internal data class NoteDraft(val saved: String?, val text: String) {
    val dirty: Boolean get() = text.takeUnless { it.isBlank() } != saved?.takeUnless { it.isBlank() }

    fun reconcile(persisted: String?): NoteDraft = if (!dirty) from(persisted) else copy(saved = persisted)

    fun edit(value: String): NoteDraft = copy(text = value)

    companion object {
        fun from(saved: String?) = NoteDraft(saved, saved.orEmpty())
    }
}

internal data class NoteEditorState(
    val draft: NoteDraft? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val readError: Boolean = false,
) {
    fun loaded(saved: String?) = copy(
        draft = draft?.reconcile(saved) ?: NoteDraft.from(saved),
        loading = false, error = if (readError) null else error, readError = false,
    )

    fun committed(note: String?) = NoteEditorState(draft = NoteDraft.from(note))

    fun canEdit() = draft != null && !loading && !readError
}

internal fun Map<Long, NoteEditorState>.updateNote(
    owner: Long,
    change: (NoteEditorState) -> NoteEditorState,
): Map<Long, NoteEditorState> = this + (owner to change(this[owner] ?: NoteEditorState()))

internal fun Map<Long, NoteEditorState>.dirtyOwners(vararg owners: Long): List<Long> =
    owners.distinct().filter { this[it]?.draft?.dirty == true }

internal data class NoteEditorActions(
    val load: suspend (Long, Long) -> Unit,
    val edit: (Long, Long, String) -> Unit,
)

/** Callbacks carry the rendered owner and context. */
internal fun NoteEditorActions.boundTo(
    profile: ProfileReadModel?,
    isCurrent: (ProfileReadModel) -> Boolean,
): NoteEditorActions {
    fun admitted(owner: Long, listing: Long) = profile != null &&
        profile.identity.personId == owner && profile.profile.listingId == listing && isCurrent(profile)
    return NoteEditorActions(
        load = { listing, owner -> if (admitted(owner, listing)) load(listing, owner) },
        edit = { listing, owner, value -> if (admitted(owner, listing)) edit(listing, owner, value) },
    )
}

internal class NoteReadTickets {
    private var next = 0L
    private val tickets = mutableMapOf<Long, Long>()

    fun invalidate(owner: Long): Long = (++next).also { tickets[owner] = it }
    fun isCurrent(owner: Long, ticket: Long): Boolean = tickets[owner] == ticket
    fun clear() = tickets.clear()
}
