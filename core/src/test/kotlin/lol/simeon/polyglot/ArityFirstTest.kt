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
import lol.simeon.polyglot.argument.ArgumentParser
import lol.simeon.polyglot.dsl.CommandBuilder
import lol.simeon.polyglot.dsl.command
import lol.simeon.polyglot.exception.ArgumentParseException
import lol.simeon.polyglot.exception.MissingArgumentException
import lol.simeon.polyglot.exception.TooManyArgumentsException
import lol.simeon.polyglot.model.CommandArgument
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows

private data class Point(val x: Int, val y: Int)

/** Words are counted against the arguments before any of them is converted. */
class ArityFirstTest {
    private lateinit var manager: TestCommandManager
    private val sender = TestSender()

    @BeforeEach
    fun setUp() {
        CommandFixtures.calls.clear()
        manager = TestCommandManager()
        register("pair") { ints() }
        register("tail") {
            ints()
            argument<String>("text", optional = true, greedy = true)
        }
        register("opt") {
            ints()
            argument<Int>("extra", optional = true)
        }
        register("loose") {
            strict(false)
            ints()
        }
        register("named") {
            ints()
            namedArgument<Int>("count", optional = true)
            flag("dry")
        }
    }

    private fun CommandBuilder<TestSender>.ints() {
        argument<Int>("ticks")
        argument<Int>("minutes")
    }

    private fun register(name: String, block: CommandBuilder<TestSender>.() -> Unit) {
        manager.register(
            command<TestSender>(name) {
                block()
                executes { ctx -> CommandFixtures.calls += "$name:${ctx.argumentNames.map { ctx.getOrNull<Any>(it) }}" }
            },
        )
    }

    private suspend fun run(vararg tokens: String) = manager.dispatch(sender, tokens.toList())

    private suspend inline fun <reified E : Throwable> fails(vararg tokens: String): E =
        assertThrows<E> { run(*tokens) }

    @Test
    fun `strict pair counts words first`() = runTest {
        assertEquals("ticks", fails<MissingArgumentException>("pair").argumentName)
        assertEquals("minutes", fails<MissingArgumentException>("pair", "12:00").argumentName)
        assertEquals("minutes", fails<MissingArgumentException>("pair", "abc").argumentName)
        assertEquals(listOf("3"), fails<TooManyArgumentsException>("pair", "1", "2", "3").leftover)
        assertEquals("not a whole number", fails<ArgumentParseException>("pair", "abc", "2").reason)
        run("pair", "1", "2")
        assertEquals(listOf("pair:[1, 2]"), CommandFixtures.calls)
    }

    @Test
    fun `trailing greedy takes any surplus`() = runTest {
        assertEquals("minutes", fails<MissingArgumentException>("tail", "12:00").argumentName)
        run("tail", "1", "2")
        run("tail", "1", "2", "a", "b")
        assertEquals(listOf("tail:[1, 2, null]", "tail:[1, 2, a b]"), CommandFixtures.calls)
    }

    @Test
    fun `optional argument widens the accepted count`() = runTest {
        assertEquals("minutes", fails<MissingArgumentException>("opt", "abc").argumentName)
        fails<TooManyArgumentsException>("opt", "1", "2", "3", "4")
        assertEquals("not a whole number", fails<ArgumentParseException>("opt", "1", "2", "x").reason)
        run("opt", "1", "2")
        run("opt", "1", "2", "3")
        assertEquals(listOf("opt:[1, 2, null]", "opt:[1, 2, 3]"), CommandFixtures.calls)
    }

    @Test
    fun `non-strict commands only miss words, never reject extras`() = runTest {
        assertEquals("minutes", fails<MissingArgumentException>("loose", "12:00").argumentName)
        run("loose", "1", "2", "3")
        assertEquals(listOf("loose:[1, 2]"), CommandFixtures.calls)
    }

    @Test
    fun `options are counted out before positional arity`() = runTest {
        assertEquals("minutes", fails<MissingArgumentException>("named", "--count", "x", "12:00").argumentName)
        fails<TooManyArgumentsException>("named", "1", "--dry", "2", "3")
        assertEquals("not a whole number", fails<ArgumentParseException>("named", "1", "2", "--count", "x").reason)
        run("named", "--dry", "1", "2", "--count", "3")
        assertEquals(listOf("named:[1, 2, 3, true]"), CommandFixtures.calls)
    }

    @Test
    fun `multi-token parsers keep bind-then-count`() = runTest {
        manager.parsers.register(
            Point::class,
            ArgumentParser<TestSender, Point> { Point(it.queue.next().toInt(), it.queue.next().toInt()) },
        )
        register("tp") {
            argument(CommandArgument("at", Point::class))
            argument<String>("label")
        }
        run("tp", "1", "2", "home")
        assertEquals(listOf("tp:[Point(x=1, y=2), home]"), CommandFixtures.calls)
        assertEquals("label", fails<MissingArgumentException>("tp", "1", "2").argumentName)
    }

    @Test
    fun `number reasons never leak the JVM text`() = runTest {
        for (type in listOf(Byte::class, Short::class, Int::class, Long::class, Float::class, Double::class)) {
            register("n${type.simpleName}") { argument(CommandArgument("v", type)) }
            val reason = fails<ArgumentParseException>("n${type.simpleName}", "12:00").reason!!
            assertFalse("For input string" in reason, reason)
        }
        assertEquals("number out of range", fails<ArgumentParseException>("nByte", "300").reason)
        assertEquals("not a number", fails<ArgumentParseException>("nDouble", "abc").reason)
    }
}
