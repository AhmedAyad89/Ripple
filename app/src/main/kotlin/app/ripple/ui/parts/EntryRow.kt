package app.ripple.ui.parts

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/** One entry in a list: the same row on Today, in Overview's day view and in search. */
@Composable
fun EntryRow(
    @DrawableRes icon: Int,
    title: String,
    detail: String?,
    time: String,
    /** Null for a row that opens nothing. */
    onClick: (() -> Unit)?,
    modifier: Modifier = Modifier,
    /** The app is busy with it: a green mark. */
    waiting: Boolean = false,
    /** What stands in place of the time, such as a way to try again. */
    action: (@Composable () -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val type = MaterialTheme.typography
    Row(
        modifier
            .fillMaxWidth()
            .then(
                // Either way a screen reader reads the row as one.
                if (onClick != null) {
                    Modifier.clickable(onClick = onClick)
                } else {
                    Modifier.semantics(mergeDescendants = true) {}
                }
            )
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(
                34.dp
            ).background(if (waiting) colors.primaryContainer else colors.surfaceVariant, CircleShape),
            Alignment.Center
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                Modifier.size(18.dp),
                tint = if (waiting) colors.primary else colors.onSurfaceVariant
            )
        }
        Column(Modifier.weight(1f), Arrangement.spacedBy(2.dp)) {
            Text(
                title,
                color = colors.onSurface,
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
                style = type.titleMedium
            )
            if (detail != null) {
                Text(
                    detail,
                    color = colors.onSurfaceVariant,
                    overflow = TextOverflow.Ellipsis,
                    maxLines = 2,
                    style = type.bodySmall
                )
            }
        }
        if (action != null) action() else Text(time, color = colors.onSurfaceVariant, style = type.bodySmall)
    }
}
