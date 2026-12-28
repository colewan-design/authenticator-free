package com.example.authenticator.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Mail
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.ShoppingBag
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.outlined.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.toColorInt
import com.example.authenticator.domain.model.AccountAppearance
import com.example.authenticator.ui.theme.Poppins

/** Brand-neutral fallback icons; keys are stored in the database. */
object ServiceIcons {
    fun vectorFor(key: String): ImageVector? = when (key) {
        "key" -> Icons.Outlined.Key
        "shield" -> Icons.Outlined.Shield
        "work" -> Icons.Outlined.Work
        "mail" -> Icons.Outlined.Mail
        "code" -> Icons.Outlined.Code
        "chat" -> Icons.AutoMirrored.Outlined.Chat
        "cloud" -> Icons.Outlined.Cloud
        "shopping" -> Icons.Outlined.ShoppingBag
        "bank" -> Icons.Outlined.AccountBalance
        "game" -> Icons.Outlined.SportsEsports
        "school" -> Icons.Outlined.School
        "person" -> Icons.Outlined.Person
        "public" -> Icons.Outlined.Public
        "home" -> Icons.Outlined.Home
        "phone" -> Icons.Outlined.PhoneAndroid
        else -> null
    }

    /** Icon used in the picker for the "letter" option. */
    val letterPickerIcon: ImageVector = Icons.Outlined.TextFields
}

fun parseColor(hex: String, fallback: Color = Color(0xFF1268FF)): Color =
    if (AccountAppearance.isValidColor(hex)) Color(hex.toColorInt()) else fallback

/** Brand for a stored icon value, or — for the default icon — a brand recognised from the name. */
fun resolveBrand(title: String, icon: String): Brand? =
    BrandCatalog.fromIconValue(icon) ?: if (icon == AccountAppearance.DEFAULT_ICON) BrandCatalog.match(title) else null

/** Round service logo: the brand mark when known, otherwise an initial or a generic icon. */
@Composable
fun ServiceAvatar(
    title: String,
    colorHex: String,
    icon: String,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
) {
    val brand = resolveBrand(title, icon)
    if (brand != null) {
        BrandBadge(brand = brand, modifier = modifier, size = size)
        return
    }
    val background = parseColor(colorHex)
    Box(
        modifier = modifier
            .size(size)
            .background(background, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        val vector = ServiceIcons.vectorFor(icon)
        if (vector != null) {
            Icon(vector, contentDescription = null, tint = Color.White, modifier = Modifier.size(size * 0.5f))
        } else {
            Text(
                text = title.trim().firstOrNull()?.uppercaseChar()?.toString() ?: "?",
                color = Color.White,
                fontFamily = Poppins,
                fontWeight = FontWeight.SemiBold,
                fontSize = (size.value * 0.42f).sp,
            )
        }
    }
}

@Composable
fun BrandBadge(brand: Brand, modifier: Modifier = Modifier, size: Dp = 44.dp) {
    if (brand.selfBadged) {
        Box(modifier.size(size), contentAlignment = Alignment.Center) {
            Icon(painterResource(brand.icon), contentDescription = null, tint = brand.color, modifier = Modifier.size(size))
        }
        return
    }
    Box(
        modifier = modifier
            .size(size)
            .background(brand.color, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painter = painterResource(brand.icon),
            contentDescription = null,
            tint = BrandCatalog.glyphColor(brand),
            modifier = Modifier.size(size * 0.52f),
        )
    }
}
