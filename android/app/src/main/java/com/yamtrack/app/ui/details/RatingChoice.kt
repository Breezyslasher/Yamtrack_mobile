package com.yamtrack.app.ui.details

/**
 * Which sites' ratings to show: the account's choice ([serverSources], from
 * the server's preferences) when the server has it, else the phone's own
 * setting ([hiddenLocally], the sites turned off on this phone).
 */
class RatingChoice(
    val serverSources: List<String>?,
    private val hiddenLocally: Set<String>,
) {
    /** Whether the choice is the account's, shared with the web and other apps. */
    val fromServer: Boolean get() = serverSources != null

    fun shows(source: String?): Boolean =
        if (serverSources != null) source in serverSources else source !in hiddenLocally

    /** The sites the app knows that are shown, in settings order. */
    fun shownKnown(): List<Pair<String, String>> = RatingFormat.knownSources.filter { shows(it.first) }

    /** The one site shown, when only one is; its rating then goes in the header. */
    fun single(): String? =
        serverSources?.singleOrNull() ?: if (serverSources != null) null else shownKnown().singleOrNull()?.first

    /**
     * The account's new list from the known sites ticked in Settings, keeping
     * any site the server has that this app version doesn't list.
     */
    fun withKnownTicked(ticked: Set<String>): List<String> {
        val known = RatingFormat.knownSources.map { it.first }
        return serverSources.orEmpty().filter { it !in known } + known.filter { it in ticked }
    }
}
