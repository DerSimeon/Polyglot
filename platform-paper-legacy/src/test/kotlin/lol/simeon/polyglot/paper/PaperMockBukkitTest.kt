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

package lol.simeon.polyglot.paper

import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import io.papermc.paper.command.brigadier.CommandSourceStack
import lol.simeon.polyglot.annotation.Command
import lol.simeon.polyglot.annotation.Greedy
import lol.simeon.polyglot.annotation.Permission
import lol.simeon.polyglot.dsl.command
import lol.simeon.polyglot.paper.legacy.LegacyPaperPlatform
import org.bukkit.Material
import org.bukkit.World
import org.bukkit.command.CommandSender
import org.bukkit.entity.Player
import org.bukkit.help.HelpMap
import org.bukkit.help.HelpTopic
import org.bukkit.plugin.Plugin
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import java.util.Locale
import java.util.logging.Handler
import java.util.logging.Level
import java.util.logging.LogRecord
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.mockbukkit.mockbukkit.MockBukkit
import org.mockbukkit.mockbukkit.ServerMock

private object Recorder {
    val calls: MutableList<String> = mutableListOf()
}

@Command(name = "give")
private class GiveCommand {
    @Command(name = "item")
    fun item(sender: PaperSender, material: Material) {
        Recorder.calls += material.name
    }

    @Command(name = "secret")
    @Permission("give.secret")
    fun secret(sender: PaperSender) {
        Recorder.calls += "secret"
    }

    @Command(name = "world")
    fun world(sender: PaperSender, target: World) {
        Recorder.calls += "world:${target.name}"
    }

    @Command(name = "who")
    fun who(sender: PaperSender, target: Player) {
        Recorder.calls += "who:${target.name}"
    }

    @Command(name = "boom")
    fun boom(sender: PaperSender) {
        error("kaputt")
    }
}

@Command(name = "team")
private class TeamCommand {
    @Command(name = "create")
    fun create(sender: PaperSender, name: String, @Greedy players: String) {
        Recorder.calls += "create:[$name][$players]"
    }

    @Command(name = "join")
    fun join(sender: PaperSender, name: String, target: Player) {
        Recorder.calls += "join:[$name][${target.name}]"
    }
}

@Command(name = "rpzeit", description = "Server time", aliases = ["rptime"], usage = "rpzeit set-override <ticks> <minutes>")
private class TimeCommand {
    @Command(name = "set-override")
    fun setOverride(sender: PaperSender, ticks: Int, minutes: Int) = Unit
}

class PaperMockBukkitTest {
    private lateinit var server: ServerMock
    private lateinit var manager: PaperCommandManager
    private lateinit var plugin: Plugin

    @BeforeEach
    fun setUp() {
        server = MockBukkit.mock()
        plugin = MockBukkit.createMockPlugin()
        manager = PaperCommandManager(plugin)
        manager.register(GiveCommand())
        manager.register(TeamCommand())
        Recorder.calls.clear()
    }

    @AfterEach
    fun tearDown() {
        MockBukkit.unmock()
    }

    private fun sourceOf(sender: CommandSender): CommandSourceStack = mockk {
        every { this@mockk.sender } returns sender
        every { executor } returns null
    }

    @Test
    fun `parses a Material argument through dispatch`() {
        manager.executeCommand(sourceOf(server.consoleSender), "give", arrayOf("item", "stone"))
        assertEquals(listOf("STONE"), Recorder.calls)
    }

    @Test
    fun `suggests material names for the in-progress token`() {
        val suggestions = manager.suggestCommand(sourceOf(server.consoleSender), "give", arrayOf("item", "st"))
        assertTrue("stone" in suggestions)
    }

    @Test
    fun `enforces bukkit permissions`() {
        val player = server.addPlayer("Alex") // not op, lacks give.secret
        manager.executeCommand(sourceOf(player), "give", arrayOf("secret"))
        assertTrue(Recorder.calls.isEmpty())
        assertTrue(player.nextMessage()!!.contains("permission", ignoreCase = true))
    }

    @Test
    fun `parses a World argument`() {
        server.addSimpleWorld("nether")
        manager.executeCommand(sourceOf(server.consoleSender), "give", arrayOf("world", "nether"))
        assertEquals(listOf("world:nether"), Recorder.calls)
    }

    @Test
    fun `resolves and suggests online players`() {
        server.addPlayer("Alex")
        manager.executeCommand(sourceOf(server.consoleSender), "give", arrayOf("who", "Alex"))
        assertEquals(listOf("who:Alex"), Recorder.calls)

        val suggestions = manager.suggestCommand(sourceOf(server.consoleSender), "give", arrayOf("who", "Al"))
        assertTrue("Alex" in suggestions)
    }

    // Paper hands BasicCommand the line already split at spaces; these mirror that split.
    private fun run(line: String) = manager.executeCommand(sourceOf(server.consoleSender), "team", line.split(" ").toTypedArray())

    private fun suggest(line: String) =
        manager.suggestCommand(sourceOf(server.consoleSender), "team", line.split(" ").toTypedArray())

    @Test
    fun `a quoted argument keeps its spaces and the greedy tail gets the rest`() {
        run("create \"Bruh Was calling...\" Jenx3_ JaHollTV")
        assertEquals(listOf("create:[Bruh Was calling...][Jenx3_ JaHollTV]"), Recorder.calls)
    }

    @Test
    fun `unquoted input is unchanged`() {
        run("create red a b")
        assertEquals(listOf("create:[red][a b]"), Recorder.calls)
    }

    @Test
    fun `empty quotes give an empty string argument`() {
        run("create \"\" a b")
        assertEquals(listOf("create:[][a b]"), Recorder.calls)
    }

    @Test
    fun `an unbalanced quote is read word by word like the CLI`() {
        run("create \"zz probe x")
        assertEquals(listOf("create:[\"zz][probe x]"), Recorder.calls)
    }

    @Test
    fun `completion after a quoted argument and a trailing space`() {
        server.addPlayer("Alex")
        assertTrue("Alex" in suggest("join \"Red Team\" "))
        assertTrue("Alex" in suggest("join \"Red Team\" Al"))
    }

    @Test
    fun `completion inside an open quote does not fail`() {
        server.addPlayer("Alex")
        assertFalse("Alex" in suggest("join \"Red Te"))
    }

    @Test
    fun `platform factory exposes version and builds a manager`() {
        assertEquals("1.21.11", LegacyPaperPlatform.MINECRAFT_VERSION)
        val created = LegacyPaperPlatform.createManager(MockBukkit.createMockPlugin())
        assertTrue(created.commands.isEmpty())
    }

    @Test
    fun `a throwing handler is logged through the plugin logger and reported to the sender`() {
        val records = mutableListOf<LogRecord>()
        plugin.logger.addHandler(object : Handler() {
            override fun publish(record: LogRecord) {
                records += record
            }

            override fun flush() = Unit

            override fun close() = Unit
        })
        val player = server.addPlayer("Alex")
        manager.executeCommand(sourceOf(player), "give", arrayOf("boom"))

        val record = records.single()
        assertEquals(Level.SEVERE, record.level)
        assertEquals("kaputt", record.thrown.message)
        assertTrue(record.message.contains("/give boom") && record.message.contains("Alex"))
        assertEquals("An internal error occurred while running /give boom.", player.nextMessage())
    }

    @Test
    fun `leftover input and german messages reach the sender`() {
        manager.locale = Locale.GERMAN
        manager.executeCommand(sourceOf(server.consoleSender), "give", arrayOf("item", "stone", "extra"))
        assertTrue(Recorder.calls.isEmpty())
        assertEquals("Zu viele Argumente: extra. Nutzung: /give item <material>", server.consoleSender.nextMessage())
    }

    @Test
    fun `help topics show the explicit or generated usage`() {
        manager.register(TimeCommand())
        val helpMap = mockk<HelpMap>(relaxed = true)
        every { helpMap.getHelpTopic(any()) } returns null
        val added = mutableListOf<HelpTopic>()
        every { helpMap.addTopic(capture(added)) } returns Unit

        manager.installHelpTopics(helpMap)

        val time = added.single { it.name == "/rpzeit" }
        val full = time.getFullText(server.consoleSender)
        assertEquals("Server time", time.shortText)
        assertTrue(full.contains("Usage: §f/rpzeit set-override <ticks> <minutes>"))
        assertTrue(full.contains("rptime"))
        val give = added.single { it.name == "/give" }.getFullText(server.consoleSender)
        assertTrue(give.contains("/give <"), give)
    }

    @Test
    fun `help topics amend a topic the server already built`() {
        val existing = mockk<HelpTopic>(relaxed = true)
        val helpMap = mockk<HelpMap>(relaxed = true)
        every { helpMap.getHelpTopic("/give") } returns existing

        manager.installHelpTopics(helpMap)

        verify { existing.amendTopic(any(), match { it.contains("Usage: §f/give <") }) }
        verify(exactly = 0) { helpMap.addTopic(any()) }
    }

    @Test
    fun `help topic visibility follows the root permission`() {
        val topic = PolyglotHelpTopic(manager.resolveRoot("give")!!, "give")
        assertTrue(topic.canSee(server.addPlayer("Alex")))
        val guarded = command<PaperSender>("secret") { permission("secret.use") }
        val player = server.addPlayer("Bo")
        assertFalse(PolyglotHelpTopic(guarded, "secret").canSee(player))
    }
}
