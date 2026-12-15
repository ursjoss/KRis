package ch.difty.kris

/**
 * A problem encountered while importing a RIS line, e.g. an unknown tag or a value that could not be converted.
 * Provides the [kind] of problem (suitable e.g. as key for translated messages), the [lineNumber]
 * (1-based, empty lines included), the [tag] as found in the line, the untyped [rawValue]
 * and a human-readable (english) [message].
 */
public data class RisImportProblem(
    val kind: Kind,
    val lineNumber: Int,
    val tag: String,
    val rawValue: String,
    val message: String,
) {

    /** The kind of problem encountered while importing. */
    public enum class Kind {
        /** The line starts with a tag unknown to KRis. */
        UNKNOWN_TAG,

        /** The value cannot be converted to the type of the tag, e.g. an unknown reference type in `TY`. */
        INVALID_VALUE,

        /** The value exceeds the maximum length of the tag and was truncated. */
        TRUNCATED,
    }
}
