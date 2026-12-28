package khaled.hassan.tune13.ui.theme

import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color

/*
 * The app's whole palette, filled in.
 *
 * A Material colour scheme has some thirty roles, and `darkColorScheme()` and
 * `lightColorScheme()` only *default* the ones not named here — to Material's
 * own baseline, which is a violet-grey: #36343B for the highest container fill,
 * #49454F for a variant outline, #EFB8C8 for tertiary. The app named nine roles
 * and inherited the rest, so the screens built on those roles (Books, History,
 * the frosted menus) came out faintly lavender in both themes while everything
 * around them was black, white and Apple's greys.
 *
 * Every role is written out below from the same ramp the rest of the app draws
 * from — iOS's systemGreys (#1C1C1E, #2C2C2E, #3A3A3C, #8E8E93 and their light
 * counterparts), which is where the nine original values came from. Nothing is
 * left to a default, so no screen can inherit a colour the app never chose.
 */

internal val DarkColors = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    primaryContainer = Color(0xFF2C2C2E),
    onPrimaryContainer = Color.White,
    inversePrimary = Color.Black,
    secondary = Color(0xFF8E8E93),
    onSecondary = Color.Black,
    secondaryContainer = Color(0xFF1C1C1E),
    onSecondaryContainer = Color.White,
    // Apple's tertiary fill is a neutral grey (#767680), which is also the fill
    // behind a segmented control — see PillSegmentedControl's TRACK_FILL.
    tertiary = Color(0xFF74747E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFF2C2C2E),
    onTertiaryContainer = Color.White,
    // iOS's systemRed on dark, the app's one red family; AccentRed stays the
    // fixed brand red for the spots that want it whatever the theme.
    error = Color(0xFFFF453A),
    onError = Color.Black,
    errorContainer = Color(0xFF3B0A0A),
    onErrorContainer = Color(0xFFFFB4AB),
    background = Color.Black,
    onBackground = Color.White,
    surface = Color(0xFF0D0D0F),
    onSurface = Color.White,
    surfaceVariant = Color(0xFF1C1C1E),
    onSurfaceVariant = Color(0xFF8E8E93),
    surfaceTint = Color.White,
    // The container ladder, bottom to top: the page itself, then the fills that
    // sit on it — a card, a raised bar, the search pill, the skeleton blocks.
    surfaceDim = Color.Black,
    surfaceBright = Color(0xFF2C2C2E),
    surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF121214),
    surfaceContainer = Color(0xFF17171A),
    surfaceContainerHigh = Color(0xFF1C1C1E),
    surfaceContainerHighest = Color(0xFF26262A),
    inverseSurface = Color(0xFFF2F2F7),
    inverseOnSurface = Color.Black,
        // A border and a control boundary, so it has to be seen against the page:
    // the old #2C2C2E measured 1.39:1 here. This is 3.20:1 on surface and still
    // a hairline, well under surfaceBright (#2C2C2E) used as a fill.
    // Not the colour a row is separated from the next by. Every divider
    // in the app used to read this role, so raising it here drew a visible
    // rule under every row on every screen (1.18.16). Dividers read
    // `hairline()` in the shared theme now, which is the #2C2C2E this
    // role used to hold; this role keeps the contrast a boundary needs.
    outline = Color(0xFF626267),
    // A divider, a step softer than the outline above it.
    outlineVariant = Color(0xFF3A3A3C),
    scrim = Color.Black,
)

internal val LightColors = lightColorScheme(
    primary = Color.Black,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE5E5EA),
    onPrimaryContainer = Color.Black,
    inversePrimary = Color.White,
    secondary = Color(0xFF6E6E73),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF2F2F7),
    onSecondaryContainer = Color.Black,
    tertiary = Color(0xFF74747E),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE9E9EB),
    onTertiaryContainer = Color.Black,
    error = Color(0xFFD70015),
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002),
    background = Color.White,
    onBackground = Color.Black,
    surface = Color(0xFFF7F7F9),
    onSurface = Color.Black,
    surfaceVariant = Color(0xFFF2F2F7),
    onSurfaceVariant = Color(0xFF6E6E73),
    surfaceTint = Color.Black,
    surfaceDim = Color(0xFFE3E3E8),
    surfaceBright = Color.White,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFBFBFC),
    surfaceContainer = Color(0xFFF7F7F9),
    surfaceContainerHigh = Color(0xFFF2F2F7),
    surfaceContainerHighest = Color(0xFFEAEAEE),
    inverseSurface = Color(0xFF1C1C1E),
    inverseOnSurface = Color.White,
        // #E5E5EA measured 1.17:1 against this theme's surface, i.e. no border at
    // all. This is 3.30:1 and reads as a line rather than a fill.
    // Row dividers take `hairline()` instead - see the note in the dark
    // scheme. This role is a boundary, which is what it is held to.
    outline = Color(0xFF88888D),
    outlineVariant = Color(0xFFEFEFF2),
    scrim = Color.Black,
)
