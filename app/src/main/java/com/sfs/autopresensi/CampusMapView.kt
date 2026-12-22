package com.sfs.autopresensi

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View

/**
 * Lightweight stylized campus map used on the Presensi screen so the layout mirrors the reference
 * app's map + accuracy marker without requiring a Google Maps API key.
 */
class CampusMapView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0
) : View(context, attrs, defStyleAttr) {

    private val density = resources.displayMetrics.density
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#ffedf0e8") }
    private val parkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#ffd4e8cf") }
    private val waterPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#ffb9dcf7") }
    private val roadPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val roadEdgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#ffd9ded4")
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val accuracyFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#330087ff")
        style = Paint.Style.FILL
    }
    private val accuracyStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#990087ff")
        style = Paint.Style.STROKE
        strokeWidth = 1.5f * density
    }
    private val dotWhite = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val dotBlue = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#ff0087ff")
        style = Paint.Style.FILL
    }
    private val waterPath = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return

        canvas.drawRect(0f, 0f, w, h, bgPaint)

        // Parks / building blocks.
        canvas.drawRoundRect(0.04f * w, 0.08f * h, 0.32f * w, 0.34f * h, 12 * density, 12 * density, parkPaint)
        canvas.drawRoundRect(0.66f * w, 0.12f * h, 0.96f * w, 0.38f * h, 12 * density, 12 * density, parkPaint)
        canvas.drawRoundRect(0.08f * w, 0.64f * h, 0.40f * w, 0.92f * h, 12 * density, 12 * density, parkPaint)
        canvas.drawRoundRect(0.68f * w, 0.66f * h, 0.94f * w, 0.9f * h, 12 * density, 12 * density, parkPaint)

        // River.
        waterPath.reset()
        waterPath.moveTo(0.58f * w, 0f)
        waterPath.cubicTo(0.62f * w, 0.25f * h, 0.48f * w, 0.45f * h, 0.56f * w, 0.7f * h)
        waterPath.cubicTo(0.6f * w, 0.82f * h, 0.54f * w, 0.92f * h, 0.52f * w, h)
        waterPath.lineTo(0.60f * w, h)
        waterPath.cubicTo(0.62f * w, 0.9f * h, 0.68f * w, 0.8f * h, 0.64f * w, 0.68f * h)
        waterPath.cubicTo(0.58f * w, 0.45f * h, 0.72f * w, 0.25f * h, 0.68f * w, 0f)
        waterPath.close()
        canvas.drawPath(waterPath, waterPaint)

        // Roads.
        roadEdgePaint.strokeWidth = 13f * density
        roadPaint.strokeWidth = 9f * density
        drawRoad(canvas, 0f, 0.48f * h, w, 0.42f * h)
        drawRoad(canvas, 0f, 0.58f * h, w, 0.56f * h)
        drawRoad(canvas, 0.28f * w, 0f, 0.34f * w, h)
        drawRoad(canvas, 0.72f * w, 0f, 0.76f * w, h)
        drawRoad(canvas, 0.12f * w, 0.2f * h, 0.52f * w, 0.7f * h)

        // Accuracy circle + location marker at the campus point.
        val cx = w * 0.5f
        val cy = h * 0.5f
        val radius = 70f * density
        canvas.drawCircle(cx, cy, radius, accuracyFill)
        canvas.drawCircle(cx, cy, radius, accuracyStroke)
        canvas.drawCircle(cx, cy, 9f * density, dotWhite)
        canvas.drawCircle(cx, cy, 6f * density, dotBlue)
    }

    private fun drawRoad(canvas: Canvas, x1: Float, y1: Float, x2: Float, y2: Float) {
        canvas.drawLine(x1, y1, x2, y2, roadEdgePaint)
        canvas.drawLine(x1, y1, x2, y2, roadPaint)
    }
}
