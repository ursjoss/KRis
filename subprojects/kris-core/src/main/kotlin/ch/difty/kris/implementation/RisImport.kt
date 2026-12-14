package ch.difty.kris.implementation

import ch.difty.kris.KRisException
import ch.difty.kris.RisImportProblem
import ch.difty.kris.RisImportResult
import ch.difty.kris.TAG_SEPARATOR
import ch.difty.kris.domain.RisRecord
import ch.difty.kris.domain.RisTag
import ch.difty.kris.domain.RisType
import ch.difty.kris.truncatedTo
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.filterNot
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.withIndex

private val TAG_LENGTH = RisTag.ER.name.length
private val START_INDEX_VALUE = TAG_LENGTH + TAG_SEPARATOR.length

internal object RisImport {

    /**
     * Converts a flow of [String]s, conforming to the RIS format into a flow of [RisRecord]s.
     * Throws a [KRisException] on the first problem encountered.
     */
    internal fun process(lineFlow: Flow<String>): Flow<RisRecord> =
        parse(lineFlow) { problem -> throw KRisException(problem.message) }.map { it.record }

    /**
     * Converts a flow of [String]s, conforming to the RIS format into a flow of [RisImportResult]s,
     * reporting the problems encountered instead of throwing.
     */
    internal fun processWithProblems(lineFlow: Flow<String>): Flow<RisImportResult> = parse(lineFlow) {}

    /**
     * Parses the lines into [RisImportResult]s, delegating every error encountered to [handleError] (strategy).
     * If [handleError] returns normally, the error is collected and the offending line is skipped.
     * Warnings (e.g. truncated values) are collected without involving [handleError].
     */
    private fun parse(lineFlow: Flow<String>, handleError: (RisImportProblem) -> Unit): Flow<RisImportResult> = flow {
        var record = RisRecord()
        var problems = mutableListOf<RisImportProblem>()
        var previousTag: RisTag? = null

        lineFlow.filterNotNull()
            .withIndex()
            .filterNot { (_, line) -> line.isEmpty() }
            .collect { (index, l) ->
                val line = l.removeSuffix("\r\n").removeSuffix("\n").removeSuffix("\r")
                if (line.isEndOfRecord()) {
                    emit(RisImportResult(record, problems))
                    record = RisRecord()
                    problems = mutableListOf()
                } else {
                    previousTag = record.fillFrom(
                        line,
                        index + 1,
                        previousTag,
                        onError = { problem ->
                            handleError(problem)
                            problems += problem
                        },
                        onWarning = { problem -> problems += problem },
                    )
                }
            }
    }

    private fun String.isEndOfRecord() = startsWith(RisTag.ER.name)

    /**
     * Fills the tag and the respective value into the [RisRecord] (receiver).
     * Errors (unknown tag, unparsable value) are delegated to [onError], skipping the line.
     * Warnings (value truncated) are delegated to [onWarning], keeping the truncated value.
     * Returns the tag as context for parsing the next line.
     */
    private fun RisRecord.fillFrom(
        line: String,
        lineNumber: Int,
        previousTag: RisTag?,
        onError: (RisImportProblem) -> Unit,
        onWarning: (RisImportProblem) -> Unit,
    ): RisTag? {
        if (line.length < START_INDEX_VALUE + 1)
            return previousTag

        val tagName = line.substring(0, TAG_LENGTH)
        val rawValue = line.substring(START_INDEX_VALUE).trim()
        fun problem(reason: String) =
            RisImportProblem(lineNumber, tagName, rawValue, "$reason in line $lineNumber: '$line'")

        val tag = RisTag.fromName(tagName) ?: RisTag.AB.takeIf { previousTag == RisTag.AB }
        if (tag == null)
            onError(problem("Unable to parse tag '$tagName'"))
        else
            tag.typeSafeValueFrom(rawValue)?.let { tag.setInto(this, it) }
                ?: onError(problem("Unable to parse value of tag '$tagName'"))
        tag?.maxLength?.takeIf { rawValue.length > it }?.let {
            onWarning(problem("Value of tag '$tagName' truncated to $it characters"))
        }
        return tag ?: previousTag
    }

    /** Returns the value converted to the type of the tag - or null if it cannot be converted. */
    private fun RisTag.typeSafeValueFrom(rawValue: String): Any? = when (kClass) {
        RisType::class -> RisType.entries.firstOrNull { it.name == rawValue }
        else -> rawValue.truncatedTo(maxLength)
    }
}
