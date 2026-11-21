package io.github.shikhasp.netra.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.shikhasp.netra.ui.icons.NetraIcons
import io.github.shikhasp.netra.ui.theme.NetraTheme

/** Screen title, exposed to TalkBack as a heading so users can jump between screens. */
@Composable
fun ScreenHeading(text: String, modifier: Modifier = Modifier, subtitle: String? = null) {
    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = text,
            style = MaterialTheme.typography.headlineLarge,
            color = NetraTheme.colors.text,
            modifier = Modifier.semantics { heading() }
        )
        if (subtitle != null) {
            Spacer(Modifier.size(6.dp))
            Text(subtitle, style = MaterialTheme.typography.bodyLarge, color = NetraTheme.colors.textSecondary)
        }
    }
}

/** Small heading above a group of controls. */
@Composable
fun SectionHeading(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleMedium,
        color = NetraTheme.colors.text,
        modifier = modifier
            .padding(top = 8.dp, bottom = 10.dp)
            .semantics { heading() }
    )
}

/** Back button plus title, for screens below the top level. */
@Composable
fun NetraTopBar(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    backLabel: String = "Back to main menu",
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        NetraIconButton(icon = NetraIcons.Back, contentDescription = backLabel, onClick = onBack)
        Spacer(Modifier.width(14.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall,
            color = NetraTheme.colors.text,
            modifier = Modifier
                .weight(1f)
                .semantics { heading() }
        )
        actions()
    }
}
