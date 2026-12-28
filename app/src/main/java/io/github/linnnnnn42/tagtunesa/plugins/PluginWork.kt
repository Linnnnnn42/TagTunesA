package io.github.linnnnnn42.tagtunesa.plugins

/** Why a plugin or a list of plugins couldn't be had. */
enum class PluginFailure {
    BadLink,

    /** Only the address by http may work, which the user doesn't allow. */
    NeedsHttp,
    NoConnection,
    TimedOut,

    /** The server answered with an error, see [PluginProblem.status]. */
    ServerError,
    LocalAddress,
    TooLarge,

    /** A web page, such as the one that shows the file. */
    WebPage,
    NotPlugin,

    /** Not a list of plugins, where one was before. */
    NotList,

    /** What is found where a plugin came from is one for another platform now. */
    OtherPlatform,

    /** It came from a file and names no address, so no newer version can be looked for. */
    NoLink,
    KnownSource,

    /** The file couldn't be read. */
    Unreadable,

    /** It took too long to start, or too much memory. */
    EngineFailed,

    /** No room, say. */
    NotSaved,

    /** A mistake in the app, most likely. */
    Unforeseen,
}

/** What didn't work out; [name] is that of the plugin or source, or its address. */
data class PluginProblem(val name: String, val failure: PluginFailure, val status: Int? = null)

enum class PluginTask { Adding, Syncing, Installing, Updating }

/** What is being done about the plugins, or asked of the user; one thing at a time. */
sealed interface PluginWork {
    data object Idle : PluginWork

    /** [total] is 0 while there is nothing to count. */
    data class Running(val task: PluginTask, val done: Int = 0, val total: Int = 0) : PluginWork

    /** Whether to add this plugin, from [link] or a file, in the place of [replaced] if there is one for the platform. */
    data class ConfirmPlugin(val info: PluginInfo, val link: String?, val replaced: InstalledPlugin?) : PluginWork

    /** The link led to a list of [count] plugins: whether to add it as a source. */
    data class ConfirmSource(val name: String, val url: String, val count: Int) : PluginWork

    /** What a sync found, for the user to choose from. */
    data class ChooseOffers(
        /** Tells this sync from all others, those before the app was started again too. */
        val id: String,
        val offers: List<PluginOffer>,
        val problems: List<PluginProblem>,
    ) : PluginWork

    /** How it went, until the user has seen it. */
    data class Done(val result: PluginResult) : PluginWork
}

sealed interface PluginResult {
    data class Added(val platform: String, val isReplaced: Boolean) : PluginResult
    data class SourceAdded(val name: String) : PluginResult
    data class Failed(val problem: PluginProblem) : PluginResult

    /** Of a sync or an update; names of platforms. */
    data class Summary(
        val added: List<String> = emptyList(),
        val updated: List<String> = emptyList(),
        /** There was another plugin for the platform, which stays. */
        val kept: List<String> = emptyList(),
        /** How many had nothing newer. */
        val upToDate: Int = 0,
        /** They came from a file and name no address, so there was nowhere to look. */
        val withoutLink: List<String> = emptyList(),
        val problems: List<PluginProblem> = emptyList(),
    ) : PluginResult
}
