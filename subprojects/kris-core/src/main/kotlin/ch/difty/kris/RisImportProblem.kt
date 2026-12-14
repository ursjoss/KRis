package ch.difty.kris

/**
 * A problem encountered while importing a RIS line, e.g. an unknown tag or a value that could not be converted.
 */
internal data class RisImportProblem(
    val lineNumber: Int,
    val tag: String,
    val rawValue: String,
    val message: String,
)
