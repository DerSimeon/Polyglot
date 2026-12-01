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

import lol.simeon.polyglot.exception.PolyglotException
import java.util.Locale
import java.util.ResourceBundle

/**
 * The built-in texts, shipped as the resource bundle [BUNDLE] in English (default) and German (`de`).
 * Other locales fall back to English, never to the JVM default locale. [locale] is read on every
 * message, so a manager can switch it at any time. See [ResourceBundleMessageProvider] for the keys
 * and placeholders; override the manager's `messageProvider` to replace the texts.
 */
public class DefaultMessageProvider<S>(private val locale: () -> Locale) : MessageProvider<S> {

    public constructor(locale: Locale = Locale.ENGLISH) : this({ locale })

    override fun format(sender: S, error: PolyglotException): String =
        ResourceBundleMessageProvider.format(ResourceBundle.getBundle(BUNDLE, locale(), NO_FALLBACK), error)

    public companion object {
        /** Base name of the bundled message texts. */
        public const val BUNDLE: String = "lol.simeon.polyglot.messages"

        private val NO_FALLBACK = ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES)
    }
}
