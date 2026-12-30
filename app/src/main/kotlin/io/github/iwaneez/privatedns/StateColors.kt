package io.github.iwaneez.privatedns

import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes

/**
 * How one state (custom DNS on or off) is painted on the widget, and "on" on the app's status
 * card as well. The colours are resources so that the launcher resolves them for light and dark
 * itself, and so that the app and the widget cannot drift apart.
 */
data class StateColors(
    @DrawableRes val widgetBackground: Int,
    @ColorRes val background: Int,
    @ColorRes val text: Int,
    @ColorRes val subtext: Int,
) {
    companion object {
        /** [dynamic] picks the phone's colour palette over the app's own green. */
        fun of(dynamic: Boolean, on: Boolean): StateColors = when {
            dynamic && on -> StateColors(
                R.drawable.widget_bg_on_dynamic,
                R.color.widget_dynamic_on_bg, R.color.widget_dynamic_on_text, R.color.widget_dynamic_on_subtext,
            )
            dynamic -> StateColors(
                R.drawable.widget_bg_off_dynamic,
                R.color.widget_dynamic_off_bg, R.color.widget_dynamic_off_text, R.color.widget_dynamic_off_subtext,
            )
            on -> StateColors(
                R.drawable.widget_bg_on,
                R.color.widget_on_bg, R.color.widget_on_text, R.color.widget_on_subtext,
            )
            else -> StateColors(
                R.drawable.widget_bg_off,
                R.color.widget_off_bg, R.color.widget_off_text, R.color.widget_off_subtext,
            )
        }
    }
}
