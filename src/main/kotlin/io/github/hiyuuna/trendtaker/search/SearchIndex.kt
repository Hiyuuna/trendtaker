package io.github.hiyuuna.trendtaker.search

import org.apache.lucene.analysis.standard.StandardAnalyzer
import org.apache.lucene.document.Document
import org.apache.lucene.document.FeatureField
import org.apache.lucene.document.Field
import org.apache.lucene.document.StoredField
import org.apache.lucene.document.StringField
import org.apache.lucene.document.TextField
import org.apache.lucene.index.DirectoryReader
import org.apache.lucene.index.IndexWriter
import org.apache.lucene.index.IndexWriterConfig
import org.apache.lucene.index.Term
import org.apache.lucene.search.BooleanClause.Occur
import org.apache.lucene.search.BooleanQuery
import org.apache.lucene.search.BoostQuery
import org.apache.lucene.search.IndexSearcher
import org.apache.lucene.search.Query
import org.apache.lucene.search.TermQuery
import org.apache.lucene.store.ByteBuffersDirectory
import org.apache.lucene.util.QueryBuilder
import org.springframework.stereotype.Component

data class SearchDoc(
    val id: Long,
    val fullName: String,
    val htmlUrl: String,
    val description: String?,
    val language: String?,
    val topics: List<String>,
    val stars: Int,
    val gained: Int,
)

@Component
class SearchIndex {

    private val analyzer = StandardAnalyzer()

    @Volatile
    private var searcher: IndexSearcher? = null

    fun rebuild(docs: List<SearchDoc>) {
        val directory = ByteBuffersDirectory()
        IndexWriter(directory, IndexWriterConfig(analyzer)).use { writer ->
            docs.forEach { writer.addDocument(toDocument(it)) }
        }
        searcher = IndexSearcher(DirectoryReader.open(directory))
    }

    fun search(text: String, limit: Int, language: String? = null, trendWeight: Float = 1f): List<SearchItem> {
        val current = searcher ?: return emptyList()
        val textQuery = textQuery(text) ?: return emptyList()

        val query = BooleanQuery.Builder().add(textQuery, Occur.MUST)
        if (trendWeight > 0f) {
            query.add(FeatureField.newSaturationQuery(FEATURES, GAINED, trendWeight, GAINED_PIVOT), Occur.SHOULD)
        }
        if (!language.isNullOrBlank()) {
            query.add(TermQuery(Term(LANGUAGE, language.lowercase())), Occur.FILTER)
        }

        val stored = current.storedFields()
        return current.search(query.build(), limit).scoreDocs.mapIndexed { index, hit ->
            val doc = stored.document(hit.doc)
            SearchItem(
                rank = index + 1,
                fullName = doc.get(FULL_NAME),
                htmlUrl = doc.get(HTML_URL),
                description = doc.get(DESCRIPTION),
                language = doc.get(LANGUAGE_DISPLAY),
                stars = doc.getField(STARS).numericValue().toInt(),
                gained = doc.getField(GAINED_STORED).numericValue().toInt(),
                score = hit.score,
                topics = doc.getValues(TOPICS_STORED).toList(),
            )
        }
    }

    private fun textQuery(text: String): Query? {
        val builder = QueryBuilder(analyzer)
        val fields = listOf(NAME to 3f, TOPICS to 2f, DESCRIPTION to 1f)
        val clauses = fields.mapNotNull { (field, boost) ->
            builder.createBooleanQuery(field, text)?.let { BoostQuery(it, boost) }
        }
        if (clauses.isEmpty()) return null
        return BooleanQuery.Builder().apply { clauses.forEach { add(it, Occur.SHOULD) } }.build()
    }

    private fun toDocument(repo: SearchDoc) = Document().apply {
        add(StringField(ID, repo.id.toString(), Field.Store.YES))
        add(TextField(NAME, splitName(repo.fullName), Field.Store.NO))
        add(StoredField(FULL_NAME, repo.fullName))
        add(StoredField(HTML_URL, repo.htmlUrl))
        repo.description?.let { add(TextField(DESCRIPTION, it, Field.Store.YES)) }
        add(TextField(TOPICS, repo.topics.joinToString(" ") { splitName(it) }, Field.Store.NO))
        repo.topics.forEach { add(StoredField(TOPICS_STORED, it)) }
        repo.language?.let {
            add(StringField(LANGUAGE, it.lowercase(), Field.Store.NO))
            add(StoredField(LANGUAGE_DISPLAY, it))
        }
        add(StoredField(STARS, repo.stars))
        add(StoredField(GAINED_STORED, repo.gained))
        add(FeatureField(FEATURES, GAINED, repo.gained.coerceAtLeast(0) + 1f))
    }

    private fun splitName(name: String) = name.replace(SEPARATORS, " ")

    companion object {
        private val SEPARATORS = Regex("[/._-]")
        private const val ID = "id"
        private const val NAME = "name"
        private const val FULL_NAME = "fullName"
        private const val HTML_URL = "htmlUrl"
        private const val DESCRIPTION = "description"
        private const val TOPICS = "topics"
        private const val TOPICS_STORED = "topicsStored"
        private const val LANGUAGE = "language"
        private const val LANGUAGE_DISPLAY = "languageDisplay"
        private const val STARS = "stars"
        private const val GAINED_STORED = "gained"
        private const val FEATURES = "features"
        private const val GAINED = "gained"
        private const val GAINED_PIVOT = 100f
    }
}
