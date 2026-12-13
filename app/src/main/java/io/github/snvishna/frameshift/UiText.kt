package io.github.snvishna.frameshift

import android.content.res.Resources
import androidx.annotation.PluralsRes
import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.platform.LocalResources
import io.github.snvishna.frameshift.data.preferences.IntervalUnit

/**
 * User-visible text produced outside of composition (ViewModel, rotator, repositories).
 *
 * Holds a string resource reference plus format arguments so the text is resolved against the
 * current locale only when it is shown. Format arguments that are themselves [UiText] are resolved
 * recursively. [Dynamic] wraps text that is already final, such as an exception message.
 */
sealed class UiText {
    data class Dynamic(val value: String) : UiText()

    class Resource(@param:StringRes val id: Int, vararg val args: Any) : UiText() {
        override fun equals(other: Any?): Boolean =
            other is Resource && other.id == id && other.args.contentEquals(args)

        override fun hashCode(): Int = 31 * id + args.contentHashCode()
    }

    class Plural(@param:PluralsRes val id: Int, val count: Int, vararg val args: Any) : UiText() {
        override fun equals(other: Any?): Boolean =
            other is Plural && other.id == id && other.count == count && other.args.contentEquals(args)

        override fun hashCode(): Int = 31 * (31 * id + count) + args.contentHashCode()
    }

    fun asString(resources: Resources): String = when (this) {
        is Dynamic -> value
        is Resource -> resources.getString(id, *resolveArgs(resources, args))
        is Plural -> resources.getQuantityString(id, count, *resolveArgs(resources, args))
    }

    @Composable
    @ReadOnlyComposable
    fun asString(): String = asString(LocalResources.current)

    private fun resolveArgs(resources: Resources, args: Array<out Any>): Array<Any> =
        Array(args.size) { i ->
            val arg = args[i]
            if (arg is UiText) arg.asString(resources) else arg
        }
}

/** Localized short interval label, e.g. "30 sec", "5 min", "6 hrs", "2 days". */
fun intervalText(value: Int, unit: IntervalUnit): UiText = UiText.Plural(
    id = when (unit) {
        IntervalUnit.SECONDS -> R.plurals.interval_seconds_short
        IntervalUnit.MINUTES -> R.plurals.interval_minutes_short
        IntervalUnit.HOURS -> R.plurals.interval_hours_short
        IntervalUnit.DAYS -> R.plurals.interval_days_short
    },
    count = value,
    value
)
