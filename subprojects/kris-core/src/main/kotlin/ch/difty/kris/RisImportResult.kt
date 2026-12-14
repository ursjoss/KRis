package ch.difty.kris

import ch.difty.kris.domain.RisRecord

/**
 * The imported [record] together with the [problems] encountered while importing it.
 * Fields with an unparsable value are left unset in the [record], truncated values are kept truncated.
 */
public data class RisImportResult(
    val record: RisRecord,
    val problems: List<RisImportProblem>,
)
