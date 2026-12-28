package com.example.authenticator.features.passwords

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.Favorite
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.authenticator.domain.model.VaultItem
import com.example.authenticator.domain.model.VaultItemType
import com.example.authenticator.ui.components.BrandBadge
import com.example.authenticator.ui.components.BrandCatalog

/** Colours and icons per item type, as in the reference "Choose Item Type" dialog. */
object ItemTypeStyle {
    fun icon(type: VaultItemType): ImageVector = when (type) {
        VaultItemType.LOGIN -> Icons.Outlined.Person
        VaultItemType.CARD -> Icons.Outlined.CreditCard
        VaultItemType.NOTE -> Icons.Outlined.Description
        VaultItemType.IDENTITY -> Icons.Outlined.Badge
    }

    fun color(type: VaultItemType): Color = when (type) {
        VaultItemType.LOGIN -> Color(0xFF1268FF)
        VaultItemType.CARD -> Color(0xFFFF8A3D)
        VaultItemType.NOTE -> Color(0xFF8B5CF6)
        VaultItemType.IDENTITY -> Color(0xFF14B8A6)
    }
}

@Composable
fun ItemIcon(item: VaultItem, size: Dp = 44.dp) {
    val brand = BrandCatalog.fromIconValue(item.serviceIcon)
        ?: if (item.type == VaultItemType.LOGIN) BrandCatalog.match(item.title) else null
    if (brand != null) {
        BrandBadge(brand, size = size)
    } else {
        TypeBadge(item.type, size)
    }
}

@Composable
fun TypeBadge(type: VaultItemType, size: Dp = 44.dp) {
    Box(
        Modifier
            .size(size)
            .background(ItemTypeStyle.color(type), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(ItemTypeStyle.icon(type), contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.5f))
    }
}

/** Second line under an item title. */
fun itemSubtitle(item: VaultItem): String {
    val brand = BrandCatalog.fromIconValue(item.serviceIcon)
    return when {
        brand != null -> brand.domain
        else -> item.type.singular
    }
}

/** Password row from the reference: logo, name, subtitle and a heart. */
@Composable
fun VaultItemRow(item: VaultItem, onClick: () -> Unit, onToggleFavorite: () -> Unit, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .clickable(onClick = onClick)
            .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ItemIcon(item, size = 40.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(item.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                itemSubtitle(item),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        IconButton(onClick = onToggleFavorite) {
            Icon(
                if (item.isFavorite) Icons.Outlined.Favorite else Icons.Outlined.FavoriteBorder,
                contentDescription = if (item.isFavorite) "Remove ${item.title} from favourites" else "Add ${item.title} to favourites",
                tint = if (item.isFavorite) Color(0xFFFF4D6D) else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** "Choose Item Type" dialog from the reference. */
@Composable
fun ItemTypeDialog(onSelect: (VaultItemType) -> Unit, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.padding(vertical = 12.dp)) {
                Box(Modifier.fillMaxWidth().padding(horizontal = 8.dp)) {
                    Text(
                        "Choose Item Type",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.align(Alignment.Center),
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.align(Alignment.CenterEnd)) {
                        Box(
                            Modifier
                                .size(26.dp)
                                .background(MaterialTheme.colorScheme.onSurface, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(Icons.Outlined.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.surface, modifier = Modifier.size(16.dp))
                        }
                    }
                }
                VaultItemType.entries.forEachIndexed { index, type ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(type) }
                            .padding(horizontal = 24.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Start,
                    ) {
                        Icon(ItemTypeStyle.icon(type), contentDescription = null, tint = ItemTypeStyle.color(type))
                        Spacer(Modifier.width(16.dp))
                        Text(type.label, style = MaterialTheme.typography.bodyLarge)
                    }
                    if (index < VaultItemType.entries.lastIndex) {
                        HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
}
