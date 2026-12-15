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

    /** The severity of the problem, derived from its [kind]. */
    val severity: Severity get() = kind.severity

    /** The kind of problem encountered while importing, with its [severity]. */
    public enum class Kind(public val severity: Severity) {
        /** The line starts with a tag unknown to KRis. */
        UNKNOWN_TAG(Severity.ERROR),

        /** The value cannot be converted to the type of the tag, e.g. an unknown reference type in `TY`. */
        INVALID_VALUE(Severity.ERROR),

        /** The value exceeds the maximum length of the tag and was truncated. */
        TRUNCATED(Severity.WARNING),

        /** The line is neither a tag line nor a continuation of a preceding tag, e.g. a header line. */
        ORPHAN_LINE(Severity.ERROR),

        /** The input ended without end of record tag (`ER`) for the last record. The record is delivered anyway. */
        UNTERMINATED_RECORD(Severity.WARNING),
    }

    /** The severity of a problem. */
    public enum class Severity {
        /** The line could not be imported. The strict import throws a [KRisException]. */
        ERROR,

        /** The line was imported with a deviation, e.g. truncated. The strict import continues silently. */
        WARNING,
    }
}
