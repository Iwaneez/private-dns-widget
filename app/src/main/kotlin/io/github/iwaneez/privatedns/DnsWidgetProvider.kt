package io.github.iwaneez.privatedns

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.util.SizeF
import android.widget.RemoteViews

class DnsWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        if (appWidgetIds.isNotEmpty()) manager.updateAppWidget(appWidgetIds, buildViews(context))
    }

    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context) ?: return
            val ids = manager.getAppWidgetIds(ComponentName(context, DnsWidgetProvider::class.java))
            if (ids.isNotEmpty()) manager.updateAppWidget(ids, buildViews(context))
        }

        private fun buildViews(context: Context): RemoteViews {
            val canWrite = PrivateDns.canWrite(context)
            val mode = PrivateDns.mode(context)
            val custom = mode == PrivateDns.Mode.HOSTNAME

            val subtitle = when {
                !canWrite -> context.getString(R.string.widget_setup_needed)
                custom -> PrivateDns.systemHostname(context) ?: context.getString(R.string.mode_custom)
                mode == PrivateDns.Mode.OFF -> context.getString(R.string.mode_off)
                else -> context.getString(R.string.mode_automatic)
            }
            val shortLabel = when {
                !canWrite -> context.getString(R.string.widget_setup_short)
                custom -> context.getString(R.string.widget_short_custom)
                mode == PrivateDns.Mode.OFF -> context.getString(R.string.mode_off)
                else -> context.getString(R.string.widget_short_automatic)
            }

            // Without the permission a tap opens the app's setup screen instead of toggling.
            val tap = if (canWrite) {
                PendingIntent.getBroadcast(
                    context, 0, Intent(context, ToggleReceiver::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            } else {
                PendingIntent.getActivity(
                    context, 0,
                    Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }

            fun styled(layout: Int, text: String): RemoteViews =
                RemoteViews(context.packageName, layout).apply {
                    setInt(
                        R.id.widget_root, "setBackgroundResource",
                        if (custom) R.drawable.widget_bg_on else R.drawable.widget_bg_off,
                    )
                    setImageViewResource(
                        R.id.widget_icon,
                        if (custom) R.drawable.ic_shield_on else R.drawable.ic_shield_off,
                    )
                    // Colour resources (not resolved colours) so the launcher re-resolves them for dark mode.
                    setColorStateList(
                        R.id.widget_icon, "setImageTintList",
                        if (custom) R.color.widget_on_text else R.color.widget_off_text,
                    )
                    setColor(
                        R.id.widget_title, "setTextColor",
                        if (custom) R.color.widget_on_text else R.color.widget_off_text,
                    )
                    setColor(
                        R.id.widget_subtitle, "setTextColor",
                        if (custom) R.color.widget_on_subtext else R.color.widget_off_subtext,
                    )
                    setTextViewText(R.id.widget_subtitle, text)
                    setOnClickPendingIntent(R.id.widget_root, tap)
                }

            // The launcher picks the closest layout that fits: 1x1 gets icon + short label,
            // 2x1 stacks icon over the text, three cells and wider put them side by side.
            return RemoteViews(
                mapOf(
                    SizeF(40f, 40f) to styled(R.layout.widget_small, shortLabel),
                    SizeF(110f, 80f) to styled(R.layout.widget_medium, subtitle),
                    SizeF(200f, 40f) to styled(R.layout.widget_wide, subtitle),
                ),
            )
        }
    }
}
