package dev.neo.autoflow.core

import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.runner.RunWith
import org.junit.runners.Parameterized
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(Parameterized::class)
class CanonicalRoundTripTest(private val fixture: Path) {
    private val json = Json { encodeDefaults = true }

    @Test fun `workspace fixture preserves decoded values or rejects without operand disclosure`() {
        val source = Files.readString(fixture, UTF_8)
        if (fixture.parent.fileName.toString() == "invalid") {
            val expected = Files.readString(fixture.resolveSibling("${fixture.fileName.toString().removeSuffix(".json")}.expected"), UTF_8).trim()
            assertTrue("SECRET" in source, "Rejection fixture must contain the operand sentinel")
            val failure = assertFailsWith<Exception> {
                json.decodeFromString<Workspace>(source).migrateToCurrentVersion().validate()
            }
            val message = failure.message.orEmpty()
            assertTrue(expected in message, "${fixture.fileName}: expected rejection '$expected'")
            assertFalse("SECRET" in message, "${fixture.fileName}: rejection disclosed an operand")
            return
        }

        val first = json.decodeFromString<Workspace>(source)
        val migrated = first.migrateToCurrentVersion()
        migrated.validate()
        // Workspace v1 changes only its version; guard v1 is normalized during the first decode.
        assertEquals(first.copy(schemaVersion = CURRENT_WORKSPACE_SCHEMA_VERSION), migrated)
        val canonical = json.encodeToString(migrated)
        val second = json.decodeFromString<Workspace>(canonical)
        second.validate()
        assertEquals(migrated, second)
        assertContentEquals(canonical.toByteArray(UTF_8), json.encodeToString(migrated).toByteArray(UTF_8))
        assertContentEquals(canonical.toByteArray(UTF_8), json.encodeToString(second).toByteArray(UTF_8))

        val golden = sourceFixtures.resolve("golden").resolve(fixture.fileName)
        Files.createDirectories(golden.parent)
        if (!Files.exists(golden)) Files.writeString(golden, canonical, UTF_8, CREATE_NEW)
        assertContentEquals(Files.readAllBytes(golden), canonical.toByteArray(UTF_8), "${fixture.fileName}: v2 golden changed")

        val exchange = encodeWorkspaceExchange(migrated)
        val exchanged = json.decodeFromString<Workspace>(exchange)
        exchanged.validate()
        assertEquals(migrated.copy(runs = emptyList(), paused = false, keepScreenOn = true), exchanged)
        assertEquals(migrated.automations, exchanged.automations)
        assertEquals(exchange, encodeWorkspaceExchange(exchanged))
    }

    // Mirrors StateStore.kt:143 normalization only; Android byte/structure limits are not reproduced here.
    private fun encodeWorkspaceExchange(workspace: Workspace): String =
        json.encodeToString(workspace.copy(runs = emptyList(), paused = false, keepScreenOn = true))

    companion object {
        private val sourceFixtures = Path.of("src/test/resources/canonical-fixtures/v2")

        @JvmStatic
        @Parameterized.Parameters(name = "{0}")
        fun fixtures(): List<Array<Path>> {
            val resource = requireNotNull(CanonicalRoundTripTest::class.java.getResource("/canonical-fixtures/v2"))
            val root = Path.of(resource.toURI())
            val valid = Files.list(root).use { files ->
                files.filter { Files.isRegularFile(it) && it.toString().endsWith(".json") }.sorted().toList()
            }
            val invalid = Files.list(root.resolve("invalid")).use { files ->
                files.filter { Files.isRegularFile(it) && it.toString().endsWith(".json") }.sorted().toList()
            }
            require(valid.size >= 10) { "At least ten valid workspace fixtures are required" }
            require(invalid.isNotEmpty()) { "Malformed workspace fixtures are required" }
            return (valid + invalid).map { arrayOf(it) }
        }
    }
}
