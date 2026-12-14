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
     * Parses the lines into [RisImportResult]s, delegating every problem encountered to [onProblem].
     * If [onProblem] returns normally, the problem is collected and the offending line is skipped.
     */
    private fun parse(lineFlow: Flow<String>, onProblem: (RisImportProblem) -> Unit): Flow<RisImportResult> = flow {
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
                    previousTag = record.fillFrom(line, index + 1, previousTag) { problem ->
                        onProblem(problem)
                        problems += problem
                    }
                }
            }
    }

    private fun String.isEndOfRecord() = startsWith(RisTag.ER.name)

    /**
     * Fills the tag and the respective value into the [RisRecord] (receiver).
     * Problems (unknown tag, unparsable value) are delegated to [onProblem], skipping the line.
     * Returns the tag as context for parsing the next line.
     */
    private fun RisRecord.fillFrom(
        line: String,
        lineNumber: Int,
        previousTag: RisTag?,
        onProblem: (RisImportProblem) -> Unit,
    ): RisTag? {
        if (line.length < START_INDEX_VALUE + 1)
            return previousTag

        val tagName = line.substring(0, TAG_LENGTH)
        val rawValue = line.substring(START_INDEX_VALUE).trim()
        fun report(reason: String) =
            onProblem(RisImportProblem(lineNumber, tagName, rawValue, "$reason in line $lineNumber: '$line'"))

        val tag = RisTag.fromName(tagName) ?: RisTag.AB.takeIf { previousTag == RisTag.AB }
        if (tag == null)
            report("Unable to parse tag '$tagName'")
        else
            tag.typeSafeValueFrom(rawValue)?.let { tag.setInto(this, it) }
                ?: report("Unable to parse value of tag '$tagName'")
        return tag ?: previousTag
    }

    /** Returns the value converted to the type of the tag - or null if it cannot be converted. */
    private fun RisTag.typeSafeValueFrom(rawValue: String): Any? = when (kClass) {
        RisType::class -> RisType.entries.firstOrNull { it.name == rawValue }
        else -> rawValue.truncatedTo(maxLength)
    }
}
