package jp.nananek.elaws.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import jp.nananek.elaws.ui.theme.ElawsAccent
import jp.nananek.elaws.ui.theme.ElawsAccentSoft
import jp.nananek.elaws.ui.theme.ElawsMuted
import jp.nananek.elaws.ui.theme.ElawsSurfaceMuted
import jp.nananek.elaws.util.RevisionStatus

@Composable
fun RevisionBadge(status: RevisionStatus, modifier: Modifier = Modifier) {
    val (background, foreground) = when (status) {
        RevisionStatus.Current -> ElawsAccentSoft to ElawsAccent
        RevisionStatus.Past -> ElawsSurfaceMuted to ElawsMuted
        RevisionStatus.Future -> Color(0xFFFBF1DC) to Color(0xFF6B4D13)
    }
    Text(
        status.label,
        style = MaterialTheme.typography.labelSmall,
        color = foreground,
        modifier = modifier
            .background(background, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}

@Composable
fun AutoLatestBadge(modifier: Modifier = Modifier) {
    Text(
        "自動最新",
        style = MaterialTheme.typography.labelSmall,
        color = ElawsAccent,
        modifier = modifier
            .background(ElawsAccentSoft, RoundedCornerShape(4.dp))
            .padding(horizontal = 5.dp, vertical = 1.dp),
    )
}
