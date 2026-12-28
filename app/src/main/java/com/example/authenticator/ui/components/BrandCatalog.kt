package com.example.authenticator.ui.components

import androidx.annotation.DrawableRes
import androidx.compose.ui.graphics.Color
import com.example.authenticator.R

/**
 * Service logos shown next to accounts and logins.
 *
 * Glyphs come from Simple Icons (CC0-1.0) and are bundled, so no image is ever fetched.
 * Logos are trademarks of their owners and are used only to identify the service.
 * Brands that Simple Icons does not distribute fall back to a letter avatar.
 */
data class Brand(
    val key: String,
    val title: String,
    val color: Color,
    @param:DrawableRes val icon: Int,
    val domain: String,
    val aliases: List<String> = emptyList(),
    /** The glyph already contains its own round badge (e.g. Facebook); draw it without a background. */
    val selfBadged: Boolean = false,
)

object BrandCatalog {
    const val PREFIX = "brand:"

    val brands: List<Brand> = listOf(
        Brand("google", "Google", Color(0xFF4285F4), R.drawable.brand_google, "google.com"),
        Brand("gmail", "Gmail", Color(0xFFEA4335), R.drawable.brand_gmail, "gmail.com"),
        Brand("facebook", "Facebook", Color(0xFF0866FF), R.drawable.brand_facebook, "facebook.com", listOf("meta"), selfBadged = true),
        Brand("instagram", "Instagram", Color(0xFFFF0069), R.drawable.brand_instagram, "instagram.com"),
        Brand("discord", "Discord", Color(0xFF5865F2), R.drawable.brand_discord, "discord.com"),
        Brand("apple", "Apple", Color(0xFF000000), R.drawable.brand_apple, "apple.com", listOf("apple id")),
        Brand("icloud", "iCloud", Color(0xFF3693F3), R.drawable.brand_icloud, "icloud.com"),
        Brand("x", "X (Twitter)", Color(0xFF000000), R.drawable.brand_x, "x.com", listOf("twitter")),
        Brand("youtube", "YouTube", Color(0xFFFF0000), R.drawable.brand_youtube, "youtube.com"),
        Brand("pinterest", "Pinterest", Color(0xFFBD081C), R.drawable.brand_pinterest, "pinterest.com"),
        Brand("telegram", "Telegram", Color(0xFF26A5E4), R.drawable.brand_telegram, "telegram.org"),
        Brand("whatsapp", "WhatsApp", Color(0xFF25D366), R.drawable.brand_whatsapp, "whatsapp.com"),
        Brand("tiktok", "TikTok", Color(0xFF000000), R.drawable.brand_tiktok, "tiktok.com"),
        Brand("vimeo", "Vimeo", Color(0xFF1AB7EA), R.drawable.brand_vimeo, "vimeo.com"),
        Brand("behance", "Behance", Color(0xFF1769FF), R.drawable.brand_behance, "behance.net"),
        Brand("github", "GitHub", Color(0xFF181717), R.drawable.brand_github, "github.com"),
        Brand("gitlab", "GitLab", Color(0xFFFC6D26), R.drawable.brand_gitlab, "gitlab.com"),
        Brand("bitbucket", "Bitbucket", Color(0xFF0052CC), R.drawable.brand_bitbucket, "bitbucket.org"),
        Brand("dropbox", "Dropbox", Color(0xFF0061FF), R.drawable.brand_dropbox, "dropbox.com"),
        Brand("reddit", "Reddit", Color(0xFFFF4500), R.drawable.brand_reddit, "reddit.com"),
        Brand("paypal", "PayPal", Color(0xFF002991), R.drawable.brand_paypal, "paypal.com"),
        Brand("twitch", "Twitch", Color(0xFF9146FF), R.drawable.brand_twitch, "twitch.tv"),
        Brand("steam", "Steam", Color(0xFF000000), R.drawable.brand_steam, "steampowered.com"),
        Brand("epicgames", "Epic Games", Color(0xFF313131), R.drawable.brand_epicgames, "epicgames.com", listOf("epic")),
        Brand("playstation", "PlayStation", Color(0xFF0070D1), R.drawable.brand_playstation, "playstation.com", listOf("psn", "sony")),
        Brand("cloudflare", "Cloudflare", Color(0xFFF38020), R.drawable.brand_cloudflare, "cloudflare.com"),
        Brand("digitalocean", "DigitalOcean", Color(0xFF0080FF), R.drawable.brand_digitalocean, "digitalocean.com"),
        Brand("laravel", "Laravel", Color(0xFFFF2D20), R.drawable.brand_laravel, "laravel.com", listOf("forge", "vapor")),
        Brand("wordpress", "WordPress", Color(0xFF21759B), R.drawable.brand_wordpress, "wordpress.com"),
        Brand("coinbase", "Coinbase", Color(0xFF0052FF), R.drawable.brand_coinbase, "coinbase.com"),
        Brand("binance", "Binance", Color(0xFFF0B90B), R.drawable.brand_binance, "binance.com"),
        Brand("proton", "Proton", Color(0xFF6D4AFF), R.drawable.brand_proton, "proton.me", listOf("protonmail", "proton mail")),
        Brand("npm", "npm", Color(0xFFCB3837), R.drawable.brand_npm, "npmjs.com"),
        Brand("docker", "Docker", Color(0xFF1D63ED), R.drawable.brand_docker, "docker.com", listOf("docker hub")),
        Brand("atlassian", "Atlassian", Color(0xFF0052CC), R.drawable.brand_atlassian, "atlassian.com"),
        Brand("jira", "Jira", Color(0xFF0052CC), R.drawable.brand_jira, "atlassian.net"),
        Brand("trello", "Trello", Color(0xFF0052CC), R.drawable.brand_trello, "trello.com"),
        Brand("figma", "Figma", Color(0xFFF24E1E), R.drawable.brand_figma, "figma.com"),
        Brand("notion", "Notion", Color(0xFF000000), R.drawable.brand_notion, "notion.so"),
        Brand("zoom", "Zoom", Color(0xFF0B5CFF), R.drawable.brand_zoom, "zoom.us"),
        Brand("spotify", "Spotify", Color(0xFF1ED760), R.drawable.brand_spotify, "spotify.com"),
        Brand("stripe", "Stripe", Color(0xFF635BFF), R.drawable.brand_stripe, "stripe.com"),
        Brand("shopify", "Shopify", Color(0xFF7AB55C), R.drawable.brand_shopify, "shopify.com"),
        Brand("ebay", "eBay", Color(0xFFE53238), R.drawable.brand_ebay, "ebay.com"),
        Brand("snapchat", "Snapchat", Color(0xFFFFFC00), R.drawable.brand_snapchat, "snapchat.com"),
        Brand("mastodon", "Mastodon", Color(0xFF6364FF), R.drawable.brand_mastodon, "joinmastodon.org"),
        Brand("bitwarden", "Bitwarden", Color(0xFF175DDC), R.drawable.brand_bitwarden, "bitwarden.com"),
        Brand("okta", "Okta", Color(0xFF007DC1), R.drawable.brand_okta, "okta.com"),
        Brand("namecheap", "Namecheap", Color(0xFFDE3723), R.drawable.brand_namecheap, "namecheap.com"),
        Brand("hetzner", "Hetzner", Color(0xFFD50C2D), R.drawable.brand_hetzner, "hetzner.com"),
        Brand("airbnb", "Airbnb", Color(0xFFFF5A5F), R.drawable.brand_airbnb, "airbnb.com"),
        Brand("uber", "Uber", Color(0xFF000000), R.drawable.brand_uber, "uber.com"),
        Brand("duolingo", "Duolingo", Color(0xFF58CC02), R.drawable.brand_duolingo, "duolingo.com"),
        Brand("revolut", "Revolut", Color(0xFF191C1F), R.drawable.brand_revolut, "revolut.com"),
        Brand("wise", "Wise", Color(0xFF9FE870), R.drawable.brand_wise, "wise.com"),
        Brand("tumblr", "Tumblr", Color(0xFF36465D), R.drawable.brand_tumblr, "tumblr.com"),
    )

    private val byKey = brands.associateBy { it.key }

    /** Services offered first in the "Choose a login service" grid, in reference order. */
    val featuredLoginServices: List<Brand> = listOf(
        "facebook", "instagram", "discord", "apple", "x", "youtube", "pinterest", "telegram",
        "whatsapp", "tiktok", "vimeo", "behance", "google", "github", "reddit", "spotify", "paypal",
    ).mapNotNull { byKey[it] }

    fun byKey(key: String): Brand? = byKey[key]

    /** Resolves a stored icon value (`brand:github`) to a brand. */
    fun fromIconValue(value: String): Brand? =
        if (value.startsWith(PREFIX)) byKey[value.removePrefix(PREFIX)] else null

    fun iconValue(brand: Brand): String = PREFIX + brand.key

    /**
     * Finds the brand for a service name such as "GitHub", "Google Account" or
     * "twitter.com". Single-letter keys (X) only match exactly to avoid false positives.
     */
    fun match(name: String): Brand? {
        val normalized = name.trim().lowercase()
        if (normalized.isEmpty()) return null
        val words = normalized.split(Regex("[^a-z0-9]+")).filter { it.isNotEmpty() }
        for (brand in brands) {
            val candidates = listOf(brand.key, brand.title.lowercase()) + brand.aliases
            for (candidate in candidates) {
                if (normalized == candidate) return brand
                // Whole words only, so "Wise" does not match "otherwise".
                if (candidate.length >= 3 && (candidate in words || (' ' in candidate && normalized.contains(candidate)))) {
                    return brand
                }
            }
            if (normalized == brand.domain || normalized.endsWith(".${brand.domain}")) return brand
        }
        return null
    }

    /** Readable glyph colour on the brand background. */
    fun glyphColor(brand: Brand): Color {
        val c = brand.color
        val luminance = 0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue
        // Only very light brand colours (Snapchat yellow, Wise lime) get a dark glyph.
        return if (luminance > 0.7f) Color(0xFF111111) else Color.White
    }
}
