package io.github.jn0v.traceglass.feature.update

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp

/** Says that a newer version is out. Where it may show is the app's choice, not its own. */
@Composable
fun UpdateBanner(
    version: String,
    onDownload: () -> Unit,
    onLater: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.widthIn(max = 480.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        shadowElevation = 4.dp
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 8.dp, bottom = 8.dp)) {
            Text(
                text = stringResource(R.string.update_available, version),
                style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier
                    .padding(end = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
            )
            // The buttons go on two lines when a large font leaves no room for one.
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)
            ) {
                TextButton(onClick = onLater) {
                    Text(stringResource(R.string.update_later))
                }
                Button(onClick = onDownload) {
                    Text(stringResource(R.string.update_download))
                }
            }
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun UpdateBannerPreview() {
    MaterialTheme {
        UpdateBanner(version = "1.2.3", onDownload = {}, onLater = {})
    }
}
