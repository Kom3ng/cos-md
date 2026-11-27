package moe.okay.cosmd.theme

import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.util.TypedValue
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Spring physics parameters matching M3 Expressive motion tokens.
 */
data class SpringSpec(
    val dampingRatio: Float,
    val stiffness: Float
)

/**
 * Exact Material 3 Expressive corner scale, motion springs, and optical nesting tokens.
 */
object M3ExpressiveTokens {
    // 10-step Corner Radius Scale (dp)
    const val CORNER_NONE = 0f
    const val CORNER_EXTRA_SMALL = 4f
    const val CORNER_SMALL = 8f
    const val CORNER_MEDIUM = 12f
    const val CORNER_LARGE = 16f
    const val CORNER_LARGE_INCREASED = 20f
    const val CORNER_EXTRA_LARGE = 28f
    const val CORNER_EXTRA_LARGE_INCREASED = 32f
    const val CORNER_EXTRA_EXTRA_LARGE = 48f
    const val CORNER_FULL = -1f

    // M3 Expressive Segmented List Card radii (dp)
    const val SEGMENTED_OUTER_CORNER_DP = CORNER_LARGE_INCREASED
    const val SEGMENTED_INNER_CORNER_DP = CORNER_EXTRA_SMALL
    const val SEGMENTED_ACTIVE_CORNER_DP = CORNER_EXTRA_LARGE

    // Expressive Motion Scheme (tokens.md)
    val SPRING_DEFAULT_SPATIAL = SpringSpec(dampingRatio = 0.8f, stiffness = 380f)
    val SPRING_FAST_SPATIAL = SpringSpec(dampingRatio = 0.6f, stiffness = 800f)
    val SPRING_SLOW_SPATIAL = SpringSpec(dampingRatio = 0.8f, stiffness = 200f)
    val SPRING_DEFAULT_EFFECTS = SpringSpec(dampingRatio = 1.0f, stiffness = 1600f)
    val SPRING_FAST_EFFECTS = SpringSpec(dampingRatio = 1.0f, stiffness = 3800f)
    val SPRING_SLOW_EFFECTS = SpringSpec(dampingRatio = 1.0f, stiffness = 800f)

    fun dpToPx(context: Context, dp: Float): Float {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            context.resources.displayMetrics
        )
    }

    fun dpToPxInt(context: Context, dp: Float): Int = dpToPx(context, dp).roundToInt()

    /**
     * Optical roundness rule: inner = outer - padding.
     */
    fun nestedRadius(outerDp: Float, paddingDp: Float): Float = max(0f, outerDp - paddingDp)

    /**
     * M3 Expressive segmented list card corners [topDp, bottomDp] for COUI positionInGroup
     * (1=top, 2=middle, 3=bottom, 4=single), promoting active/connected items to full 28dp pills.
     */
    fun segmentedCardRadiiDp(positionInGroup: Int, isActive: Boolean): FloatArray {
        if (isActive) {
            return floatArrayOf(SEGMENTED_ACTIVE_CORNER_DP, SEGMENTED_ACTIVE_CORNER_DP)
        }
        return when (positionInGroup) {
            1 -> floatArrayOf(SEGMENTED_OUTER_CORNER_DP, SEGMENTED_INNER_CORNER_DP)
            2 -> floatArrayOf(SEGMENTED_INNER_CORNER_DP, SEGMENTED_INNER_CORNER_DP)
            3 -> floatArrayOf(SEGMENTED_INNER_CORNER_DP, SEGMENTED_OUTER_CORNER_DP)
            else -> floatArrayOf(SEGMENTED_OUTER_CORNER_DP, SEGMENTED_OUTER_CORNER_DP)
        }
    }

    fun withAlpha(color: Int, alphaFraction: Float): Int {
        val a = (Color.alpha(color) * alphaFraction.coerceIn(0f, 1f)).roundToInt().coerceIn(0, 255)
        return Color.argb(a, Color.red(color), Color.green(color), Color.blue(color))
    }

    fun applySurfaceAlpha(color: Int, translucent: Boolean, alphaFraction: Float = 0.90f): Int {
        return if (translucent) withAlpha(color, alphaFraction) else color
    }

    fun emphasizedTypeface(base: Typeface?, bold: Boolean = true): Typeface {
        val targetWeight = if (bold) 700 else 500
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            Typeface.create(base ?: Typeface.DEFAULT, targetWeight, false)
        } else {
            Typeface.create(base ?: Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        }
    }
}

/**
 * Dynamic Monet color scheme extracted from framework `android` `system_*` resources.
 */
data class M3ColorScheme(
    val isNight: Boolean,
    val primary: Int,
    val onPrimary: Int,
    val primaryContainer: Int,
    val onPrimaryContainer: Int,
    val secondary: Int,
    val onSecondary: Int,
    val secondaryContainer: Int,
    val onSecondaryContainer: Int,
    val tertiary: Int,
    val onTertiary: Int,
    val tertiaryContainer: Int,
    val onTertiaryContainer: Int,
    val surface: Int,
    val surfaceDim: Int,
    val surfaceContainerLowest: Int,
    val surfaceContainerLow: Int,
    val surfaceContainer: Int,
    val surfaceContainerHigh: Int,
    val surfaceContainerHighest: Int,
    val onSurface: Int,
    val onSurfaceVariant: Int,
    val outline: Int,
    val outlineVariant: Int,
    val error: Int,
    val onError: Int,
    val errorContainer: Int,
    val onErrorContainer: Int,
    val inverseSurface: Int,
    val inverseOnSurface: Int
) {
    companion object {
        @Volatile
        private var cachedKey: Long = Long.MIN_VALUE

        @Volatile
        private var cachedScheme: M3ColorScheme? = null

        fun from(context: Context): M3ColorScheme {
            val appCtx = context.applicationContext ?: context
            val res = appCtx.resources ?: context.resources
            val uiMode = res.configuration?.uiMode
                ?: Resources.getSystem().configuration.uiMode
            val isNight = (uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val suffix = if (isNight) "dark" else "light"
            val primaryProbe = resolveSystemColor(
                res,
                "system_primary_$suffix",
                if (isNight) 0xFFB8C6EE.toInt() else 0xFF4C5E8B.toInt()
            )
            val cacheKey = (if (isNight) 1L shl 32 else 0L) or (primaryProbe.toLong() and 0xFFFFFFFFL)
            cachedScheme?.let {
                if (cachedKey == cacheKey) return it
            }

            val scheme = M3ColorScheme(
                isNight = isNight,
                primary = primaryProbe,
                onPrimary = resolveSystemColor(
                    res,
                    "system_on_primary_$suffix",
                    if (isNight) 0xFF323F60.toInt() else 0xFFF9F8FF.toInt()
                ),
                primaryContainer = resolveSystemColor(
                    res,
                    "system_primary_container_$suffix",
                    if (isNight) 0xFF445274.toInt() else 0xFFB9CBFF.toInt()
                ),
                onPrimaryContainer = resolveSystemColor(
                    res,
                    "system_on_primary_container_$suffix",
                    if (isNight) 0xFFDAE3FF.toInt() else 0xFF30436E.toInt()
                ),
                secondary = resolveSystemColor(
                    res,
                    "system_secondary_$suffix",
                    if (isNight) 0xFFC0C6DC.toInt() else 0xFF585F72.toInt()
                ),
                onSecondary = resolveSystemColor(
                    res,
                    "system_on_secondary_$suffix",
                    if (isNight) 0xFF293041.toInt() else 0xFFFFFFFF.toInt()
                ),
                secondaryContainer = resolveSystemColor(
                    res,
                    "system_secondary_container_$suffix",
                    if (isNight) 0xFF353B4D.toInt() else 0xFFDCE2F9.toInt()
                ),
                onSecondaryContainer = resolveSystemColor(
                    res,
                    "system_on_secondary_container_$suffix",
                    if (isNight) 0xFFDCE2F9.toInt() else 0xFF3E4558.toInt()
                ),
                tertiary = resolveSystemColor(
                    res,
                    "system_tertiary_$suffix",
                    if (isNight) 0xFFEDD8FF.toInt() else 0xFF6B5780.toInt()
                ),
                onTertiary = resolveSystemColor(
                    res,
                    "system_on_tertiary_$suffix",
                    if (isNight) 0xFF3B294E.toInt() else 0xFFFFFFFF.toInt()
                ),
                tertiaryContainer = resolveSystemColor(
                    res,
                    "system_tertiary_container_$suffix",
                    if (isNight) 0xFF533F67.toInt() else 0xFFE1C8F8.toInt()
                ),
                onTertiaryContainer = resolveSystemColor(
                    res,
                    "system_on_tertiary_container_$suffix",
                    if (isNight) 0xFFF1DAFF.toInt() else 0xFF533F67.toInt()
                ),
                surface = resolveSystemColor(
                    res,
                    "system_surface_$suffix",
                    if (isNight) 0xFF0D0E12.toInt() else 0xFFFAF8FE.toInt()
                ),
                surfaceDim = resolveSystemColor(
                    res,
                    "system_surface_dim_$suffix",
                    if (isNight) 0xFF0D0E12.toInt() else 0xFFDAD9E0.toInt()
                ),
                surfaceContainerLowest = resolveSystemColor(
                    res,
                    "system_surface_container_lowest_$suffix",
                    if (isNight) 0xFF000000.toInt() else 0xFFFFFFFF.toInt()
                ),
                surfaceContainerLow = resolveSystemColor(
                    res,
                    "system_surface_container_low_$suffix",
                    if (isNight) 0xFF121318.toInt() else 0xFFF3F3FA.toInt()
                ),
                surfaceContainer = resolveSystemColor(
                    res,
                    "system_surface_container_$suffix",
                    if (isNight) 0xFF17191F.toInt() else 0xFFEDEDF6.toInt()
                ),
                surfaceContainerHigh = resolveSystemColor(
                    res,
                    "system_surface_container_high_$suffix",
                    if (isNight) 0xFF1D1F26.toInt() else 0xFFE7E7F1.toInt()
                ),
                surfaceContainerHighest = resolveSystemColor(
                    res,
                    "system_surface_container_highest_$suffix",
                    if (isNight) 0xFF23262E.toInt() else 0xFFE1E2ED.toInt()
                ),
                onSurface = resolveSystemColor(
                    res,
                    "system_on_surface_$suffix",
                    if (isNight) 0xFFE4E5F0.toInt() else 0xFF30323A.toInt()
                ),
                onSurfaceVariant = resolveSystemColor(
                    res,
                    "system_on_surface_variant_$suffix",
                    if (isNight) 0xFFA9AAB5.toInt() else 0xFF5D5F68.toInt()
                ),
                outline = resolveSystemColor(
                    res,
                    "system_outline_$suffix",
                    if (isNight) 0xFF73757F.toInt() else 0xFF787A84.toInt()
                ),
                outlineVariant = resolveSystemColor(
                    res,
                    "system_outline_variant_$suffix",
                    if (isNight) 0xFF454850.toInt() else 0xFFB0B1BC.toInt()
                ),
                error = resolveSystemColor(
                    res,
                    "system_error_$suffix",
                    if (isNight) 0xFFFA746F.toInt() else 0xFFA83836.toInt()
                ),
                onError = resolveSystemColor(
                    res,
                    "system_on_error_$suffix",
                    if (isNight) 0xFF490006.toInt() else 0xFFFFFFFF.toInt()
                ),
                errorContainer = resolveSystemColor(
                    res,
                    "system_error_container_$suffix",
                    if (isNight) 0xFF871F21.toInt() else 0xFFFFDAD6.toInt()
                ),
                onErrorContainer = resolveSystemColor(
                    res,
                    "system_on_error_container_$suffix",
                    if (isNight) 0xFFFFDAD6.toInt() else 0xFF410002.toInt()
                ),
                inverseSurface = resolveSystemColor(
                    res,
                    "system_inverse_surface_$suffix",
                    if (isNight) 0xFFFAF8FE.toInt() else 0xFF0D0E12.toInt()
                ),
                inverseOnSurface = resolveSystemColor(
                    res,
                    "system_inverse_on_surface_$suffix",
                    if (isNight) 0xFF30323A.toInt() else 0xFFE4E5F0.toInt()
                )
            )
            cachedKey = cacheKey
            cachedScheme = scheme
            return scheme
        }

        private fun resolveSystemColor(res: Resources, name: String, fallback: Int): Int {
            val id = res.getIdentifier(name, "color", "android")
            if (id == 0) return fallback
            return runCatching { res.getColor(id, null) }.getOrDefault(fallback)
        }
    }
}
