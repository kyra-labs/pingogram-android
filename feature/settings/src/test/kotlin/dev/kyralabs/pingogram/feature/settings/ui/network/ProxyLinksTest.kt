package dev.kyralabs.pingogram.feature.settings.ui.network

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class ProxyLinksTest {
    @Test
    fun `finds every kind of proxy link, in the order they appear`() {
        val text =
            """
            tg://proxy?server=a.example&port=443&secret=dd00
            https://t.me/socks?server=b.example&port=1080&user=u&pass=p
            t.me/proxy?server=c.example&port=443&secret=ee00
            http://telegram.me/proxy?server=d.example&port=443&secret=dd01
            TG://SOCKS?server=e.example&port=1080
            """.trimIndent()

        assertEquals(
            listOf(
                "tg://proxy?server=a.example&port=443&secret=dd00",
                "https://t.me/socks?server=b.example&port=1080&user=u&pass=p",
                "t.me/proxy?server=c.example&port=443&secret=ee00",
                "http://telegram.me/proxy?server=d.example&port=443&secret=dd01",
                "TG://SOCKS?server=e.example&port=1080",
            ),
            proxyLinks(text),
        )
    }

    @Test
    fun `leaves out the punctuation that ends a sentence, and repeats`() {
        val link = "t.me/proxy?server=a.example&port=443&secret=dd00"
        val text = "Use $link. Or ($link)!"

        assertEquals(listOf(link), proxyLinks(text))
    }

    @Test
    fun `finds nothing in other links and plain text`() {
        val text = "https://t.me/pingogram tg://resolve?domain=x t.me/proxy without a query, example.org/proxy?x=1"

        assertEquals(emptyList<String>(), proxyLinks(text))
    }
}
