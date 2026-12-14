package ch.difty.kris

import ch.difty.kris.domain.RisRecord

/**
 * The imported [record] together with the [problems] encountered while importing it.
 * Fields affected by a problem are left unset in the [record].
 */
public data class RisImportResult(
    val record: RisRecord,
    val problems: List<RisImportProblem>,
)
