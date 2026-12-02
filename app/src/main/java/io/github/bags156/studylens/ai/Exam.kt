package io.github.bags156.studylens.ai

/** Which exam the questions are for: it sets the tutor's framing and which part of the tax sheet is sent. */
enum class Exam(val key: String, val label: String, val full: String, val sheet: List<String>) {
    EA1("ea1", "EA Part 1", "IRS Enrolled Agent Special Enrollment Examination, Part 1 (Individuals)", listOf("GENERAL", "PART1")),
    EA2("ea2", "EA Part 2", "IRS Enrolled Agent Special Enrollment Examination, Part 2 (Businesses)", listOf("GENERAL", "PART2")),
    EA3("ea3", "EA Part 3", "IRS Enrolled Agent Special Enrollment Examination, Part 3 (Representation, Practices and Procedures)", listOf("GENERAL", "PART3")),
    REG("reg", "CPA REG", "CPA exam, Taxation and Regulation (REG)", listOf("GENERAL", "PART1", "PART2")),
    TCP("tcp", "CPA TCP", "CPA exam, Tax Compliance and Planning (TCP)", listOf("GENERAL", "PART1", "PART2")),
    FAR("far", "CPA FAR", "CPA exam, Financial Accounting and Reporting (FAR)", emptyList()),
    AUD("aud", "CPA AUD", "CPA exam, Auditing and Attestation (AUD)", emptyList()),
    BAR("bar", "CPA BAR", "CPA exam, Business Analysis and Reporting (BAR)", emptyList()),
    ISC("isc", "CPA ISC", "CPA exam, Information Systems and Controls (ISC)", emptyList()),
    ;

    val isCpa: Boolean get() = key in setOf("reg", "tcp", "far", "aud", "bar", "isc")

    companion object {
        fun of(key: String?): Exam = entries.firstOrNull { it.key == key } ?: EA1
    }
}
