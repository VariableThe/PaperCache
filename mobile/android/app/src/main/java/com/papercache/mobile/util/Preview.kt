package com.papercache.mobile.util

internal enum class BlockKind { TEXT, HEADING, QUOTE, LIST, CODE, TASK, DIVIDER, SPACE }

internal data class PreviewLine(
    val text: String,
    val kind: BlockKind = BlockKind.TEXT,
    val source: String = "",
    val checked: Boolean = false,
)

private val fenced = Regex("^ {0,3}([`]{3,}|~{3,})(.*)$")
private val heading = Regex("^ {0,3}#{1,6} +(.*)$")
private val paperCheck = Regex("^\\s*(/checked|/check|/task-done|/task)(?:\\s+(.*))?$")
private val markdownCheck = Regex("^\\s*(?:[-*+]|\\d+[.)])\\s+\\[([ xX])\\]\\s*(.*)$")
private val list = Regex("^\\s*(?:[-*+]|\\d+[.)])\\s+(.*)$")
private val rule = Regex("^ {0,3}(?:-{3,}|\\*{3,}|_{3,})\\s*$")

internal fun previewLines(content: String): List<PreviewLine> {
    var fence: String? = null
    return content.split('\n').map { source ->
        val line = source.removeSuffix("\r")
        val marker = fenced.matchEntire(line)
        val openFence = fence
        val paper = if (openFence == null) paperCheck.matchEntire(line) else null
        val markdown = if (openFence == null) markdownCheck.matchEntire(line) else null
        when {
            openFence != null -> {
                val closing = marker?.groups?.get(1)?.value
                if (closing != null && closing[0] == openFence[0] && closing.length >= openFence.length &&
                    marker.groups[2]?.value.isNullOrBlank()
                ) {
                    fence = null
                    PreviewLine("", BlockKind.SPACE)
                } else PreviewLine(line, BlockKind.CODE)
            }
            marker != null -> {
                fence = marker.groupValues[1]
                PreviewLine("", BlockKind.SPACE)
            }
            paper != null -> PreviewLine(
                paper.groupValues[2], BlockKind.TASK, source,
                paper.groupValues[1] in setOf("/checked", "/task-done"),
            )
            markdown != null -> PreviewLine(
                markdown.groupValues[2], BlockKind.TASK, source, !markdown.groupValues[1].isBlank(),
            )
            heading.matches(line) -> PreviewLine(heading.matchEntire(line)!!.groupValues[1], BlockKind.HEADING)
            line.startsWith("> ") -> PreviewLine(line.drop(2), BlockKind.QUOTE)
            rule.matches(line) -> PreviewLine("", BlockKind.DIVIDER)
            list.matches(line) -> PreviewLine(list.matchEntire(line)!!.groupValues[1], BlockKind.LIST)
            line.isBlank() -> PreviewLine("", BlockKind.SPACE)
            else -> PreviewLine(line)
        }
    }
}

/** Update only this matched task and preserve every other byte, including line endings. */
internal fun toggleTask(content: String, index: Int, expected: String): String {
    if (index < 0) return content
    val lines = content.split('\n').toMutableList()
    if (lines.getOrNull(index) != expected || previewLines(content)[index].kind != BlockKind.TASK) return content
    val line = expected.removeSuffix("\r")
    val paper = paperCheck.matchEntire(line)?.groups?.get(1)
    val markdown = markdownCheck.matchEntire(line)?.groups?.get(1)
    lines[index] = when {
        paper != null -> expected.replaceRange(paper.range, when (paper.value) {
            "/checked" -> "/check"
            "/check" -> "/checked"
            "/task-done" -> "/task"
            else -> "/task-done"
        })
        markdown != null -> expected.replaceRange(markdown.range, if (markdown.value == " ") "x" else " ")
        else -> return content
    }
    return lines.joinToString("\n")
}
