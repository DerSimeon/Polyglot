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

package lol.simeon.polyglot.message

import lol.simeon.polyglot.exception.ArgumentParseException
import lol.simeon.polyglot.exception.CommandExecutionException
import lol.simeon.polyglot.exception.GuardRejectedException
import lol.simeon.polyglot.exception.MissingArgumentException
import lol.simeon.polyglot.exception.NoPermissionException
import lol.simeon.polyglot.exception.PolyglotException
import lol.simeon.polyglot.exception.TooManyArgumentsException
import lol.simeon.polyglot.exception.UnknownCommandException
import java.util.ResourceBundle

/**
 * Formats errors from a [ResourceBundle]. Templates use named placeholders or their positional
 * index (`{0}`, `{1}`, … in the order listed):
 *
 * | key | placeholders |
 * |---|---|
 * | `polyglot.unknownCommand` / `polyglot.unknownSubcommand` | `{input}` |
 * | `polyglot.noPermission` | `{permission}` |
 * | `polyglot.missingArgument` | `{argument}` |
 * | `polyglot.invalidArgument` | `{input}`, `{argument}`, `{type}`, `{reason}` |
 * | `polyglot.tooManyArguments` | `{input}` (the leftover tokens) |
 * | `polyglot.executionError` | `{command}` |
 * | `polyglot.guardRejected` | `{reason}` |
 *
 * Every key additionally gets `{command}` (path such as `rpzeit set-override`) and `{usage}` (usage
 * line without leading slash), for example `polyglot.missingArgument=Usage: /{usage}`. Falls back to
 * the exception's own message when a key is missing.
 */
public class ResourceBundleMessageProvider<S>(
    private val bundle: ResourceBundle,
) : MessageProvider<S> {

    override fun format(sender: S, error: PolyglotException): String = format(bundle, error)

    internal companion object {
        fun format(bundle: ResourceBundle, error: PolyglotException): String {
            val (key, values) = describe(error)
            val template = templateFor(bundle, key) ?: return error.message ?: key.bundleKey
            var result = template
            values.entries.forEachIndexed { index, (name, value) ->
                result = result.replace("{$name}", value).replace("{$index}", value)
            }
            return result
        }

        private fun templateFor(bundle: ResourceBundle, key: MessageKey): String? = when {
            bundle.containsKey(key.bundleKey) -> bundle.getString(key.bundleKey)
            key == MessageKey.UNKNOWN_SUBCOMMAND -> templateFor(bundle, MessageKey.UNKNOWN_COMMAND)
            else -> null
        }

        // the first values keep the positional order of 1.2.x templates
        private fun describe(error: PolyglotException): Pair<MessageKey, Map<String, String>> {
            val (key, values) = when (error) {
                is UnknownCommandException -> {
                    val key = if (error.commandPath.isEmpty()) MessageKey.UNKNOWN_COMMAND else MessageKey.UNKNOWN_SUBCOMMAND
                    key to listOf("input" to error.input)
                }
                is NoPermissionException -> MessageKey.NO_PERMISSION to listOf("permission" to error.node)
                is MissingArgumentException -> MessageKey.MISSING_ARGUMENT to listOf("argument" to error.argumentName)
                is TooManyArgumentsException -> MessageKey.TOO_MANY_ARGUMENTS to listOf("input" to error.input)
                is ArgumentParseException -> MessageKey.INVALID_ARGUMENT to listOf(
                    "input" to error.input,
                    "argument" to error.argumentName,
                    "type" to error.expectedType,
                    "reason" to (error.reason ?: "expected ${error.expectedType}"),
                )
                is CommandExecutionException -> MessageKey.EXECUTION_ERROR to emptyList()
                is GuardRejectedException -> MessageKey.GUARD_REJECTED to listOf("reason" to error.reason)
            }
            return key to linkedMapOf(*values.toTypedArray(), "command" to error.commandPath, "usage" to error.usage)
        }
    }
}
