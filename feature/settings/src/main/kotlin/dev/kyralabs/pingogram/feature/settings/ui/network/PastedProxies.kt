package dev.kyralabs.pingogram.feature.settings.ui.network

import dev.kyralabs.pingogram.core.common.result.DomainError
import dev.kyralabs.pingogram.core.common.result.Outcome
import dev.kyralabs.pingogram.core.domain.model.LinkTarget
import dev.kyralabs.pingogram.core.domain.model.Proxy
import dev.kyralabs.pingogram.core.domain.repository.LinkRepository
import dev.kyralabs.pingogram.core.domain.repository.ProxyRepository

/** What "Paste proxies" did: [added] proxies added, [known] already listed, and the first [error], if any. */
internal data class PastedProxies(
    val added: Int,
    val known: Int,
    val error: DomainError?,
)

/**
 * Reads each of [links] with TDLib ([LinkRepository.resolve], which reads a proxy link without asking Telegram) and
 * adds the proxies not in [listed], one after another, connecting through none of them. A link that names no proxy is
 * skipped; one that fails does not stop the others.
 */
internal suspend fun pasteProxies(
    links: List<String>,
    listed: Set<Proxy>,
    linkRepository: LinkRepository,
    proxyRepository: ProxyRepository,
): PastedProxies {
    val seen = listed.toMutableSet()
    var added = 0
    var known = 0
    var error: DomainError? = null
    links.forEach { link ->
        val target = linkRepository.resolve(link)
        if (target is Outcome.Failure) error = error ?: target.error
        val proxy = ((target as? Outcome.Success)?.value as? LinkTarget.ProxyServer)?.proxy ?: return@forEach
        if (!seen.add(proxy)) {
            known++
            return@forEach
        }
        when (val outcome = proxyRepository.add(proxy, name = "", enable = false)) {
            is Outcome.Success -> added++
            is Outcome.Failure -> error = error ?: outcome.error
        }
    }
    return PastedProxies(added, known, error)
}
