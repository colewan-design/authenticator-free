package com.example.authenticator.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.authenticator.core.crypto.OtpType
import com.example.authenticator.ui.theme.OtpCodeStyle
import java.util.UUID

/** Everything an account card needs; built by the ViewModel. */
data class AccountCardState(
    val id: UUID,
    val title: String,
    val subtitle: String,
    val color: String,
    val icon: String,
    val type: OtpType,
    val digits: Int,
    val isFavorite: Boolean,
    /** Raw digits, or null when unavailable. */
    val code: String?,
    val secondsRemaining: Int,
    val progress: Float,
    val isExpiring: Boolean,
    val counter: Long,
    val unavailable: Boolean,
)

/**
 * Account card from the reference: service logo, name and subtitle, countdown ring on
 * the right, the code underneath and small square actions beside it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AccountCard(
    state: AccountCardState,
    onCopy: () -> Unit,
    onOpen: () -> Unit,
    onNextCode: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val codeColor by animateColorAsState(
        targetValue = if (state.isExpiring) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
        label = "codeColor",
    )
    val displayCode = state.code ?: "•".repeat(state.digits)
    val spokenCode = state.code?.toCharArray()?.joinToString(" ") ?: "unavailable"
    val description = buildString {
        append(state.title)
        if (state.subtitle.isNotBlank()) append(", ").append(state.subtitle)
        append(", code ").append(spokenCode)
        if (state.type == OtpType.TOTP && state.code != null) {
            append(", ").append(state.secondsRemaining).append(" seconds left")
        }
    }
    val shape = RoundedCornerShape(16.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .combinedClickable(
                onClick = onCopy,
                onClickLabel = "Copy code",
                onLongClick = onOpen,
                onLongClickLabel = "Edit account",
            )
            .padding(start = 14.dp, top = 12.dp, end = 10.dp, bottom = 8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            ServiceAvatar(title = state.title, colorHex = state.color, icon = state.icon, size = 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(
                modifier = Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) { contentDescription = description },
            ) {
                Text(state.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (state.subtitle.isNotBlank()) {
                    Text(
                        state.subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            when (state.type) {
                OtpType.TOTP -> CountdownRing(
                    progress = state.progress,
                    secondsRemaining = state.secondsRemaining,
                    isExpiring = state.isExpiring,
                    size = 36.dp,
                    strokeWidth = 3.dp,
                    modifier = Modifier.padding(end = 4.dp),
                )
                OtpType.HOTP -> IconButton(onClick = onNextCode) {
                    Icon(Icons.Outlined.Refresh, contentDescription = "Generate next code", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = displayCode,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "otpCode",
                ) { code ->
                    Text(
                        text = code,
                        style = OtpCodeStyle,
                        color = if (state.code == null) MaterialTheme.colorScheme.outline else codeColor,
                        // Already announced, digit by digit, in the card description above.
                        modifier = Modifier.clearAndSetSemantics { },
                    )
                }
                if (state.unavailable) {
                    Text(
                        "This account's secret could not be decrypted.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                } else if (state.type == OtpType.HOTP) {
                    Text(
                        "Counter ${state.counter}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            SquareAction(Icons.Outlined.ContentCopy, "Copy code", onCopy, enabled = state.code != null)
            Spacer(Modifier.width(6.dp))
            SquareAction(Icons.Outlined.Edit, "Edit account", onOpen)
        }
    }
}

/** Small blue square action from the reference cards (48dp touch target). */
@Composable
fun SquareAction(icon: ImageVector, description: String, onClick: () -> Unit, enabled: Boolean = true) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(40.dp)) {
        Box(
            Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = description,
                tint = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                modifier = Modifier.size(16.dp),
            )
        }
    }
}
