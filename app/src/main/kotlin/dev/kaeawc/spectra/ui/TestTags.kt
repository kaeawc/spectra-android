package dev.kaeawc.spectra.ui

/**
 * Stable test tags. The screen's root sets `testTagsAsResourceId`, so uiautomator and `uiautomator
 * dump` report each tag, as written, as the node's resource-id.
 */
object TestTags {
    const val MAIN_LIST = "main_list"
    const val CORE_SOURCE = "core_source"
    const val CORE_CAPABILITIES = "core_capabilities"
    const val CORE_STATS = "core_stats"
    const val CORE_ERROR = "core_error"
    const val INTEL_INFO = "intel_info"
    const val CONSENT_CARD = "consent_card"
    const val CONSENT_BUTTON = "consent_button"
    const val CONSENT_DIALOG = "consent_dialog"
    const val EXERCISE_BUTTON = "exercise_button"
    const val EXERCISE_RESULTS = "exercise_results"
    const val EXERCISE_INGEST = "exercise_ingest"
    const val FINDINGS = "findings"
    const val FINDINGS_EMPTY = "findings_empty"
    const val APPS_HEADER = "apps_header"

    fun exerciseResult(host: String) = "exercise_result_$host"

    fun finding(index: Int) = "finding_$index"

    fun app(packageName: String) = "app_$packageName"
}
