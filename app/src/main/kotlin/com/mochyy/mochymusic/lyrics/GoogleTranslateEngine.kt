// translation that needs no api key and no account, using the endpoint the google translate web widget calls, it's undocumented so every failure degrades to no translation, the response is a nested array parsed by position and long requests get truncated so lines are sent in batches

package com.mochyy.mochymusic.lyrics

import io.ktor.client.HttpClient
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonArray

object GoogleTranslateEngine {

    // lines are joined with this before being sent so one request covers many lines, a plain newline isn't safe because the translator re-flows it and every translation lands on the wrong lyric, this marker reads as ordinary punctuation and survives the round trip
    private const val LineMarker = "\n@@@\n"

    /** Kept well under the point where the endpoint starts truncating. */
    private const val BatchCharBudget = 1_500

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val client by lazy {
        HttpClient(OkHttp) {
            engine { preconfigured = com.mochyy.mochymusic.utils.AppProxy.sharedClient }
            expectSuccess = false
            install(HttpTimeout) {
                requestTimeoutMillis = 15_000
                connectTimeoutMillis = 10_000
                socketTimeoutMillis = 15_000
            }
        }
    }

    // translates the lines into the target language keeping order and count, null if anything goes wrong so the caller leaves lyrics untranslated, since a misaligned translation puts the wrong words under the wrong line
    suspend fun translate(
        lines: List<String>,
        targetLanguage: String,
        sourceLanguage: String = "auto",
    ): List<String>? = withContext(Dispatchers.IO) {
        if (lines.isEmpty() || targetLanguage.isBlank()) return@withContext null

        val out = ArrayList<String>(lines.size)
        var batch = ArrayList<String>()
        var budget = 0

        suspend fun flush(): Boolean {
            if (batch.isEmpty()) return true
            // a batch can come back with the markers mangled which used to throw away the whole song's translation, so fall back to asking line by line for that batch only, slower but it can't misalign
            val translated = translateBatch(batch, targetLanguage, sourceLanguage)
                ?: translateLineByLine(batch, targetLanguage, sourceLanguage)
                ?: return false
            out += translated
            batch = ArrayList()
            budget = 0
            return true
        }

        for (line in lines) {
            if (budget + line.length > BatchCharBudget && batch.isNotEmpty()) {
                if (!flush()) return@withContext null
            }
            batch.add(line)
            budget += line.length + LineMarker.length
        }
        if (!flush()) return@withContext null

        // only hand back a result that lines up one for one with what went in, anything else would put translations under the wrong lyrics
        if (out.size == lines.size) out else null
    }

    private suspend fun translateLineByLine(
        lines: List<String>,
        targetLanguage: String,
        sourceLanguage: String,
    ): List<String>? = coroutineScope {
        val gate = Semaphore(LineByLineParallelism)
        lines.map { line ->
            async { gate.withPermit { translateBatch(listOf(line), targetLanguage, sourceLanguage)?.single() } }
        }.awaitAll().let { results ->
            // A single line that still fails keeps its original text rather than sinking the rest.
            results.mapIndexed { index, translated -> translated ?: lines[index] }
                .takeIf { results.any { it != null } }
        }
    }

    private const val LineByLineParallelism = 4

    private suspend fun translateBatch(
        lines: List<String>,
        targetLanguage: String,
        sourceLanguage: String,
    ): List<String>? {
        val payload = lines.joinToString(LineMarker)
        val body = runCatching {
            val response = client.get("https://translate.googleapis.com/translate_a/single") {
                parameter("client", "gtx")
                parameter("sl", sourceLanguage)
                parameter("tl", targetLanguage)
                parameter("dt", "t")
                parameter("q", payload)
            }
            if (response.status.value != 200) return null
            response.bodyAsText()
        }.getOrNull() ?: return null

        // the pieces of the translation are split arbitrarily so they're joined back together before being re-split on the marker, not assumed to be one segment per line
        val joined = runCatching {
            val root = json.parseToJsonElement(body).jsonArray
            val segments = root.getOrNull(0) as? JsonArray ?: return null
            buildString {
                for (segment in segments) {
                    val piece = (segment as? JsonArray)?.getOrNull(0) as? JsonPrimitive ?: continue
                    append(piece.content)
                }
            }
        }.getOrNull() ?: return null

        val parts = joined.split(Regex("\\s*@@@\\s*")).map { it.trim() }
        return if (parts.size == lines.size) parts else null
    }
}
