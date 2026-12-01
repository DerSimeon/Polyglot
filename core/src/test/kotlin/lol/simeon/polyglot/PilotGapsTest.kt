/*
 * 2026 Simeon L.
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice,
 *    this list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * 3. Neither the name of the copyright holder nor the names of its
 *    contributors may be used to endorse or promote products derived from
 *    this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR
 * PURPOSE ARE DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR
 * CONTRIBUTORS BE LIABLE FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL,
 * EXEMPLARY, OR CONSEQUENTIAL DAMAGES (INCLUDING, BUT NOT LIMITED TO,
 * PROCUREMENT OF SUBSTITUTE GOODS OR SERVICES; LOSS OF USE, DATA, OR
 * PROFITS; OR BUSINESS INTERRUPTION) HOWEVER CAUSED AND ON ANY THEORY OF
 * LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY, OR TORT (INCLUDING
 * NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE OF THIS
 * SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */

package lol.simeon.polyglot

import kotlinx.coroutines.test.runTest
import lol.simeon.polyglot.annotation.Command
import lol.simeon.polyglot.annotation.Default
import lol.simeon.polyglot.annotation.Greedy
import lol.simeon.polyglot.annotation.Permission
import lol.simeon.polyglot.argument.ArgumentParser
import lol.simeon.polyglot.dsl.command
import lol.simeon.polyglot.exception.ArgumentParseException
import lol.simeon.polyglot.exception.CommandExecutionException
import lol.simeon.polyglot.exception.MissingArgumentException
import lol.simeon.polyglot.exception.NoPermissionException
import lol.simeon.polyglot.exception.TooManyArgumentsException
import lol.simeon.polyglot.exception.UnknownCommandException
import lol.simeon.polyglot.model.CommandUsage
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertSame
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import java.util.Locale
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import java.util.logging.Logger

private class Widget

@Command(name = "rpzeit")
@Permission("rpzeit.use")
private class TimeCommand {
    @Command(name = "set-override")
    fun setOverride(sender: TestSender, ticks: Int, minutes: Int) {
        CommandFixtures.calls += "override:$ticks:$minutes"
    }

    @Command(name = "say", strict = false)
    fun say(sender: TestSender, word: String) {
        CommandFixtures.calls += "say:$word"
    }

    @Command(name = "note")
    fun note(sender: TestSender, @Greedy text: String) {
        CommandFixtures.calls += "note:$text"
    }

    @Command(name = "explicit", usage = "/rpzeit explicit <anything>")
    fun explicit(sender: TestSender) {
        CommandFixtures.calls += "explicit"
    }

    @Command(name = "boom")
    fun boom(sender: TestSender) {
        error("kaputt")
    }

    @Command(name = "admin")
    @Permission("rpzeit.admin")
    class Admin {
        @Default
        fun overview(sender: TestSender) = Unit

        @Command(name = "reset")
        fun reset(sender: TestSender) = Unit
    }
}

/** Regression tests for the gaps a Paper pilot found: completion permissions, logging, usage, leftovers, messages. */
class PilotGapsTest {
    private lateinit var manager: TestCommandManager
    private val allowed = TestSender(name = "Alex", permissions = mutableSetOf("rpzeit.use"))

    @BeforeEach
    fun setUp() {
        CommandFixtures.calls.clear()
        manager = TestCommandManager()
        manager.register(TimeCommand())
    }

    // 1. completion permissions

    @Test
    fun `no suggestions without the root permission`() = runTest {
        assertTrue(manager.complete(TestSender(), listOf("rpzeit", "")).isEmpty())
        assertTrue(manager.complete(TestSender(), listOf("rpzeit", "set-override", "")).isEmpty())
    }

    @Test
    fun `a group with its own permission hides its children`() = runTest {
        val names = manager.complete(allowed, listOf("rpzeit", "")).map { it.value }
        assertTrue("set-override" in names)
        assertTrue("admin" !in names)
        assertTrue(manager.complete(allowed, listOf("rpzeit", "admin", "")).isEmpty())

        val admin = TestSender(permissions = mutableSetOf("rpzeit.use", "rpzeit.admin"))
        assertEquals(listOf("reset"), manager.complete(admin, listOf("rpzeit", "admin", "")).map { it.value })
    }

    // 2. failures are logged with their stack trace

    @Test
    fun `a throwing handler is logged with cause, command line and sender`() = runTest {
        val records = captureLog {
            val error = assertThrows<CommandExecutionException> { manager.dispatch(allowed, listOf("rpzeit", "boom")) }
            assertEquals("rpzeit boom", error.commandPath)
        }
        val record = records.single()
        assertEquals(Level.SEVERE, record.level)
        assertTrue(record.thrown is IllegalStateException)
        assertEquals("kaputt", record.thrown.message)
        assertTrue(record.message.contains("/rpzeit boom"))
        assertTrue(record.message.contains("Alex"))
    }

    @Test
    fun `a throwing parser is wrapped and logged instead of escaping raw`() = runTest {
        val failure = IllegalArgumentException("parser broke")
        manager.parsers.register(Widget::class, ArgumentParser<TestSender, Widget> { throw failure })
        manager.register(
            command<TestSender>("widget") {
                argument(lol.simeon.polyglot.model.CommandArgument("w", Widget::class))
                executes { }
            },
        )
        val records = captureLog {
            val error = assertThrows<CommandExecutionException> { manager.dispatch(allowed, listOf("widget", "x")) }
            assertSame(failure, error.cause)
        }
        assertSame(failure, records.single().thrown)
    }

    @Test
    fun `expected command errors are not logged`() = runTest {
        val records = captureLog {
            assertThrows<MissingArgumentException> { manager.dispatch(allowed, listOf("rpzeit", "set-override")) }
        }
        assertTrue(records.isEmpty())
    }

    // 3. usage

    @Test
    fun `usage is generated from the command tree`() {
        val root = manager.resolveRoot("rpzeit")!!
        // sub-command order follows reflection, so compare the set
        val rootUsage = CommandUsage.of(listOf(root))
        assertTrue(rootUsage.startsWith("rpzeit <") && rootUsage.endsWith(">"))
        assertEquals(
            setOf("set-override", "say", "note", "explicit", "boom", "admin"),
            rootUsage.removePrefix("rpzeit <").removeSuffix(">").split("|").toSet(),
        )
        assertEquals(
            "rpzeit set-override <ticks> <minutes>",
            CommandUsage.of(listOf(root, root.child("set-override")!!)),
        )
        assertEquals("rpzeit note <text...>", CommandUsage.of(listOf(root, root.child("note")!!)))
        assertEquals("rpzeit admin [reset]", CommandUsage.of(listOf(root, root.child("admin")!!)))

        val dsl = command<TestSender>("run") {
            argument<String>("service")
            argument<Int>("count", optional = true)
            namedArgument<String>("region", optional = true)
            flag("dry")
        }
        assertEquals("run <service> [<count>] [--region <region>] [--dry]", CommandUsage.of(listOf(dsl)))
    }

    @Test
    fun `explicit usage wins and drops a leading slash`() {
        val root = manager.resolveRoot("rpzeit")!!
        assertEquals("rpzeit explicit <anything>", CommandUsage.of(listOf(root, root.child("explicit")!!)))
        val dsl = command<TestSender>("ping") { usage("ping [host]") }
        assertEquals("ping [host]", CommandUsage.of(listOf(dsl)))
    }

    // 4. leftover input

    @Test
    fun `leftover tokens fail with TooManyArgumentsException`() = runTest {
        val error = assertThrows<TooManyArgumentsException> {
            manager.dispatch(allowed, listOf("rpzeit", "set-override", "5", "10", "extra", "words"))
        }
        assertEquals(listOf("extra", "words"), error.leftover)
        assertTrue(error is ArgumentParseException)
        assertTrue(CommandFixtures.calls.isEmpty())
    }

    @Test
    fun `leftover tokens are rejected next to named options too`() = runTest {
        manager.register(
            command<TestSender>("deploy") {
                argument<String>("service")
                flag("dry")
                executes { }
            },
        )
        assertThrows<TooManyArgumentsException> { manager.dispatch(allowed, listOf("deploy", "api", "--dry", "oops")) }
    }

    @Test
    fun `non-strict commands and greedy arguments keep the old behaviour`() = runTest {
        manager.dispatch(allowed, listOf("rpzeit", "say", "hi", "there"))
        manager.dispatch(allowed, listOf("rpzeit", "note", "a", "b", "c"))
        manager.register(
            command<TestSender>("loose") {
                strict(false)
                argument<Int>("n")
                executes { ctx -> CommandFixtures.calls += "loose:${ctx.get<Int>("n")}" }
            },
        )
        manager.dispatch(allowed, listOf("loose", "1", "2"))
        assertEquals(listOf("say:hi", "note:a b c", "loose:1"), CommandFixtures.calls)
    }

    // 5. error context and localized messages

    @Test
    fun `errors carry command path and usage`() = runTest {
        val missing = assertThrows<MissingArgumentException> {
            manager.dispatch(allowed, listOf("rpzeit", "set-override", "5"))
        }
        assertEquals("rpzeit set-override", missing.commandPath)
        assertEquals("rpzeit set-override <ticks> <minutes>", missing.usage)

        val unknown = assertThrows<UnknownCommandException> { manager.dispatch(allowed, listOf("rpzeit", "nope")) }
        assertEquals("nope", unknown.input)
        assertEquals("rpzeit", unknown.commandPath)

        val denied = assertThrows<NoPermissionException> { manager.dispatch(allowed, listOf("rpzeit", "admin", "reset")) }
        assertEquals("rpzeit admin", denied.commandPath)
        assertEquals("rpzeit admin [reset]", denied.usage)
    }

    @Test
    fun `english messages are the default`() = runTest {
        assertEquals(
            "Missing required argument: minutes. Usage: /rpzeit set-override <ticks> <minutes>",
            manager.message(failure(listOf("rpzeit", "set-override", "5"))),
        )
        assertTrue(manager.message(failure(listOf("rpzeit", "nope"))).startsWith("Unknown sub-command: nope. Usage: /rpzeit <"))
        assertEquals("Unknown command: ghost", manager.message(UnknownCommandException("ghost")))
        assertTrue(manager.message(failure(listOf("rpzeit", "set-override", "x", "1"))).startsWith("Invalid value 'x' for ticks: "))
    }

    @Test
    fun `german messages when the manager locale is german`() = runTest {
        manager.locale = Locale.GERMAN
        assertEquals(
            "Fehlendes Argument: minutes. Nutzung: /rpzeit set-override <ticks> <minutes>",
            manager.message(failure(listOf("rpzeit", "set-override", "5"))),
        )
        assertEquals(
            "Zu viele Argumente: 3. Nutzung: /rpzeit set-override <ticks> <minutes>",
            manager.message(failure(listOf("rpzeit", "set-override", "1", "2", "3"))),
        )
        assertEquals("Dir fehlt die Berechtigung.", manager.message(failure(listOf("rpzeit", "admin"))))
        assertTrue(manager.message(failure(listOf("rpzeit", "nope"))).startsWith("Unbekannter Unterbefehl: nope"))
        assertEquals(
            "'x' ist kein gültiger Wert für ticks.",
            manager.message(failure(listOf("rpzeit", "set-override", "x", "1"))),
        )
        assertEquals(
            "Beim Ausführen von /rpzeit boom ist ein interner Fehler aufgetreten.",
            manager.message(captureLogValue { failure(listOf("rpzeit", "boom")) }),
        )
    }

    @Test
    fun `unsupported locales fall back to english, not the JVM default`() = runTest {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.GERMANY)
            manager.locale = Locale.FRENCH
            assertTrue(manager.message(failure(listOf("rpzeit", "admin"))).startsWith("You do not have permission"))
        } finally {
            Locale.setDefault(previous)
        }
    }

    private suspend fun failure(input: List<String>): lol.simeon.polyglot.exception.PolyglotException =
        manager.dispatchCatching(allowed, input).exceptionOrNull() as lol.simeon.polyglot.exception.PolyglotException

    private inline fun <T> captureLogValue(block: () -> T): T {
        var value: T? = null
        captureLog { value = block() }
        @Suppress("UNCHECKED_CAST")
        return value as T
    }

    private inline fun captureLog(block: () -> Unit): List<LogRecord> {
        val logger = Logger.getLogger(TestCommandManager::class.java.name)
        val records = mutableListOf<LogRecord>()
        val handler = object : Handler() {
            override fun publish(record: LogRecord) {
                records += record
            }

            override fun flush() = Unit

            override fun close() = Unit
        }
        val useParent = logger.useParentHandlers
        logger.useParentHandlers = false
        logger.addHandler(handler)
        try {
            block()
        } finally {
            logger.removeHandler(handler)
            logger.useParentHandlers = useParent
        }
        return records
    }
}
