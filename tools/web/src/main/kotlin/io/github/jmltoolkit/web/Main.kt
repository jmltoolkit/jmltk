/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.web

import com.github.javaparser.JavaParser
import com.github.javaparser.JmlTkBuild
import com.github.javaparser.ParseResult
import com.github.javaparser.ParserConfiguration
import com.github.javaparser.ast.CompilationUnit
import com.github.javaparser.ast.Jmlish
import com.github.javaparser.ast.Node
import com.github.javaparser.metamodel.NodeMetaModel
import com.github.javaparser.metamodel.PropertyMetaModel
import com.github.javaparser.printer.DefaultPrettyPrinter
import com.github.javaparser.printer.configuration.DefaultPrinterConfiguration
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.html.*
import io.ktor.server.http.content.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.cancel
import io.ktor.utils.io.readAvailable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.html.*
import kotlinx.html.stream.createHTML
import java.io.ByteArrayOutputStream
import java.io.StringReader
import java.nio.charset.Charset

/** Version of the JML parser displayed by the playground. */
const val version = JmlTkBuild.PROJECT_VERSION

/** JML parser keys exposed by the playground, in canonical form. */
internal val SUPPORTED_JML_KEYS = listOf("key", "openjml", "esc", "rac")

/** Maximum AST nesting depth rendered by the playground. */
internal const val MAX_AST_DEPTH = 128

/** Default loopback host used when `JMLTK_WEB_HOST` is unset. */
internal const val DEFAULT_HOST = "127.0.0.1"

/** Default port used by the local development server. */
internal const val DEFAULT_PORT = 8000

/** Maximum accepted playground source size in UTF-8 bytes (1 MiB). */
internal const val MAX_INPUT_BYTES = 1024 * 1024

/** CodeMirror version shared by the JavaScript, clike mode and stylesheet CDN assets. */
internal const val CODEMIRROR_VERSION = "5.65.16"

/** Subresource integrity hash for the CodeMirror core script. */
internal const val CODEMIRROR_JS_SRI = "sha512-OeZ4Yrb/W7d2W4rAMOO0HQ9Ro/aWLtpW9BUSR2UOWnSV2hprXLkkYnnCGc9NeLUxxE4ZG7zN16UuT1Elqq8Opg=="

/** Subresource integrity hash for the CodeMirror clike mode script. */
internal const val CODEMIRROR_CLIKE_SRI = "sha512-jcF10R6LSoLddMx32eEitiBfJ8icHBobh0Z7fwVewrKmNBBGM0B09oG3yxxnkIYwilUsXBbIcRN5jfmc6vSt9g=="

/** Subresource integrity hash for the CodeMirror stylesheet. */
internal const val CODEMIRROR_CSS_SRI = "sha512-uf06llspW44/LZpHzHT6qBOIVODjWtv4MxCricRxkzvopAlSWnTf6hpZTFxuuZcuNE9CBQhqE0Seu1CoRk84nQ=="

/** Default Java/JML example shown in the editor when no source was submitted. */
private val DEFAULT_SOURCE =
    """
    public class JmlTest {
        /*@
            requires true;
            ensures true;
            assignable \strictly_nothing;
        */
        public void foo() {

        }
    }
    """.trimIndent()

/**
 * Starts the local JML parse playground, bound to [serverHost] and [DEFAULT_PORT].
 *
 * Example: `main()` serves the form at `http://127.0.0.1:8000`; set `JMLTK_WEB_HOST=0.0.0.0`
 * only when the server should intentionally be reachable from other machines.
 */
fun main() {
    embeddedServer(Netty, host = serverHost(), port = DEFAULT_PORT, watchPaths = listOf("classes", "resources")) {
        install(StatusPages) {
            exception<Throwable> { call, cause ->
                call.respondText(
                    "Internal server error: ${cause.message ?: cause::class.simpleName}",
                    ContentType.Text.Plain,
                    HttpStatusCode.InternalServerError,
                )
            }
        }
        routing {
            get("/") { renderPage() }
            post("parse") {
                val contentLength = call.request.headers[HttpHeaders.ContentLength]?.toLongOrNull()
                if (exceedsContentLengthLimit(contentLength)) {
                    call.respondRequestTooLarge()
                    return@post
                }
                val form =
                    readLimitedFormBody(
                        call.receiveChannel(),
                        maxBytes = MAX_INPUT_BYTES,
                        charset = call.request.contentCharset() ?: Charsets.UTF_8,
                    )
                when (form) {
                    FormBodyResult.TooLarge -> {
                        call.respondRequestTooLarge()
                        return@post
                    }

                    is FormBodyResult.Accepted -> renderPage(form.params)
                }
            }
            staticResources("assets", "assets")
        }
    }.start(wait = true)
}

/**
 * Returns the host the server binds to, defaulting to [DEFAULT_HOST].
 *
 * Example: `serverHost(mapOf("JMLTK_WEB_HOST" to "localhost"))` returns `"localhost"`, while an
 * unset or blank value returns `"127.0.0.1"`.
 */
internal fun serverHost(env: Map<String, String> = System.getenv()): String =
    env["JMLTK_WEB_HOST"]?.trim()?.takeIf { it.isNotEmpty() } ?: DEFAULT_HOST

/** Returns whether [depth] is within the renderable AST depth limit. */
internal fun astDepthWithinLimit(depth: Int, maxDepth: Int = MAX_AST_DEPTH): Boolean = depth <= maxDepth

/** Returns whether [input] exceeds [maxBytes] when encoded as UTF-8. */
internal fun exceedsInputLimit(input: String, maxBytes: Int = MAX_INPUT_BYTES): Boolean =
    input.toByteArray(Charsets.UTF_8).size > maxBytes

/** Returns whether a declared request `Content-Length` exceeds [maxBytes]. */
internal fun exceedsContentLengthLimit(contentLength: Long?, maxBytes: Int = MAX_INPUT_BYTES): Boolean =
    contentLength != null && contentLength > maxBytes

/** Outcome of reading and decoding a URL-encoded request body under a byte cap. */
internal sealed interface FormBodyResult {
    /** Decoded form parameters for a body within the configured limit. */
    data class Accepted(val params: Parameters) : FormBodyResult

    /** The request body exceeded the configured limit before fully reading it. */
    data object TooLarge : FormBodyResult
}

/**
 * Reads and decodes a URL-encoded form body from [channel], stopping as soon as more than
 * [maxBytes] raw bytes arrive instead of buffering the whole request.
 *
 * Example: `readLimitedFormBody(channel, maxBytes = MAX_INPUT_BYTES)` returns
 * [FormBodyResult.TooLarge] for an oversized chunked upload (no `Content-Length` header) and
 * only ever reads at most one byte beyond the limit plus the channel's internal read-ahead.
 */
internal suspend fun readLimitedFormBody(
    channel: ByteReadChannel,
    maxBytes: Int = MAX_INPUT_BYTES,
    charset: Charset = Charsets.UTF_8,
): FormBodyResult {
    require(maxBytes >= 0) { "maxBytes must be non-negative" }
    val out = ByteArrayOutputStream(minOf(maxBytes, 8192))
    val buffer = ByteArray(minOf(8192, maxBytes + 1).coerceAtLeast(1))
    while (true) {
        val toRead = minOf(buffer.size, maxBytes - out.size() + 1)
        val read = channel.readAvailable(buffer, 0, toRead)
        if (read == -1) break
        if (read == 0) continue
        if (out.size() + read > maxBytes) {
            channel.cancel()
            return FormBodyResult.TooLarge
        }
        out.write(buffer, 0, read)
    }
    val text = out.toByteArray().toString(charset)
    return FormBodyResult.Accepted(parseQueryString(text, decode = true))
}

private suspend fun ApplicationCall.respondRequestTooLarge() {
    respondText(
        "Request body too large; limit is $MAX_INPUT_BYTES bytes.",
        ContentType.Text.Plain,
        HttpStatusCode.PayloadTooLarge,
    )
}

/**
 * Builds a [ParserConfiguration] from the playground form parameters.
 *
 * Example: `buildParserConfiguration(parameters)` with `key=on` and `ESC=on` yields a single
 * key pass containing `["key", "esc"]`; a present `disableJml` parameter turns JML processing off.
 */
internal fun buildParserConfiguration(params: Parameters): ParserConfiguration {
    val selected =
        SUPPORTED_JML_KEYS.filter { key ->
            params.names().any { it.equals(key, ignoreCase = true) }
        }
    val config = ParserConfiguration()
    config.jmlKeys.clear()
    config.jmlKeys.add(selected)
    config.isProcessJml = params["disableJml"] == null
    return config
}

/**
 * Renders the playground form as an HTML fragment, preserving submitted [params] state.
 *
 * Example: `renderForm(parametersOf("key", "on"))` keeps the `KEY` checkbox checked and redraws
 * the submitted `input` text in the editor text area.
 */
internal fun renderForm(
    params: Parameters? = null,
    inputText: String? = params?.get("input"),
): String =
    createHTML().form(action = "/parse", method = FormMethod.post) {
        div {
            spectreCheckBox(
                name = "disableJml",
                checked = params.hasFlag("disableJml"),
                label = "Do not process JML",
            )
            span { +" Active keys: " }
            spectreCheckBox(name = "key", checked = params.hasFlag("key"), label = "KEY")
            spectreCheckBox(name = "openjml", checked = params.hasFlag("openjml"), label = "OpenJml")
            spectreCheckBox(name = "esc", checked = params.hasFlag("esc"), label = "ESC")
            spectreCheckBox(name = "rac", checked = params.hasFlag("rac"), label = "RAC")
            submitInput(classes = "btn btn-primary") { }
        }
        textArea {
            name = "input"
            id = "input"
            rows = "100"
            cols = "120"
            +(inputText ?: DEFAULT_SOURCE)
        }
    }

private fun Parameters?.hasFlag(name: String): Boolean =
    this?.names()?.any { it.equals(name, ignoreCase = true) } == true

/**
 * Renders the parse result panels as an HTML fragment.
 *
 * Example: a failed parse without a [CompilationUnit] renders the reported problems and a
 * "No AST" notice instead of throwing.
 */
internal fun renderResult(
    result: ParseResult<CompilationUnit>,
    config: ParserConfiguration? = null,
    durationNano: Long? = null,
    maxDepth: Int = MAX_AST_DEPTH,
): String =
    createHTML().div {
        accordion("Processing Information") {
            ul {
                if (config != null) {
                    li { +"Activated keys: ${config.jmlKeys}" }
                }
                if (durationNano != null) {
                    li { +"Parsing took: ${durationNano / 1000.0 / 1000.0} ms     " }
                }
                li { if (result.isSuccessful) +"Parsing was successful" else +"Parsing has errors" }
            }
        }

        accordion("Parse Issues (${result.problems.size})", isOpen = result.problems.isNotEmpty()) {
            if (result.problems.isNotEmpty()) {
                code {
                    pre {
                        result.problems.forEach {
                            +it.toString()
                            +"\n"
                        }
                    }
                }
            } else {
                +"No issues detected"
            }
        }

        result.result.ifPresent {
            val c = DefaultPrinterConfiguration()
            val v = DefaultPrettyPrinter(c)
            val pp = v.print(it)
            accordion("Pretty Printed") {
                code { pre { +pp } }
            }
        }

        accordion("AST", isOpen = true) {
            if (result.result.isPresent) {
                ul("ast") {
                    this.printNode(result.result.get(), "[0]", maxDepth = maxDepth)
                }
            } else {
                div("toast toast-error") { +"No AST available because parsing failed." }
            }
        }
    }

private suspend fun RoutingContext.renderPage(params: Parameters? = null) {
    val inputText = params?.get("input")
    if (inputText != null && exceedsInputLimit(inputText)) {
        call.respondText(
            "Source too large; limit is $MAX_INPUT_BYTES bytes.",
            ContentType.Text.Plain,
            HttpStatusCode.PayloadTooLarge,
        )
        return
    }

    val resultHtml =
        if (params != null && inputText != null) {
            withContext(Dispatchers.Default) {
                val config = buildParserConfiguration(params)
                val jpb = JavaParser(config)

                val startTime = System.nanoTime()
                val result = jpb.parse(StringReader(inputText))
                val stopTime = System.nanoTime()
                val durationNano = stopTime - startTime

                renderResult(result, config, durationNano)
            }
        } else {
            null
        }

    call.respondHtmlTemplate(DefaultPage()) {
        body {
            div("form-group") {
                div { unsafe { +renderForm(params, inputText) } }
            }
        }
        right {
            if (resultHtml != null) {
                div { unsafe { +resultHtml } }
            }
        }
    }
}

/**
 * Renders a collapsible Spectre accordion around [block].
 *
 * Example: `accordion("AST", isOpen = true) { +"tree" }`.
 */
inline fun FlowContent.accordion(
    title: String = "",
    icon: String = "",
    isOpen: Boolean = false,
    crossinline block: DIV.() -> Unit,
) {
    details("accordion") {
        open = isOpen
        summary("accordion-header") {
            i(classes = "icon icon-arrow-right mr-1 $icon") {}
            +title
        }
        div("accordion-body") {
            block(this)
        }
    }
}

/**
 * Renders a Spectre checkbox whose label text follows the icon inside the `<label>`.
 *
 * Example: `spectreCheckBox(name = "key", checked = true, label = "KEY")` renders a checked
 * `key` checkbox labelled `KEY`.
 */
internal fun FlowOrInteractiveOrPhrasingContent.spectreCheckBox(
    name: String,
    checked: Boolean = false,
    label: String = "",
) {
    val isChecked = checked
    label("form-checkbox d-inline-block") {
        input(type = InputType.checkBox, name = name) {
            if (isChecked) this.checked = true
        }
        i("form-icon") {}
        +label
    }
}

/**
 * Base page template for the JML parse playground.
 *
 * Example: `respondHtmlTemplate(DefaultPage()) { body { ... }; right { ... } }` fills the
 * editable form and the rendered parse result.
 */
internal class DefaultPage : Template<HTML> {
    val body = Placeholder<FlowContent>()
    val right = Placeholder<FlowContent>()

    /** Renders the empty page shell as HTML. */
    internal fun render(): String = createHTML().html { apply() }

    override fun HTML.apply() {
        head {
            title("JmlParser -- Playground")

            styleLink("/assets/spectre.min.css")
            styleLink("/assets/spectre-icons.min.css")
            styleLink("/assets/style.css")

            script {
                src = "https://cdnjs.cloudflare.com/ajax/libs/codemirror/$CODEMIRROR_VERSION/codemirror.min.js"
                attributes["integrity"] = CODEMIRROR_JS_SRI
                attributes["crossorigin"] = "anonymous"
            }
            script {
                src = "https://cdnjs.cloudflare.com/ajax/libs/codemirror/$CODEMIRROR_VERSION/mode/clike/clike.min.js"
                attributes["integrity"] = CODEMIRROR_CLIKE_SRI
                attributes["crossorigin"] = "anonymous"
            }

            link {
                rel = "stylesheet"
                href = "https://cdnjs.cloudflare.com/ajax/libs/codemirror/$CODEMIRROR_VERSION/codemirror.min.css"
                attributes["integrity"] = CODEMIRROR_CSS_SRI
                attributes["crossorigin"] = "anonymous"
            }
        }

        body {
            div("content")
            h1 {
                +"JmlParser — Playground"
                span("version label label-rounded label-secondary") {
                    +version
                }
            }

            div("inner") {
                div("container") {
                    div("columns") {
                        div("column col-5") { insert(body) }
                        div("divider-vert") {}
                        div("column col-5") { insert(right) }
                    }
                }
            }
            script {
                unsafe {
                    +"""
                        var editor = CodeMirror.fromTextArea(document.getElementById('input'),
                            { lineNumbers: true, mode: "text/x-java", matchBrackets: true });
                        editor.setSize("100%", "90%");
                        function select(l1, c1, l2, c2) {
                            editor.doc.setSelection({'line':l1-1, 'ch':c1-1}, {'line':l2-1, 'ch':c2}, {'scroll': true});
                        }
                     """
                }
            }
        }
    }
}

private fun UL.printNode(
    n: Node,
    text: String = "",
    depth: Int = 0,
    maxDepth: Int = MAX_AST_DEPTH,
) {
    if (!astDepthWithinLimit(depth, maxDepth)) {
        li {
            span("attrib-name") { +text }
            +": "
            span("value") { +"maximum AST depth $maxDepth exceeded" }
        }
        return
    }

    val isJml = n is Jmlish
    val clazz = if (isJml) "jmlish" else ""

    li(clazz) {
        span("attrib-name") { +text }
        +": "
        span("type-name") { +n.metaModel.typeName }

        n.range.ifPresent {
            span("range label") {
                a {
                    val l1 = it.begin.line
                    val c1 = it.begin.column
                    val l2 = it.end.line
                    val c2 = it.end.column
                    onClick = "select($l1,$c1, $l2, $c2);"
                    +"$l1/$c1 - $l2/$c2"
                }
            }
        }

        ul {
            val metaModel: NodeMetaModel = n.metaModel
            val allPropertyMetaModels = metaModel.allPropertyMetaModels
            val attributes =
                allPropertyMetaModels
                    .filter { obj: PropertyMetaModel -> obj.isAttribute }
                    .filter { obj: PropertyMetaModel -> obj.isSingular }
            val subNodes =
                allPropertyMetaModels
                    .filter { obj: PropertyMetaModel -> obj.isNode }
                    .filter { obj: PropertyMetaModel -> obj.isSingular }
            val subLists =
                allPropertyMetaModels
                    .filter { obj: PropertyMetaModel -> obj.isNodeList }

            for (attributeMetaModel in attributes) {
                li {
                    span("attrib-name") { +attributeMetaModel.name }
                    +": "
                    span("type-name") { +attributeMetaModel.typeName }
                    +" = "
                    span("value") {
                        attributeMetaModel.getValue(n)?.let { +it.toString() } ?: +"value is null"
                    }
                }
            }

            for (subNodeMetaModel in subNodes) {
                val value = subNodeMetaModel.getValue(n) as Node?
                if (value != null) {
                    printNode(value, subNodeMetaModel.name, depth + 1, maxDepth)
                }
            }

            for (subListMetaModel in subLists) {
                val subList = subListMetaModel.getValue(n) as com.github.javaparser.ast.NodeList<out Node>
                if (!subList.isEmpty()) {
                    val listName = subListMetaModel.name
                    li {
                        span("attrib-name") { +listName }
                        +": "
                        span("type-name") { +subListMetaModel.typeName }
                        ul {
                            subList.forEachIndexed { idx, it ->
                                printNode(it, "[$idx]", depth + 1, maxDepth)
                            }
                        }
                    }
                }
            }
        }
    }
}
