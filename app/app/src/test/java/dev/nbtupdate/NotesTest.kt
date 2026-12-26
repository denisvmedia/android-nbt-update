package dev.nbtupdate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesTest {
    private fun lines(markdown: String) = notes(markdown).map { "${it.kind}${if (it.level > 0) it.level else ""}: ${it.text}" }

    @Test fun `keeps what is new and drops the rest`() = assertEquals(
        listOf(
            "Text: This is a pre-release: the newest fixes.",
            "Text: Delete your option files first.",
            "Head2: What's fixed",
            "Head3: Cluster and head-up display",
            "Point: 6WA clusters set themselves up now. Your old files still work.",
            "Point: Hold BACK and press OPTION, see the changelog.",
            "Text: One more line that goes on here.",
        ),
        lines(
            """
            **This is a pre-release: the newest fixes.**

            ## 📦 Install or update

            | You have | Download |
            |---|---|
            | **Windows** | [x.exe](https://example.org/x.exe) |

            **You don't have to uninstall.**

            > [!IMPORTANT]
            > Delete your option files
            > first.

            ### For Linux
            - unpack it

            ## 🔧 What's fixed

            ### 🧭 Cluster and head-up display
            - **6WA clusters** set themselves up now.
              Your old files still work.
            - Hold <kbd>BACK</kbd> and press `OPTION`, see the [changelog](https://example.org/a).

            One more line
            that goes on here.

            ## Empty

            ## 💙 Thank you
            **Wrote the code:** somebody

            <details>
            <summary>Every single commit</summary>

            - [f258004](https://example.org/c) changelog

            </details>
            """.trimIndent(),
        ),
    )

    @Test fun `bold parts stay bold`() = assertEquals(
        listOf(Span("6WA clusters", true), Span(" set themselves up")), notes("- **6WA clusters** set themselves up").single().spans,
    )

    @Test fun `nothing out of nothing`() {
        assertTrue(notes("").isEmpty())
        assertTrue(notes("\r\n<!-- x -->\r\n").isEmpty())
    }
}
