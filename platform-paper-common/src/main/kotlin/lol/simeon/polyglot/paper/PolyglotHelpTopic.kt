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

import lol.simeon.polyglot.model.CommandNode
import org.bukkit.command.CommandSender
import org.bukkit.help.HelpTopic

/**
 * `/help` entry for a root command: its description, [usage] line and aliases, laid out like
 * Bukkit's generic command topics. Visible to senders holding the root's permission.
 */
public class PolyglotHelpTopic(
    private val root: CommandNode<PaperSender>,
    usage: String,
) : HelpTopic() {
    init {
        name = "/${root.name}"
        shortText = root.description
        fullText = buildString {
            if (root.description.isNotEmpty()) append("§6Description: §f").append(root.description).append('\n')
            append("§6Usage: §f/").append(usage)
            if (root.aliases.isNotEmpty()) append("\n§6Aliases: §f").append(root.aliases.joinToString(", "))
        }
    }

    /** The full help text regardless of viewer (Bukkit's field is protected). */
    internal val text: String get() = fullText

    override fun canSee(sender: CommandSender): Boolean {
        val permission = amendedPermission ?: root.permission ?: return true
        return sender.hasPermission(permission)
    }
}
