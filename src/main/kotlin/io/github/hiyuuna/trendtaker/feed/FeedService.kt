package io.github.hiyuuna.trendtaker.feed

import io.github.hiyuuna.trendtaker.trend.TrendPeriod
import io.github.hiyuuna.trendtaker.trend.TrendResponse
import io.github.hiyuuna.trendtaker.trend.TrendService
import io.github.hiyuuna.trendtaker.trend.TrendSort
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Service
import java.io.StringWriter
import java.net.URLEncoder
import java.text.NumberFormat
import java.time.LocalDate
import java.util.Locale
import javax.xml.stream.XMLOutputFactory
import javax.xml.stream.XMLStreamWriter

@Service
class FeedService(
    private val trendService: TrendService,
    @Value("\${trendtaker.public-url:https://trendtaker.dev}") publicUrl: String,
) {
    private val baseUrl = publicUrl.trimEnd('/')
    private val numberFormat = NumberFormat.getIntegerInstance(Locale.US)

    fun weekly(language: String? = null): String {
        val weeks = recentWeeks(language)
        val writer = StringWriter()
        val xml = XMLOutputFactory.newInstance().createXMLStreamWriter(writer)
        xml.writeStartDocument("UTF-8", "1.0")
        xml.writeStartElement("feed")
        xml.writeDefaultNamespace(ATOM)
        element(xml, "id", feedId(language))
        element(xml, "title", if (language == null) "trendtaker weekly" else "trendtaker weekly - $language")
        element(xml, "subtitle", "GitHub repositories that gained the most stars this week")
        element(xml, "updated", timestamp(weeks.firstOrNull()?.to ?: LocalDate.EPOCH))
        link(xml, "self", feedUrl(language))
        link(xml, "alternate", "$baseUrl/")
        xml.writeStartElement("author")
        element(xml, "name", "trendtaker")
        xml.writeEndElement()
        weeks.forEach { entry(xml, it, language) }
        xml.writeEndElement()
        xml.writeEndDocument()
        xml.close()
        return writer.toString()
    }

    private fun recentWeeks(language: String?): List<TrendResponse> {
        val weeks = mutableListOf<TrendResponse>()
        var date: LocalDate? = null
        repeat(WEEKS) {
            val week = trendService.trending(TOP, date, TrendPeriod.WEEK, TrendSort.GAINED, language)
            val to = week.to ?: return weeks
            val from = week.from ?: return weeks
            if (weeks.any { it.to == to }) return weeks
            if (week.items.isNotEmpty()) weeks.add(week)
            date = from
        }
        return weeks
    }

    private fun entry(xml: XMLStreamWriter, week: TrendResponse, language: String?) {
        xml.writeStartElement("entry")
        element(xml, "id", "${feedId(language)}:${week.to}")
        element(xml, "title", "Weekly trending ${week.from} to ${week.to}")
        element(xml, "updated", timestamp(week.to!!))
        link(xml, "alternate", "$baseUrl/")
        xml.writeStartElement("content")
        xml.writeAttribute("type", "html")
        xml.writeCharacters(html(week))
        xml.writeEndElement()
        xml.writeEndElement()
    }

    private fun html(week: TrendResponse): String = buildString {
        append("<ol>")
        week.items.forEach { item ->
            append("<li><a href=\"").append(escape(item.htmlUrl)).append("\">")
            append(escape(item.fullName)).append("</a> +")
            append(numberFormat.format(item.gained)).append(" stars (")
            append(numberFormat.format(item.stars)).append(" total)</li>")
        }
        append("</ol>")
    }

    private fun escape(text: String) = text
        .replace("&", "&amp;")
        .replace("<", "&lt;")
        .replace(">", "&gt;")
        .replace("\"", "&quot;")

    private fun element(xml: XMLStreamWriter, name: String, text: String) {
        xml.writeStartElement(name)
        xml.writeCharacters(text)
        xml.writeEndElement()
    }

    private fun link(xml: XMLStreamWriter, rel: String, href: String) {
        xml.writeEmptyElement("link")
        xml.writeAttribute("rel", rel)
        xml.writeAttribute("href", href)
    }

    private fun feedUrl(language: String?) =
        if (language == null) "$baseUrl/feed.xml"
        else "$baseUrl/feed.xml?language=${URLEncoder.encode(language, Charsets.UTF_8)}"

    private fun feedId(language: String?) = feedUrl(language)

    private fun timestamp(day: LocalDate) = "${day}T00:00:00Z"

    companion object {
        private const val ATOM = "http://www.w3.org/2005/Atom"
        private const val WEEKS = 4
        private const val TOP = 10
    }
}
