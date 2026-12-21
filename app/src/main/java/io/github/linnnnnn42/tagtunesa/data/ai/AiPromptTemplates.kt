package io.github.linnnnnn42.tagtunesa.data.ai

import io.github.linnnnnn42.tagtunesa.domain.MixSuggestions
import io.github.linnnnnn42.tagtunesa.domain.TagNameValidator
import java.security.MessageDigest

/** The system prompts the user may edit. [key] names one in storage and in exported files. */
enum class AiPromptId(val key: String) {
    /** Tags for songs, on the Songs pane and for the player's AI row. */
    SongTags("song_tags"),

    /** Sorting the library's songs into some of the tags. */
    TagSweep("tag_sweep"),

    /** Changes to the tag library, and the AI's check of them. */
    LibraryEdit("library_edit"),

    /** Combinations of tags to listen to. */
    Mix("mix"),
    ;

    companion object {
        fun fromKey(key: String): AiPromptId? = entries.firstOrNull { it.key == key }
    }
}

/** A value the app fills in where its [token] stands in a prompt. */
enum class PromptPlaceholder(val token: String) {
    /** The app language's name, in English. */
    Language("{language}"),

    /** How long a new tag's name may be. */
    NameLimit("{name_limit}"),

    /** How many combinations to suggest. */
    MixCount("{mix_count}"),
}

/** What a fixed part of a prompt holds; each kind has its own label in the editor. */
enum class FixedPromptKind {
    /** How the tags in the request are described. */
    TagList,

    /** How the target tags of a sweep are described. */
    Targets,

    /** The operations a library edit may use, and their JSON form. */
    Operations,

    /** How a combination picks songs, and its JSON form. */
    Combinations,

    /** That the tags chosen for a song are its complete set. */
    CompleteSet,

    /** How revisions and self-checks of a library edit are asked for. */
    Revisions,

    /** The JSON the app reads the answer from. */
    ReplyFormat,
}

/** A piece of a prompt. Pieces are joined with the [separator] of each but the first. */
sealed interface PromptPart {
    val separator: String

    /** Text the user may change; [factory] is the app's own. */
    data class Editable(val key: String, val factory: String, override val separator: String = "\n\n") : PromptPart

    /** Text the app relies on, which the user sees but can't change. */
    data class Fixed(val kind: FixedPromptKind, val text: String, override val separator: String = "\n\n") : PromptPart
}

/** A prompt as pieces, and the placeholders the app fills in for it. */
data class PromptTemplate(val id: AiPromptId, val parts: List<PromptPart>, val placeholders: List<PromptPlaceholder>) {
    val editable: List<PromptPart.Editable> get() = parts.filterIsInstance<PromptPart.Editable>()

    /** The prompt with [texts] (part key -> text) for the editable parts, placeholders as tokens. */
    fun assemble(texts: Map<String, String> = emptyMap()): String = buildString {
        parts.forEach { part ->
            val text = when (part) {
                is PromptPart.Editable -> AiPromptSet.normalize(texts[part.key] ?: part.factory)
                is PromptPart.Fixed -> part.text
            }
            if (text.isEmpty()) return@forEach
            if (isNotEmpty()) append(part.separator)
            append(text)
        }
    }

    /** [assemble]d, with the placeholders' tokens replaced by [values]. */
    fun render(texts: Map<String, String>, values: Map<PromptPlaceholder, String>): String =
        placeholders.fold(assemble(texts)) { text, p -> values[p]?.let { text.replace(p.token, it) } ?: text }
}

/** The app's own prompts, each split into the parts the user may edit and those it relies on. */
object AiPromptTemplates {
    const val ROLE = "role"
    const val RULES = "rules"

    private const val LIBRARIAN = "You help someone organize their personal music library with their own tags."

    private val tagListRules = """
        The user's tags come as a list. A tag may have parents (several are allowed), and a song
        carrying a tag also counts under all of the tag's ancestors. Tags marked "group": true
        only organize their sub-tags and can never be put on a song directly.
    """.trimIndent()

    private val songTags = PromptTemplate(
        AiPromptId.SongTags,
        listOf(
            PromptPart.Editable(ROLE, LIBRARIAN),
            PromptPart.Fixed(FixedPromptKind.TagList, tagListRules, separator = "\n"),
            PromptPart.Editable(
                RULES,
                """
                    For every song, choose the user's tags that fit it, judging from the information given
                    (title, artist, album, lyrics, cover, its current tags; some may be missing). Rules:
                    - Only use tag names from the list, written exactly as listed. Never invent tags.
                    - Never choose group tags.
                    - Prefer the most specific fitting tag; don't also choose its ancestors.
                    - Choose every tag that clearly fits, and none that is only a guess. An empty list is fine.
                """.trimIndent(),
            ),
            PromptPart.Fixed(
                FixedPromptKind.CompleteSet,
                """
                    - When current tags are given, include those that still fit: your list is the song's
                      complete set of tags.
                """.trimIndent(),
                separator = "\n",
            ),
            PromptPart.Fixed(
                FixedPromptKind.ReplyFormat,
                """
                    Reply with json only, one entry per song id, like:
                    {"songs": [{"id": 1, "tags": ["Tag A", "Tag B"]}, {"id": 2, "tags": []}]}
                """.trimIndent(),
            ),
        ),
        placeholders = emptyList(),
    )

    private val tagSweep = PromptTemplate(
        AiPromptId.TagSweep,
        listOf(
            PromptPart.Editable(ROLE, LIBRARIAN),
            PromptPart.Fixed(
                FixedPromptKind.Targets,
                """
                    You get some of the user's tags, the "targets", each with the tags above it ("parents"),
                    beside it ("siblings": other tags under the same parents) and below it ("children"), and
                    some songs the user has already given it ("examples"), which show what it means to them.
                    Siblings and children that are targets themselves are not repeated there: a target's
                    "parents" show where it sits among the others. Then a list of songs.
                """.trimIndent(),
                separator = "\n",
            ),
            PromptPart.Editable(
                RULES,
                """
                    Sort the songs into the targets, judging from the information given (title, artist,
                    album, lyrics, their current tags; some may be missing). Rules:
                    - Only use target names, written exactly as listed. Never other tags.
                    - Go by what each target means to this user: its examples and its place among the other
                      tags.
                    - Choose the most specific target that fits: when a target and one of its descendants
                      both fit, choose only the descendant. Choose a broader target only when the song fits
                      it but none of the targets below it.
                    - A song may get several targets when each clearly fits (a song in two languages, say).
                    - Choose only clear fits. Leave out a song that only fits a tag that is not a target, and
                      any song you are unsure about.
                    - Never choose a target the song already has, or one below which its current tags are.
                """.trimIndent(),
            ),
            PromptPart.Fixed(
                FixedPromptKind.ReplyFormat,
                """
                    Reply with json only, only the songs that get a target, like:
                    {"songs": [{"id": 3, "tags": ["Target A"]}, {"id": 17, "tags": ["Target B", "Target C"]}]}
                """.trimIndent(),
            ),
        ),
        placeholders = emptyList(),
    )

    private val libraryEdit = PromptTemplate(
        AiPromptId.LibraryEdit,
        listOf(
            PromptPart.Editable(ROLE, LIBRARIAN),
            PromptPart.Fixed(
                FixedPromptKind.TagList,
                tagListRules + "\n" + "Each tag's \"songs\" is how many songs carry it directly.",
                separator = "\n",
            ),
            PromptPart.Fixed(
                FixedPromptKind.Operations,
                """
                    The user says how they want their tag library changed, or leaves it to you. Propose
                    operations on the library. They are applied in order, and each one sees the result of
                    the ones before it (a tag created or renamed earlier is referred to by its new name):
                    - {"op": "create", "name": "...", "group": false, "parents": [...], "children": [...]}
                      A new tag under "parents" (existing or earlier new tags; may be empty). "children":
                      existing tags to put under it. "group": true for a tag that only organizes sub-tags.
                    - {"op": "rename", "tag": "...", "to": "..."}
                    - {"op": "delete", "tag": "..."} Songs lose the tag; its sub-tags stay.
                    - {"op": "merge", "tags": [...], "into": "..."} The tags become one: their songs and
                      sub-tags go to "into", an existing tag (it may be one of "tags") or a new name. Only
                      for tags that mean the same or nearly the same.
                    - {"op": "move", "tag": "...", "add_parents": [...], "remove_parents": [...]} Puts the
                      tag under other tags or takes it out from under them.
                    - {"op": "split", "tag": "...", "into": [{"name": "...", "songs": [song ids]}, ...], "keep_as_group": true}
                      For a plain tag that lumps different things together: its songs are shared out among
                      the "into" tags (existing plain tags or new names), each listing the ids of the songs
                      (from "songs") that go to it; a song may go to several. Songs given to none lose the
                      tag. With "keep_as_group": true the tag becomes a group holding the new tags;
                      otherwise it is deleted and the new tags take its place. Only possible when the songs'
                      tags are given; give every song carrying the tag somewhere to go unless it really
                      fits none.
                    Every operation has "reason": one short sentence in {language} saying why.
                """.trimIndent(),
            ),
            PromptPart.Editable(
                RULES,
                """
                    Rules:
                    - Do what the user asks, and only that. Without a request, suggest the changes that help
                      most: missing tags, duplicates, a clearer tree, tags hardly anyone uses. Keep what works.
                    - With few or no tags, build a complete tag system: about 10 to 30 tags, groups such as
                      by language, genre, mood or occasion with concrete tags under them.
                    - Refer to tags by their exact names. New names are short (under
                      {name_limit} characters, no emoji) and in the language the existing
                      tags use; if there are none, in {language}.
                    - To move a tag into a new group, create the group without "children", then move the
                      tag with "add_parents" and "remove_parents" in one operation. Use "children" of create
                      only when the tags should also stay where they are.
                    - Change each tag's place at most once, and never propose operations that undo or
                      contradict each other. To give a tag a better name, rename it; don't create a new tag
                      to replace it.
                    - At most 30 operations. An empty list is fine when nothing should change.
                """.trimIndent(),
            ),
            PromptPart.Fixed(
                FixedPromptKind.Revisions,
                """
                    - When "previousProposal" and "feedback" are given, revise the proposal as the feedback
                      says and reply with the complete new list. "resultOfPreviousProposal" shows the tags as
                      they would be after it, and "problems" what went wrong; fix those too.
                    - When "yourProposal", "result" and "problems" are given, you are checking your own
                      proposal: "result" is the library after applying it, "problems" lists operations that
                      could not be applied and odd outcomes. Reply with the complete corrected list, keeping
                      what was right; leave a problem as it is only when it is really what the user wants.
                """.trimIndent(),
                separator = "\n",
            ),
            PromptPart.Fixed(
                FixedPromptKind.ReplyFormat,
                """
                    Reply with json only, like:
                    {"operations": [{"op": "create", "name": "By mood", "group": true, "parents": [], "children": [], "reason": "..."},
                                    {"op": "merge", "tags": ["Rock", "Rock music"], "into": "Rock", "reason": "..."}]}
                """.trimIndent(),
            ),
        ),
        placeholders = listOf(PromptPlaceholder.Language, PromptPlaceholder.NameLimit),
    )

    private val mix = PromptTemplate(
        AiPromptId.Mix,
        listOf(
            PromptPart.Editable(
                ROLE,
                """
                    You help someone choose what to listen to from their personal music library, which they
                    organize with their own tags.
                """.trimIndent(),
            ),
            PromptPart.Fixed(
                FixedPromptKind.TagList,
                """
                    The tags come as a list. Each has a "name"; "parents" (a tag may have several), and a
                    song under a tag also counts under all of the tag's ancestors; "group": true for a tag
                    that only organizes its sub-tags; "songs": how many songs count under it, its sub-tags'
                    songs included; "examples": songs carrying the tag itself (not through a sub-tag), as
                    "Title — Artist" (for a larger tag, only some of them). "librarySongs" is how many songs
                    the library has.
                """.trimIndent(),
            ),
            PromptPart.Fixed(
                FixedPromptKind.Combinations,
                """
                    A combination picks songs by tags:
                    - "include": the songs under any of these tags make up the list ("or");
                    - "require": a song must be under every one of these ("and"); with nothing in
                      "include", the whole library is where they come from;
                    - "exclude": songs under any of these are left out.
                    Each tag at most once, and at least one in "include" or "require".
                """.trimIndent(),
            ),
            PromptPart.Editable(
                RULES,
                """
                    Suggest {mix_count} combinations worth listening to: for the user's request
                    ("userRequest") when there is one, otherwise from what the library holds. Rules:
                    - Only the user's tags, written exactly as listed. Never invent tags.
                    - Go by what each tag means to this user: its examples and its place in the tree.
                    - Each combination should give a fair number of songs, and they should differ clearly
                      from each other and from those in "alreadySuggested" (when given): don't repeat those
                      or make small variations of them.
                    - "name": a short name in {language}, like a playlist title (under 20 characters).
                    - "reason": one short sentence in {language} saying why it is worth listening to.
                """.trimIndent(),
            ),
            PromptPart.Fixed(
                FixedPromptKind.ReplyFormat,
                """
                    Reply with json only, like:
                    {"mixes": [{"name": "...", "include": ["Tag A"], "require": [], "exclude": ["Tag B"], "reason": "..."}]}
                """.trimIndent(),
            ),
        ),
        placeholders = listOf(PromptPlaceholder.Language, PromptPlaceholder.MixCount),
    )

    fun of(id: AiPromptId): PromptTemplate = when (id) {
        AiPromptId.SongTags -> songTags
        AiPromptId.TagSweep -> tagSweep
        AiPromptId.LibraryEdit -> libraryEdit
        AiPromptId.Mix -> mix
    }

    /**
     * The values of the placeholders, for a request in [language] (the app language, in English)
     * asking for [mixCount] combinations.
     */
    fun values(language: String, mixCount: Int = MixSuggestions.DEFAULT_COUNT): Map<PromptPlaceholder, String> = mapOf(
        PromptPlaceholder.Language to language,
        PromptPlaceholder.NameLimit to TagNameValidator.LENGTH_LIMIT.toString(),
        PromptPlaceholder.MixCount to mixCount.toString(),
    )
}

/**
 * The user's own texts for the editable parts of the prompts: prompt -> part key -> text. Only
 * the parts that differ from the app's are kept, so a prompt is customised exactly when it has
 * any; an app update that changes a factory text changes it for everyone who kept it.
 */
class AiPromptSet private constructor(val custom: Map<AiPromptId, Map<String, String>>) {
    /** The text of one editable part: the user's, or the factory one. */
    fun text(id: AiPromptId, key: String): String =
        custom[id]?.get(key) ?: AiPromptTemplates.of(id).editable.first { it.key == key }.factory

    /** Part key -> text, for every editable part of [id]. */
    fun texts(id: AiPromptId): Map<String, String> =
        AiPromptTemplates.of(id).editable.associate { it.key to text(id, it.key) }

    fun isCustom(id: AiPromptId): Boolean = id in custom

    val anyCustom: Boolean get() = custom.isNotEmpty()

    /** The system prompt for [id], with the placeholders filled in for [language] and [mixCount]. */
    fun system(id: AiPromptId, language: String = "", mixCount: Int = MixSuggestions.DEFAULT_COUNT): String =
        AiPromptTemplates.of(id).render(custom[id].orEmpty(), AiPromptTemplates.values(language, mixCount))

    /**
     * Fingerprint of [id]'s editable texts: empty while it is the factory prompt, so answers kept
     * from before it could be edited stay valid; otherwise a hash of the user's texts.
     */
    fun fingerprint(id: AiPromptId): String {
        val texts = custom[id] ?: return ""
        val text = texts.toSortedMap().entries.joinToString("\u0000") { (k, v) -> "$k=$v" }
        return MessageDigest.getInstance("SHA-1").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    /** With [id]'s editable parts set to [texts]; parts left out keep the factory text. */
    fun with(id: AiPromptId, texts: Map<String, String>): AiPromptSet {
        val parts = customParts(id, texts)
        return AiPromptSet(if (parts.isEmpty()) custom - id else custom + (id to parts))
    }

    fun without(id: AiPromptId): AiPromptSet = AiPromptSet(custom - id)

    override fun equals(other: Any?): Boolean = other is AiPromptSet && other.custom == custom

    override fun hashCode(): Int = custom.hashCode()

    override fun toString(): String = "AiPromptSet(${custom.keys})"

    companion object {
        val Factory = AiPromptSet(emptyMap())

        /** A set from stored or imported texts; unknown parts are left out, as are factory texts. */
        fun of(texts: Map<AiPromptId, Map<String, String>>): AiPromptSet =
            texts.entries.fold(Factory) { set, (id, parts) -> set.with(id, parts) }

        /**
         * How long one editable part may be, in characters. The parts are kept with the settings,
         * sent with every request and held in the editor's saved state, so they stay small; the
         * editor and imports keep to it, and longer text is cut here as a last guard.
         */
        const val MAX_PART_LENGTH = 20_000

        /**
         * The parts of [texts] that differ from [id]'s factory texts, normalized and at most
         * [MAX_PART_LENGTH] long. Unknown part keys are dropped.
         */
        fun customParts(id: AiPromptId, texts: Map<String, String>): Map<String, String> =
            AiPromptTemplates.of(id).editable.mapNotNull { part ->
                val text = texts[part.key]?.let { normalize(it.take(MAX_PART_LENGTH)) } ?: return@mapNotNull null
                if (text == part.factory) null else part.key to text
            }.toMap()

        /** Unix line ends, no trailing spaces at line ends, no blank lines around. */
        fun normalize(text: String): String =
            text.replace("\r\n", "\n").replace('\r', '\n')
                .lines().joinToString("\n") { it.trimEnd() }
                .trim('\n')
    }
}
