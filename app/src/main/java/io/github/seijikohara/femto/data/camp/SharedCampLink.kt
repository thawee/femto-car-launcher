package io.github.seijikohara.femto.data.camp

import io.github.seijikohara.femto.data.places.MAX_RECEIVED_TEXT_LENGTH
import io.github.seijikohara.femto.data.places.capPlaceName
import kotlinx.coroutines.flow.first

/** More links than the camp panel can show at a glance; it bounds what another app can add. */
internal const val MAX_CAMP_LINKS = 30

internal enum class SharedLinkOutcome { ADDED, ALREADY_THERE, NO_LINK, FULL }

/**
 * Add the link another app shared: the first https address in [text], named by the words before it, else by [subject].
 * A link shared without either is kept without a name, and the camp panel names it. Both are another app's input, so
 * each is cut to [MAX_RECEIVED_TEXT_LENGTH].
 */
internal suspend fun CampStore.addShared(
    text: String,
    subject: String,
): SharedLinkOutcome {
    val body = text.take(MAX_RECEIVED_TEXT_LENGTH)
    val url = campLinkUrlOrNull(body) ?: return SharedLinkOutcome.NO_LINK
    val current = links.first()
    return when {
        current.any { it.url == url || (campMapIdOrNull(url) ?: return@any false) == campMapIdOrNull(it.url) } -> {
            SharedLinkOutcome.ALREADY_THERE
        }

        current.size >= MAX_CAMP_LINKS -> {
            SharedLinkOutcome.FULL
        }

        else -> {
            val name =
                sequenceOf(body.substringBefore(url), subject.take(MAX_RECEIVED_TEXT_LENGTH))
                    .map { it.replace(Blanks, " ").trim() }
                    .firstOrNull { it.isNotEmpty() }
                    .orEmpty()
            saveLink(id = null, name = capPlaceName(name), url = url)
            SharedLinkOutcome.ADDED
        }
    }
}

private val Blanks = Regex("""[\s\p{Cntrl}]+""")
