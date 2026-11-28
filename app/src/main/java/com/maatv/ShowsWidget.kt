package com.maatv

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.view.View
import android.widget.RemoteViews
import com.maatv.data.Store
import kotlin.math.roundToInt

/** Home-screen widget with Mom's first four shows; tapping one opens Maa TV and plays it. */
class ShowsWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { draw(context, manager, it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        draw(context, manager, id)
    }

    companion object {
        const val ACTION_PLAY = "com.maatv.PLAY"
        const val EXTRA_TILE = "tile"

        private val CELLS = listOf(
            Triple(R.id.cell0, R.id.img0, R.id.name0),
            Triple(R.id.cell1, R.id.img1, R.id.name1),
            Triple(R.id.cell2, R.id.img2, R.id.name2),
            Triple(R.id.cell3, R.id.img3, R.id.name3),
        )

        /** Redraws every placed widget, e.g. after shows were added, renamed or reordered. */
        fun refresh(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            manager.getAppWidgetIds(ComponentName(context, ShowsWidget::class.java)).forEach { draw(context, manager, it) }
        }

        private fun draw(context: Context, manager: AppWidgetManager, id: Int) {
            val store = Store(context)
            val data = store.load()
            val tiles = data.tiles.take(4)
            val hindi = data.language == "hi"
            val views = RemoteViews(context.packageName, R.layout.widget_shows)

            views.setOnClickPendingIntent(R.id.header, openApp(context, null, 0))
            views.setViewVisibility(R.id.empty, if (tiles.isEmpty()) View.VISIBLE else View.GONE)
            views.setTextViewText(R.id.empty, if (hindi) "Maa TV में शो जोड़ें" else "Add shows in Maa TV")
            views.setOnClickPendingIntent(R.id.empty, openApp(context, null, 0))
            views.setViewVisibility(R.id.row0, if (tiles.isEmpty()) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.row1, if (tiles.size <= 2) View.GONE else View.VISIBLE)

            // Size each poster to its cell so the rounded corners aren't cropped away.
            val opts = manager.getAppWidgetOptions(id)
            val dp = context.resources.displayMetrics.density
            val w = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250).coerceAtLeast(120)
            val h = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 250).coerceAtLeast(120)
            val cellW = (w - 28) / 2f
            val cellH = (h - 62) / 2f
            val scale = (220 / cellW).coerceAtMost(dp)

            CELLS.forEachIndexed { i, (cell, img, name) ->
                val tile = tiles.getOrNull(i)
                if (tile == null) {
                    views.setViewVisibility(cell, View.INVISIBLE)
                    return@forEachIndexed
                }
                views.setViewVisibility(cell, View.VISIBLE)
                views.setTextViewText(name, tile.name)
                val poster = store.loadPoster(tile.poster)
                views.setImageViewBitmap(img, rounded(poster, (cellW * scale).roundToInt(), (cellH * scale).roundToInt(), 16 * scale))
                views.setOnClickPendingIntent(cell, openApp(context, tile.id, i + 1))
            }
            manager.updateAppWidget(id, views)
        }

        private fun openApp(context: Context, tileId: String?, request: Int): PendingIntent {
            val intent = Intent(context, MainActivity::class.java).apply {
                if (tileId != null) {
                    action = ACTION_PLAY
                    putExtra(EXTRA_TILE, tileId)
                }
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
            return PendingIntent.getActivity(context, request, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        /** The poster cropped to w×h with rounded corners; a plain gradient-coloured card if there is none. */
        private fun rounded(src: Bitmap?, w: Int, h: Int, radius: Float): Bitmap {
            val out = Bitmap.createBitmap(w.coerceAtLeast(1), h.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val rect = RectF(0f, 0f, w.toFloat(), h.toFloat())
            if (src == null) {
                paint.color = 0xFF3A2A6B.toInt()
                canvas.drawRoundRect(rect, radius, radius, paint)
                return out
            }
            canvas.drawRoundRect(rect, radius, radius, paint)
            paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.SRC_IN)
            // Centre-crop the poster into the cell.
            val s = maxOf(w / src.width.toFloat(), h / src.height.toFloat())
            val cw = (w / s).roundToInt().coerceAtMost(src.width)
            val ch = (h / s).roundToInt().coerceAtMost(src.height)
            val sx = (src.width - cw) / 2
            val sy = (src.height - ch) / 4 // a little above centre: titles and faces sit high on posters
            canvas.drawBitmap(src, Rect(sx, sy, sx + cw, sy + ch), rect, paint)
            return out
        }
    }
}
