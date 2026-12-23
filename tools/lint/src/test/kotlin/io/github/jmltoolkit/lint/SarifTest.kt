/* This file is part of jmltoolkit project - https://github.com/jmltoolkit
 * jmltk is licensed under the Lesser GNU General Public License Version 2 and Apache License
 * SPDX-License-Identifier: LGPL-3.0-or-later Apache-2.0
 */
package io.github.jmltoolkit.lint

import com.github.javaparser.StaticJavaParser
import com.github.javaparser.ast.body.VariableDeclarator
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import io.github.jmltoolkit.utils.TestWithJavaParser
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SarifTest : TestWithJavaParser() {
    @Test
    fun `sarif conversion emits schema valid levels kinds locations and rule ids`() {
        val cu = StaticJavaParser.parse(
            """
            class A {
                int x;
            }
            """.trimIndent()
        )
        val tokenRange = cu.findAll(VariableDeclarator::class.java).first().tokenRange.orElseThrow()
        val range = tokenRange.toRange().orElseThrow()
        val problems = listOf(
            LintProblem(LintRule.ERROR, "error message", tokenRange, null, null, "JML-A-1"),
            LintProblem(LintRule.WARN, "warning message", tokenRange, null, null, "JML-B-2"),
            LintProblem(LintRule.HINT, "hint message", tokenRange, null, null, "JML-C-3"),
            LintProblem(LintRule.WARN, "no location", null, null, null, "JML-D-4"),
        )

        val sarif = JmlLintingFacade(JmlLintingConfig()).asSarif(problems, "file:///Test.java")
        val json = JsonParser.parseString(com.google.gson.Gson().toJson(sarif)).asJsonObject
        validateAgainstSchema(json)

        assertEquals("2.1.0", json["version"].asString)
        val run = json["runs"].asJsonArray.single().asJsonObject
        val results = run["results"].asJsonArray.map { it.asJsonObject }
        assertEquals(4, results.size)

        assertEquals(listOf("error", "warning", "note", "warning"), results.map { it["level"].asString })
        results.forEach { result ->
            val kind = result.get("kind")?.asString
            assertTrue(kind == null || kind == "fail", "Unexpected kind: $kind")
        }

        val firstLocation = results[0]["locations"].asJsonArray.single().asJsonObject
        val physical = firstLocation["physicalLocation"].asJsonObject
        assertEquals("file:///Test.java", physical["artifactLocation"].asJsonObject["uri"].asString)
        val region = physical["region"].asJsonObject
        assertEquals(range.begin.line, region["startLine"].asInt)
        assertEquals(range.begin.column, region["startColumn"].asInt)
        assertEquals(range.end.line, region["endLine"].asInt)
        assertEquals(range.end.column + 1, region["endColumn"].asInt)

        val noLocation = results[3]
        val locations = noLocation.get("locations")
        assertTrue(
            locations == null || locations.asJsonArray.size() == 0,
            "A problem without location must not emit a fake location: $noLocation",
        )

        val rules = run["tool"].asJsonObject["driver"].asJsonObject["rules"].asJsonArray
            .map { it.asJsonObject }
        val ruleIds = rules.map { it["id"].asString }
        assertTrue(ruleIds.containsAll(listOf("JML-A-1", "JML-B-2", "JML-C-3", "JML-D-4")))
        results.forEach { result -> assertTrue(result["ruleId"].asString in ruleIds) }
        assertFalse(json.toString().contains("null"))
    }

    private fun validateAgainstSchema(json: JsonObject) {
        val schema = JsonParser.parseString(
            javaClass.getResourceAsStream("/sarif-schema-2.1.0.json")!!.reader().readText()
        ).asJsonObject
        val definitions = schema["definitions"].asJsonObject

        val topLevel = schema["properties"].asJsonObject.keySet()
        json.keySet().forEach { key -> assertTrue(key in topLevel, "Unknown top-level SARIF property: $key") }
        assertTrue(
            json["version"].asString in schema["properties"].asJsonObject["version"].asJsonObject["enum"]
            .asJsonArray.map { it.asString }
        )

        val resultSchema = definitions["result"].asJsonObject
        val resultAllowed = resultSchema["properties"].asJsonObject.keySet()
        val levelValues = resultSchema["properties"].asJsonObject["level"].asJsonObject["enum"]
            .asJsonArray.map { it.asString }
        val kindValues = resultSchema["properties"].asJsonObject["kind"].asJsonObject["enum"]
            .asJsonArray.map { it.asString }

        val locationSchema = definitions["location"].asJsonObject
        val locationAllowed = locationSchema["properties"].asJsonObject.keySet()
        val physicalSchema = definitions["physicalLocation"].asJsonObject
        val physicalAllowed = physicalSchema["properties"].asJsonObject.keySet()
        val regionAllowed = definitions["region"].asJsonObject["properties"].asJsonObject.keySet()
        val artifactAllowed = definitions["artifactLocation"].asJsonObject["properties"].asJsonObject.keySet()

        val run = json["runs"].asJsonArray.single().asJsonObject
        assertTrue(run["tool"].asJsonObject["driver"].asJsonObject["name"].asString.isNotBlank())
        for (ruleJson in run["tool"].asJsonObject["driver"].asJsonObject["rules"].asJsonArray) {
            val rule = ruleJson.asJsonObject
            assertTrue(rule.has("id") && rule["id"].asString.isNotBlank(), "Rule descriptor needs an id: $rule")
            val allowed = definitions["reportingDescriptor"].asJsonObject["properties"].asJsonObject.keySet()
            rule.keySet().forEach { key -> assertTrue(key in allowed, "Unknown rule property: $key") }
        }
        for (resultJson in run["results"].asJsonArray) {
            val result = resultJson.asJsonObject
            result.keySet().forEach { key -> assertTrue(key in resultAllowed, "Unknown result property: $key") }
            assertNotNull(result.get("message"))
            assertTrue(result["message"].asJsonObject["text"].asString.isNotBlank())
            assertTrue(result["level"].asString in levelValues, "Invalid SARIF level: ${result["level"]}")
            if (result.has("kind")) {
                assertTrue(result["kind"].asString in kindValues, "Invalid SARIF kind: ${result["kind"]}")
            }
            val locations: JsonArray? = result.get("locations")?.asJsonArray
            locations?.forEach { locationJson ->
                val location = locationJson.asJsonObject
                location.keySet().forEach { key ->
                    assertTrue(key in locationAllowed, "Unknown location property: $key")
                }
                val physical = location["physicalLocation"].asJsonObject
                physical.keySet().forEach { key ->
                    assertTrue(key in physicalAllowed, "Unknown physicalLocation property: $key")
                }
                val artifact = physical["artifactLocation"].asJsonObject
                artifact.keySet().forEach { key ->
                    assertTrue(key in artifactAllowed, "Unknown artifactLocation property: $key")
                }
                assertTrue(artifact["uri"].isJsonPrimitive)
                val region = physical["region"].asJsonObject
                region.keySet().forEach { key ->
                    assertTrue(key in regionAllowed, "Unknown region property: $key")
                }
                assertTrue(region["startLine"].asInt >= 1)
                assertTrue(region["startColumn"].asInt >= 1)
                assertTrue(region["endLine"].asInt >= 1)
                assertTrue(region["endColumn"].asInt >= 1)
            }
        }
    }
}
