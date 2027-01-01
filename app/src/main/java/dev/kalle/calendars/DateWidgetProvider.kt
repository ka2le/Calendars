package dev.kalle.calendars

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Path
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.util.TypedValue
import android.widget.RemoteViews
import java.time.LocalDate

/** A stable home-screen entry: the launcher owns the clock, so updating the day needs no app process. */
class DateWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        LauncherIcon.sync(context)
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        updateAll(context)
    }

    companion object {
        /** Render only; called by midnight, clock/zone, boot and periodic recovery updates. */
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, DateWidgetProvider::class.java))
            if (ids.isEmpty()) return
            val background = scene(context, LocalDate.now())
            ids.forEach { id -> manager.updateAppWidget(id, views(context, background, manager.getAppWidgetOptions(id))) }
        }

        private fun views(context: Context, background: Bitmap, options: Bundle): RemoteViews {
            if (Build.VERSION.SDK_INT >= 31) {
                @Suppress("DEPRECATION")
                val sizes = options.getParcelableArrayList<SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                    ?.filter { it.width > 0 && it.height > 0 }?.distinct()?.take(16)
                if (!sizes.isNullOrEmpty()) {
                    return RemoteViews(sizes.associateWith { size -> sizedViews(context, background, size.width, size.height) })
                }
            }
            // Older hosts report portrait/landscape bounds instead of the exact size list.
            val portrait = sizedViews(context, background,
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 80).toFloat(),
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 96).toFloat())
            val landscape = sizedViews(context, background,
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 80).toFloat(),
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 96).toFloat())
            return RemoteViews(landscape, portrait)
        }

        private fun sizedViews(context: Context, background: Bitmap, width: Float, height: Float): RemoteViews =
            RemoteViews(context.packageName, R.layout.date_widget).apply {
            setContentDescription(R.id.widget_open, if (AppLanguage.isSwedish(context)) "Öppna Calendars" else "Open Calendars")
            setImageViewBitmap(R.id.widget_scene, background)
            if (Build.VERSION.SDK_INT >= 31) {
                // Fill an ordinary shortcut cell, reserving room for its name. Compact hosts can scale down.
                val labelHeight = 16f * context.resources.configuration.fontScale
                val iconSize = minOf(64f, width, height - labelHeight - 4f).coerceAtLeast(16f)
                setViewLayoutWidth(R.id.widget_icon, iconSize, TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutHeight(R.id.widget_icon, iconSize, TypedValue.COMPLEX_UNIT_DIP)
                setViewLayoutHeight(R.id.widget_label, labelHeight, TypedValue.COMPLEX_UNIT_DIP)
                setTextViewTextSize(R.id.widget_day, TypedValue.COMPLEX_UNIT_DIP, iconSize / 2f)
                setTextViewTextSize(R.id.widget_day_shadow, TypedValue.COMPLEX_UNIT_DIP, iconSize / 2f)
            }
            // Target the real activity, whose component never changes with the launcher date alias.
            val open = Intent(context, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            setOnClickPendingIntent(R.id.widget_open, PendingIntent.getActivity(context, 2402, open,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE))
        }

        /** The same 108/72 scene crop, in the rounded-square silhouette of the app shortcut. */
        private fun scene(context: Context, date: LocalDate): Bitmap {
            return Bitmap.createBitmap(256, 256, Bitmap.Config.ARGB_8888).also { bitmap ->
                val canvas = Canvas(bitmap)
                val size = bitmap.width.toFloat()
                canvas.scale(size, size)
                canvas.clipPath(Path().apply {
                    moveTo(.5f, 0f)
                    cubicTo(.1f, 0f, 0f, .1f, 0f, .5f)
                    cubicTo(0f, .9f, .1f, 1f, .5f, 1f)
                    cubicTo(.9f, 1f, 1f, .9f, 1f, .5f)
                    cubicTo(1f, .1f, .9f, 0f, .5f, 0f)
                    close()
                })
                // Both layers use 512 visible units. Only the launcher background has 128 units of bleed.
                canvas.scale(1f / 512f, 1f / 512f)
                val decoration = widgetDecoration(date)
                val x = decoration?.sceneX ?: 0
                val y = decoration?.sceneY ?: 0
                context.getDrawable(MonthScenes[date.monthValue - 1])!!.apply {
                    setBounds(-128 + x, -128 + y, 640 + x, 640 + y)
                    draw(canvas)
                }
                if (decoration != null) {
                    context.getDrawable(decoration.drawable)!!.apply {
                        setBounds(0, 0, 512, 512)
                        draw(canvas)
                    }
                }
            }
        }
    }
}
