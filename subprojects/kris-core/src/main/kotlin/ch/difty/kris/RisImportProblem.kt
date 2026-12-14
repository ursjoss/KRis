package ch.difty.kris

/**
 * A problem encountered while importing a RIS line, e.g. an unknown tag or a value that could not be converted.
 * Provides the [lineNumber] (1-based, empty lines included), the [tag] as found in the line,
 * the untyped [rawValue] and a human-readable [message].
 */
public data class RisImportProblem(
    val lineNumber: Int,
    val tag: String,
    val rawValue: String,
    val message: String,
)
