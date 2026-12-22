package com.example.ui.theme

import androidx.compose.ui.graphics.Color

// Website design tokens (style.css :root) — dark only, no light theme.
// CSS px map 1:1 to dp, font px 1:1 to sp.
// REBORN palette (22 Dec 2026): the website's Reborn overhaul block
// overrode these five tokens to the flat concept palette; the app kept
// the old brighter navy, which is why the site looked better than the
// app. Values below are the website's live Reborn values, verbatim.
val ObsidianVoid = Color(0xFF070B16) // --bg (Reborn)
val WebBg2 = Color(0xFF0B1120) // --bg2 (sheet/stat/pill bg, bottom nav) (Reborn)
val DeepSlate = Color(0xFF101830) // --card (Reborn)
val SlateElevated = Color(0xFF16203C) // --card2 (toast, champ popup) (Reborn)
val SlateOutline = Color(0xFF26335A) // --line (Reborn)
val MistText = Color(0xFFEEF1FF) // --text
val MutedSlateText = Color(0xFF9AA3C7) // --muted
val WebMuted2 = Color(0xFF6B7599) // --muted2

val BrushedGold = Color(0xFFF2B01E) // --gold
val BrightGold = Color(0xFFF2B01E)
val WebGoldDim = Color(0xFFC8930F) // --gold-dim
val DeepGoldOnPrimary = Color(0xFF1A1200) // --on-gold
val GoldContainerDark = Color(0xFF47320A)
val ArcaneCyan = Color(0xFF2DD4BF) // --teal
val WebTealDim = Color(0xFF0F766E) // --teal-dim
val DeepCyanOnSecondary = Color(0xFF04211D) // --on-teal
val CyanContainerDark = Color(0xFF0A4844)
val MythicViolet = Color(0xFFAE8BFF)
val VioletContainerDark = Color(0xFF312263)

val DiscordBlurple = Color(0xFF5865F2)

// Legacy light-mode tokens: kept only so existing references compile.
// The website is color-scheme: dark only and the theme is forced dark,
// so these are never used to build a colour scheme.
val AlabasterCanvas = Color(0xFFF4F6FB)
val AlabasterSurface = Color(0xFFFFFFFF)
val AlabasterElevated = Color(0xFFEAF0FA)
val AlabasterOutline = Color(0xFFC8D3E6)
val InkObsidian = Color(0xFF0F172A)
val InkMuted = Color(0xFF475569)
val EngravedGold = Color(0xFFD97706)
val EngravedGoldContainer = Color(0xFFFEF3C7)
val DeepArcaneTeal = Color(0xFF0D9488)
val DeepTealContainer = Color(0xFFCCFBF1)

// Tier pill fills (website --tierS/A/B/C/X) and their on-colours.
val TierSColor = Color(0xFFF2B01E)
val TierAColor = Color(0xFF2DD4BF)
val TierBColor = Color(0xFF60A5FA)
val TierCColor = Color(0xFF9AA3B2)
val TierXColor = Color(0xFFF472B6)
val OnTierSColor = Color(0xFF1A1200)
val OnTierAColor = Color(0xFF04211D)
val OnTierBColor = Color(0xFF081226)
val OnTierCColor = Color(0xFF14181F)
val OnTierXColor = Color(0xFF2B0A1E)

// Champion cost colours (website cost1/2/3/4/5/7).
val Cost1Color = Color(0xFF9AA3B2)
val Cost2Color = Color(0xFF22C55E)
val Cost3Color = Color(0xFF3B82F6)
val Cost4Color = Color(0xFFA855F7)
val Cost5Color = Color(0xFFF59E0B)
val Cost7Color = Color(0xFFFF5D8F)

val BuffEmerald = Color(0xFF4ADE80)
val NerfCrimson = Color(0xFFF87171)
val AdjustAmber = Color(0xFFFFB52E)
// Environment accents are gold (LIVE) / teal (PBE) on the website;
// there are no green/purple env badges.
val PbePurple = ArcaneCyan
val LiveEmerald = BrushedGold
