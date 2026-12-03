package me.rerere.rikkahub.data.ai.tools

import android.content.Context
import com.whl.quickjs.wrapper.ModuleLoader
import com.whl.quickjs.wrapper.QuickJSContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.*
import java.net.URI

/** A fresh bounded JS context per invocation, never owned by composition/scrolling.
 * Only immutable bundled modules load. Grammar and seed enter as JSON data.
 * The existing Worker adapter also enforces recursive-expansion/output budgets. */
internal class TextGenerationRuntime(private val context: Context) {
    companion object {
        private val dispatcher = Dispatchers.Default.limitedParallelism(1)
    }

    suspend fun generate(request: TextGenerationRequest): JsonObject = withContext(dispatcher) {
        currentCoroutineContext().ensureActive()
        QuickJSContext.create().use { engine ->
            engine.setMemoryLimit(32 * 1024 * 1024)
            engine.setMaxStackSize(1024 * 1024)
            val result = when (request.engine) {
                "langgen", "lexicon" -> {
                    val moduleRoot = if (request.engine == "langgen") "/langgen/" else "/lexicon/"
                    engine.setModuleLoader(object : ModuleLoader() {
                        override fun isBytecodeMode() = false
                        override fun getModuleBytecode(moduleName: String): ByteArray = error("Bytecode modules are disabled")
                        override fun moduleNormalizeName(baseName: String, name: String): String =
                            URI(baseName).resolve(name).normalize().path.also { validateModule(it, moduleRoot) }
                        override fun getModuleStringCode(moduleName: String): String {
                            validateModule(moduleName, moduleRoot)
                            return if (request.engine == "langgen") asset("text-generators/langgen-0.7.1/" + moduleName.removePrefix(moduleRoot))
                            else asset("text-generators/" + moduleName.removePrefix(moduleRoot))
                        }
                    })
                    val function = if (request.engine == "langgen") {
                        engine.evaluateModule("import {Language} from './index.js'; globalThis.RKLanguage = Language;", "/langgen/entry.js")
                        engine.evaluate(asset("text-generators/langgen-runner-v1.js"))
                        "rikkaGenerateLanggen"
                    } else {
                        engine.evaluateModule(asset("text-generators/lexicon-runner-v1.js"), "/lexicon/lexicon-runner-v1.js")
                        "rikkaGenerateLexicon"
                    }
                    engine.evaluate("JSON.stringify($function(JSON.parse(${JsonPrimitive(request.runtime.toString())})))") as? String
                        ?: error("Invalid text generator result")
                }
                "tracery" -> {
                    val vendor = asset("html/renderers/tracery-v1/tracery-grammar-2.8.4.js")
                    val worker = asset("html/renderers/tracery-worker-v1.js")
                    engine.evaluate("""
                        (function() {
                            var result, onmessage;
                            var self = {close: function() {}};
                            var deadline = Date.now() + 1500;
                            function postMessage(value) { result = value; }
                            function importScripts(path) {
                                if (path !== 'tracery-v1/tracery-grammar-2.8.4.js') throw new Error('Module unavailable');
                                var module = self.module;
                                $vendor
                                var original = module.exports.TraceryNode.prototype.expand;
                                module.exports.TraceryNode.prototype.expand = function() {
                                    if (Date.now() > deadline) throw new Error('Generation time budget exceeded');
                                    return original.apply(this, arguments);
                                };
                            }
                            $worker
                            onmessage({data: JSON.parse(${JsonPrimitive(request.runtime.toString())})});
                            return JSON.stringify(result);
                        })()
                    """.trimIndent()) as? String ?: error("Invalid Tracery result")
                }
                else -> error("Unknown text generator")
            }
            currentCoroutineContext().ensureActive()
            val output = Json.parseToJsonElement(result).jsonObject
            if (request.engine == "tracery") {
                require(output["ok"]?.jsonPrimitive?.booleanOrNull == true) { output["error"]?.jsonPrimitive?.content ?: "Tracery generation failed" }
                buildJsonObject {
                    put("version", "2.8.4"); put("adapter", "bounded-worker-v1"); put("seed32", request.runtime.getValue("seed"))
                    put("items", JsonArray(output.getValue("outputs").jsonArray.map { buildJsonObject { put("text", it) } }))
                }
            } else output
        }
    }

    private fun validateModule(name: String, root: String) {
        require(name.startsWith(root) && name.endsWith(".js") &&
            name.split('/').none { it == ".." || it == "." } && name.all { it.isLetterOrDigit() || it in "/_.-" }) { "Module unavailable" }
    }
    private fun asset(path: String): String = context.assets.open(path).bufferedReader(Charsets.UTF_8).use { it.readText() }
}
