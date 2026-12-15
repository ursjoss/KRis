package ch.difty.kris.implementation

import ch.difty.kris.RisImportProblem
import ch.difty.kris.RisImportProblem.Kind
import ch.difty.kris.RisImportProblem.Kind.INVALID_VALUE
import ch.difty.kris.RisImportProblem.Kind.TRUNCATED
import ch.difty.kris.RisImportProblem.Kind.UNKNOWN_TAG
import ch.difty.kris.RisImportProblem.Severity.ERROR
import ch.difty.kris.RisImportResult
import ch.difty.kris.TAG_SEPARATOR
import ch.difty.kris.domain.RisRecord
import ch.difty.kris.domain.RisTag
import ch.difty.kris.domain.RisType
import ch.difty.kris.truncatedTo

private val TAG_LENGTH = RisTag.ER.name.length
private val START_INDEX_VALUE = TAG_LENGTH + TAG_SEPARATOR.length
private const val BYTE_ORDER_MARK = "\uFEFF"
private val END_OF_RECORD = Regex("ER  -( |$)")

/**
 * Assembles [RisImportResult]s from RIS lines, accepted one by one.
 * Every problem with severity [RisImportProblem.Severity.ERROR] is delegated to [handleError] (strategy).
 * If [handleError] returns normally, the error is collected and the offending line is skipped.
 * Warnings (e.g. truncated values) are collected without involving [handleError].
 */
internal class RisRecordAssembler(private val handleError: (RisImportProblem) -> Unit) {

    private var record = RisRecord()
    private var problems = mutableListOf<RisImportProblem>()
    private var previousTag: RisTag? = null
    private var lineNumber = 0

    /**
     * Accepts the next line. Returns the completed [RisImportResult] if the line ends a record, null otherwise.
     */
    fun accept(rawLine: String): RisImportResult? {
        lineNumber++
        val line = rawLine.removeSuffix("\r\n").removeSuffix("\n").removeSuffix("\r")
            .let { if (lineNumber == 1) it.removePrefix(BYTE_ORDER_MARK) else it }
        return when {
            line.isBlank() -> null
            line.isEndOfRecord() -> completeRecord()
            else -> {
                previousTag = record.fillFrom(line)
                null
            }
        }
    }

    private fun String.isEndOfRecord() = END_OF_RECORD.matchesAt(this, 0)

    private fun completeRecord(): RisImportResult = RisImportResult(record, problems).also {
        record = RisRecord()
        problems = mutableListOf()
    }

    private fun report(problem: RisImportProblem) {
        if (problem.severity == ERROR) handleError(problem)
        problems += problem
    }

    /**
     * Fills the tag and the respective value into the [RisRecord] (receiver).
     * Problems are [report]ed: on errors (unknown tag, unparsable value) the line is skipped,
     * on warnings (value truncated) the truncated value is kept.
     * Returns the tag as context for parsing the next line.
     */
    private fun RisRecord.fillFrom(line: String): RisTag? {
        if (line.length < START_INDEX_VALUE + 1)
            return previousTag

        val tagName = line.substring(0, TAG_LENGTH)
        val rawValue = line.substring(START_INDEX_VALUE).trim()
        fun problem(kind: Kind, reason: String) =
            RisImportProblem(kind, lineNumber, tagName, rawValue, "$reason in line $lineNumber")

        val tag = RisTag.fromName(tagName) ?: RisTag.AB.takeIf { previousTag == RisTag.AB }
        if (tag == null)
            report(problem(UNKNOWN_TAG, "Unable to parse tag '$tagName'"))
        else
            tag.typeSafeValueFrom(rawValue)?.let { tag.setInto(this, it) }
                ?: report(problem(INVALID_VALUE, "Unable to parse value of tag '$tagName'"))
        tag?.maxLength?.takeIf { rawValue.length > it }?.let {
            report(problem(TRUNCATED, "Value of tag '$tagName' truncated to $it characters"))
        }
        return tag ?: previousTag
    }

    /** Returns the value converted to the type of the tag - or null if it cannot be converted. */
    private fun RisTag.typeSafeValueFrom(rawValue: String): Any? = when (kClass) {
        RisType::class -> RisType.entries.firstOrNull { it.name == rawValue }
        else -> rawValue.truncatedTo(maxLength)
    }
}
