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

    fun weekly(language: String? = null, topic: String? = null): String {
        val weeks = recentWeeks(language, topic)
        val writer = StringWriter()
        val xml = XMLOutputFactory.newInstance().createXMLStreamWriter(writer)
        xml.writeStartDocument("UTF-8", "1.0")
        xml.writeStartElement("feed")
        xml.writeDefaultNamespace(ATOM)
        element(xml, "id", feedId(language, topic))
        element(xml, "title", listOfNotNull("trendtaker weekly", language, topic?.let { "#$it" }).joinToString(" - "))
        element(xml, "subtitle", "GitHub repositories that gained the most stars this week")
        element(xml, "updated", timestamp(weeks.firstOrNull()?.to ?: LocalDate.EPOCH))
        link(xml, "self", feedUrl(language, topic))
        link(xml, "alternate", "$baseUrl/")
        xml.writeStartElement("author")
        element(xml, "name", "trendtaker")
        xml.writeEndElement()
        weeks.forEach { entry(xml, it, language, topic) }
        xml.writeEndElement()
        xml.writeEndDocument()
        xml.close()
        return writer.toString()
    }

    // 토픽 피드는 주간 상위 100개 중 그 토픽이 붙은 리포만 남겨서 TOP개를 보여 준다.
    private fun recentWeeks(language: String?, topic: String?): List<TrendResponse> {
        val weeks = mutableListOf<TrendResponse>()
        var date: LocalDate? = null
        repeat(WEEKS) {
            val fetched = trendService.trending(if (topic == null) TOP else TrendService.MAX_LIMIT, date, TrendPeriod.WEEK, TrendSort.GAINED, language)
            val week = if (topic == null) fetched else fetched.copy(items = fetched.items.filter { topic in it.topics }.take(TOP))
            val to = week.to ?: return weeks
            val from = week.from ?: return weeks
            if (weeks.any { it.to == to }) return weeks
            if (week.items.isNotEmpty()) weeks.add(week)
            date = from
        }
        return weeks
    }

    private fun entry(xml: XMLStreamWriter, week: TrendResponse, language: String?, topic: String?) {
        xml.writeStartElement("entry")
        element(xml, "id", "${feedId(language, topic)}:${week.to}")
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

    private fun feedUrl(language: String?, topic: String? = null): String {
        val params = listOfNotNull(
            language?.let { "language=${URLEncoder.encode(it, Charsets.UTF_8)}" },
            topic?.let { "topic=${URLEncoder.encode(it, Charsets.UTF_8)}" },
        )
        return if (params.isEmpty()) "$baseUrl/feed.xml" else "$baseUrl/feed.xml?${params.joinToString("&")}"
    }

    private fun feedId(language: String?, topic: String? = null) = feedUrl(language, topic)

    private fun timestamp(day: LocalDate) = "${day}T00:00:00Z"

    companion object {
        private const val ATOM = "http://www.w3.org/2005/Atom"
        private const val WEEKS = 4
        private const val TOP = 10
    }
}
