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

package lol.simeon.polyglot.model

/** Builds human-readable usage lines (without a leading slash) for command paths. */
public object CommandUsage {

    /**
     * Usage of the node at the end of [path] (root first): its explicit [CommandNode.usage] when set,
     * otherwise generated from the tree, for example `party <create|admin>`,
     * `party create <name> [<size>]` or `say <text...> [--loud]`.
     */
    public fun of(path: List<CommandNode<*>>): String {
        require(path.isNotEmpty()) { "path must contain at least the root node" }
        val node = path.last()
        if (node.usage.isNotBlank()) return node.usage.trim().removePrefix("/")
        return (path.map { it.name } + signature(node)).joinToString(" ")
    }

    private fun signature(node: CommandNode<*>): List<String> {
        val parts = mutableListOf<String>()
        val subcommands = node.childNodes.joinToString("|") { it.name }
        if (subcommands.isNotEmpty()) parts += if (node.executable) "[$subcommands]" else "<$subcommands>"
        node.arguments.mapTo(parts, ::format)
        return parts
    }

    private fun format(argument: CommandArgument): String {
        val text = when {
            argument.flag -> "--${argument.name}"
            argument.named -> "--${argument.name} <${argument.name}>"
            argument.greedy -> "<${argument.name}...>"
            else -> "<${argument.name}>"
        }
        return if (argument.optional) "[$text]" else text
    }
}
