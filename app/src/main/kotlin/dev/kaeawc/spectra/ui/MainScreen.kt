package dev.kaeawc.spectra.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.unit.dp
import dev.kaeawc.spectra.MainState
import dev.kaeawc.spectra.R
import dev.kaeawc.spectra.apps.InstalledApp
import dev.kaeawc.spectra.net.ExerciseResult
import uniffi.spectra_mobile_core.Finding

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MainScreen(state: MainState, onExercise: () -> Unit, modifier: Modifier = Modifier) {
    LazyColumn(
        modifier =
            modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .semantics { testTagsAsResourceId = true }
                .testTag(TestTags.MAIN_LIST),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item { CoreCard(state) }
        item { ConsentCard() }
        item { ExerciseCard(state, onExercise) }
        state.exercise?.let { results ->
            items(results, key = { "exercise-${it.host}" }) { ExerciseRow(it) }
        }
        item { FindingsHeader(state) }
        val findings = state.report?.findings.orEmpty()
        items(findings.size, key = { "finding-$it" }) { index ->
            FindingRow(index, findings[index])
        }
        item { AppsHeader(state.apps) }
        state.apps?.let { apps -> items(apps, key = { "app-${it.packageName}" }) { AppRow(it) } }
    }
}

@Composable
private fun CoreCard(state: MainState) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.core_title), style = MaterialTheme.typography.titleLarge)
            Text(
                stringResource(R.string.core_source, state.coreSource),
                Modifier.testTag(TestTags.CORE_SOURCE),
            )
            val caps = state.capabilities
            when {
                state.coreError != null ->
                    Text(
                        stringResource(R.string.core_error, state.coreError),
                        Modifier.testTag(TestTags.CORE_ERROR),
                        color = MaterialTheme.colorScheme.error,
                    )
                caps == null -> Text(stringResource(R.string.core_starting))
                else ->
                    Text(
                        stringResource(
                            R.string.core_capabilities,
                            caps.tier.name.lowercase(),
                            caps.trackers.toString(),
                            caps.persistence.toString(),
                            caps.packetCapture.toString(),
                        ),
                        Modifier.testTag(TestTags.CORE_CAPABILITIES),
                    )
            }
            state.report?.stats?.let { s ->
                Text(
                    stringResource(
                        R.string.core_stats,
                        s.packets.toLong(),
                        s.flowsCreated.toLong(),
                        s.dnsResponses.toLong(),
                        s.decodeErrors.toLong(),
                    ),
                    Modifier.testTag(TestTags.CORE_STATS),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            state.report?.intel?.let { intel ->
                Text(
                    stringResource(
                        R.string.intel_info,
                        intel.datasetVersion,
                        intel.loadError ?: intel.attribution,
                    ),
                    Modifier.testTag(TestTags.INTEL_INFO),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

@Composable
private fun ConsentCard() {
    var open by rememberSaveable { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth().testTag(TestTags.CONSENT_CARD)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.consent_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(stringResource(R.string.consent_body))
            OutlinedButton(onClick = { open = true }, Modifier.testTag(TestTags.CONSENT_BUTTON)) {
                Text(stringResource(R.string.consent_learn_more))
            }
        }
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            confirmButton = {
                TextButton(onClick = { open = false }) {
                    Text(stringResource(R.string.consent_dialog_close))
                }
            },
            title = { Text(stringResource(R.string.consent_dialog_title)) },
            text = { Text(stringResource(R.string.consent_dialog_body)) },
            modifier = Modifier.testTag(TestTags.CONSENT_DIALOG),
        )
    }
}

@Composable
private fun ExerciseCard(state: MainState, onExercise: () -> Unit) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.exercise_title),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(stringResource(R.string.exercise_body))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = onExercise,
                    enabled = !state.exercising,
                    modifier = Modifier.testTag(TestTags.EXERCISE_BUTTON),
                ) {
                    Text(
                        stringResource(
                            if (state.exercising) R.string.exercise_running
                            else R.string.exercise_button,
                        ),
                    )
                }
                if (state.exercising) CircularProgressIndicator()
            }
            state.ingest?.let { ingest ->
                Text(
                    stringResource(
                        R.string.exercise_ingest,
                        ingest.packets,
                        ingest.decoded,
                        state.persisted.orEmpty(),
                    ),
                    Modifier.testTag(TestTags.EXERCISE_INGEST),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            state.exercise?.let { results ->
                Text(
                    stringResource(
                        R.string.exercise_results,
                        results.size,
                        results.count { it.httpStatus != null },
                    ),
                    Modifier.testTag(TestTags.EXERCISE_RESULTS),
                )
            }
        }
    }
}

@Composable
private fun ExerciseRow(result: ExerciseResult) {
    Column(Modifier.fillMaxWidth().testTag(TestTags.exerciseResult(result.host))) {
        val status = result.httpStatus
        Text(
            if (status != null) {
                stringResource(
                    R.string.exercise_ok,
                    result.host,
                    status,
                    result.bytesReceived,
                    result.millis,
                )
            } else {
                stringResource(R.string.exercise_failed, result.host, result.error.orEmpty())
            },
        )
        Text(
            stringResource(
                R.string.exercise_addresses,
                result.addresses.joinToString { it.hostAddress.orEmpty() },
            ),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@Composable
private fun FindingsHeader(state: MainState) {
    Column(Modifier.testTag(TestTags.FINDINGS)) {
        Text(stringResource(R.string.findings_title), style = MaterialTheme.typography.titleMedium)
        if (state.report?.findings.isNullOrEmpty()) {
            Text(stringResource(R.string.findings_none), Modifier.testTag(TestTags.FINDINGS_EMPTY))
        }
    }
}

@Composable
private fun FindingRow(index: Int, finding: Finding) {
    Column(Modifier.fillMaxWidth().testTag(TestTags.finding(index))) {
        Text(
            stringResource(
                R.string.finding_line,
                finding.severity.name.lowercase(),
                finding.ruleId,
                finding.tracker.name,
            ),
            style = MaterialTheme.typography.labelLarge,
        )
        Text(finding.message, style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun AppsHeader(apps: List<InstalledApp>?) {
    Column(Modifier.testTag(TestTags.APPS_HEADER)) {
        Text(stringResource(R.string.apps_title), style = MaterialTheme.typography.titleMedium)
        Text(
            if (apps == null) stringResource(R.string.apps_loading)
            else stringResource(R.string.apps_count, apps.size),
        )
    }
}

@Composable
private fun AppRow(app: InstalledApp) {
    val none = stringResource(R.string.none)
    Column(Modifier.fillMaxWidth().testTag(TestTags.app(app.packageName))) {
        Text(app.label, style = MaterialTheme.typography.labelLarge)
        Text(app.packageName, style = MaterialTheme.typography.bodySmall)
        Text(
            stringResource(
                R.string.app_permissions,
                app.permissions
                    .joinToString { it.removePrefix("android.permission.") }
                    .ifEmpty { none },
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        Text(
            if (app.hostsError != null) {
                stringResource(R.string.app_hosts_unreadable, app.hostsError)
            } else {
                stringResource(
                    R.string.app_hosts,
                    app.hosts
                        .joinToString { host ->
                            buildString {
                                append(if (host.includeSubdomains) "*.${host.host}" else host.host)
                                if (host.cleartextAllowed) append(" (cleartext)")
                            }
                        }
                        .ifEmpty { none },
                )
            },
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
