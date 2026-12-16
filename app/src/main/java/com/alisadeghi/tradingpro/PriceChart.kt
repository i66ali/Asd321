package com.alisadeghi.tradingpro

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun PriceChart(
    candles: List<MarketCandle>,
    result: IndicatorResult?,
    settings: IndicatorSettings,
    digits: Int,
    showLinReg: Boolean,
    showZones: Boolean,
    showSR: Boolean,
    showTrails: Boolean,
    showMarkers: Boolean,
    hideMainCandles: Boolean,
    modifier: Modifier = Modifier,
    visibleCount: Int = 80,
    panOffset: Int = 0,
    priceScale: Float = 1f,
    priceShift: Float = 0f,
    onTransform: (Int, Int) -> Unit = { _, _ -> },
    onPriceTransform: (Float, Float) -> Unit = { _, _ -> },
    onTap: (Int?) -> Unit = {}
) {
    val axisW = 68.dp
    val density = LocalDensity.current
    val textSizePx = with(density) { 9.dp.toPx() }
    val labelSizePx = with(density) { 8.dp.toPx() }

    val bars by rememberUpdatedState(result?.candles ?: candles)
    val curVisible by rememberUpdatedState(visibleCount)
    val curPan by rememberUpdatedState(panOffset)
    val curScale by rememberUpdatedState(priceScale)
    val curShift by rememberUpdatedState(priceShift)

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, zoom, _ ->
                    val b = bars
                    if (b.isEmpty()) return@detectTransformGestures
                    val plotW = size.width - axisW.toPx()
                    val onAxis = centroid.x > plotW - 16.dp.toPx()
                    if (onAxis) {
                        val newScale = (curScale * zoom).coerceIn(0.25f, 6f)
                        val newShift = (curShift - pan.y / max(size.height.toFloat(), 1f)).coerceIn(-4f, 4f)
                        onPriceTransform(newScale, newShift)
                    } else {
                        val newVis = if (zoom != 1f) {
                            (curVisible / zoom).roundToInt().coerceIn(15, max(b.size, 20))
                        } else curVisible
                        val barW = plotW / max(newVis, 1)
                        val deltaBars = (pan.x / barW).roundToInt()
                        val newPan = (curPan + deltaBars).coerceIn(0, max(0, b.size - newVis))
                        onTransform(newVis, newPan)
                    }
                }
            }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val b = bars
                    if (b.isEmpty()) { onTap(null); return@detectTapGestures }
                    val plotW = size.width - axisW.toPx()
                    val vis = curVisible.coerceIn(1, b.size)
                    val pan = curPan.coerceIn(0, max(0, b.size - vis))
                    val startIdx = b.size - vis - pan
                    val barW = plotW / vis
                    val idx = startIdx + (offset.x / barW).toInt()
                    onTap(if (idx in b.indices) idx else null)
                }
            }
    ) {
        val bList = bars
        if (bList.isEmpty()) return@Canvas
        val plotW = size.width - axisW.toPx()
        val plotH = size.height * 0.85f
        val total = bList.size
        val vis = visibleCount.coerceIn(min(15, total), total)
        val pan = panOffset.coerceIn(0, max(0, total - vis))
        val startIdx = (total - vis - pan).coerceIn(0, max(0, total - 1))
        val endIdx = min(total, startIdx + vis)
        if (startIdx >= endIdx) return@Canvas
        val view = bList.subList(startIdx, endIdx)
        val offsetBars = startIdx

        val axisTextPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.parseColor("#8B93A5")
            textSize = textSizePx
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.LEFT
        }
        val lastPricePaint = android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = textSizePx
            isAntiAlias = true
            isFakeBoldText = true
            textAlign = android.graphics.Paint.Align.LEFT
        }
        val whiteLabelPaint = android.graphics.Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = labelSizePx
            isAntiAlias = true
            textAlign = android.graphics.Paint.Align.CENTER
            isFakeBoldText = true
        }

        var lo = Double.MAX_VALUE
        var hi = -Double.MAX_VALUE

        if (!hideMainCandles || !showLinReg) {
            lo = min(lo, view.minOf { it.low })
            hi = max(hi, view.maxOf { it.high })
        }
        result?.let { r ->
            if (showLinReg && r.linregCandles.isNotEmpty()) {
                val lcEnd = min(endIdx, r.linregCandles.size)
                if (startIdx < lcEnd) {
                    r.linregCandles.subList(startIdx, lcEnd).forEach { lc ->
                        lc?.let { lo = min(lo, it.low); hi = max(hi, it.high) }
                    }
                }
                val slEnd = min(endIdx, r.signalLine.size)
                if (startIdx < slEnd) {
                    for (i in startIdx until slEnd) {
                        val v = r.signalLine[i]
                        if (v.isFinite()) { lo = min(lo, v); hi = max(hi, v) }
                    }
                }
            }
            if (showTrails) {
                val bEnd = min(endIdx, r.buyTrail.size)
                val sEnd = min(endIdx, r.sellTrail.size)
                for (i in startIdx until bEnd) {
                    val v = r.buyTrail[i]
                    if (v.isFinite()) { lo = min(lo, v); hi = max(hi, v) }
                }
                for (i in startIdx until sEnd) {
                    val v = r.sellTrail[i]
                    if (v.isFinite()) { lo = min(lo, v); hi = max(hi, v) }
                }
            }
            if (showSR) r.srLevels.forEach { (_, p) ->
                if (p.isFinite() && p > lo * 0.5 && p < hi * 1.5) { lo = min(lo, p); hi = max(hi, p) }
            }
            if (showZones) {
                (r.zonesUpper + r.zonesLower).forEach { (_, a, b) ->
                    if (a.isFinite() && b.isFinite()) {
                        lo = min(lo, min(a, b))
                        hi = max(hi, max(a, b))
                    }
                }
            }
        }
        if (!lo.isFinite() || !hi.isFinite() || hi <= lo) {
            lo = view.minOfOrNull { it.low } ?: 0.0
            hi = view.maxOfOrNull { it.high } ?: 1.0
        }
        val pad = (hi - lo) * 0.06f
        val baseLo = lo - pad
        val baseHi = hi + pad
        val baseRange = max(baseHi - baseLo, 1e-10)
        val center = (baseLo + baseHi) / 2.0 + priceShift * baseRange
        val half = (baseRange / 2.0) / priceScale.coerceIn(0.2f, 6f)
        val viewLo = center - half
        val viewHi = center + half
        val range = max(viewHi - viewLo, 1e-10)

        fun yOf(p: Double): Float = (plotH - ((p - viewLo) / range * plotH)).toFloat()
        val barW = plotW / max(view.size, 1)
        val bodyW = (barW * 0.62f).coerceAtLeast(1f)
        fun xOf(i: Int): Float = ((i - offsetBars) + 0.5f) * barW

        val axisTicks = 6
        val gridColor = Color(0xFF262C3A)
        for (t in 0..axisTicks) {
            val price = viewLo + range * t / axisTicks
            val y = yOf(price)
            drawLine(gridColor, Offset(0f, y), Offset(plotW, y), 1f)
            drawIntoCanvas {
                it.nativeCanvas.drawText(
                    Formats.price(price, digits),
                    plotW + 6.dp.toPx(),
                    y + 3.dp.toPx(),
                    axisTextPaint
                )
            }
        }

        result?.let { r ->
            if (showZones) {
                fun drawZone(z: Triple<Int, Double, Double>, col: Color) {
                    if (z.first >= total) return
                    val x1 = if (z.first < offsetBars) 0f else xOf(z.first) - barW / 2
                    if (z.second.isFinite())
                        drawLine(col, Offset(x1, yOf(z.second)), Offset(plotW, yOf(z.second)), 8.dp.toPx())
                    if (z.third.isFinite())
                        drawLine(col, Offset(x1, yOf(z.third)), Offset(plotW, yOf(z.third)), 8.dp.toPx())
                }
                r.zonesUpper.forEach { drawZone(it, Color(0x55EF4444)) }
                r.zonesLower.forEach { drawZone(it, Color(0x5522C55E)) }
            }
            if (showSR) {
                val lastClose = bList.last().close
                r.srLevels.forEach { (label, p) ->
                    if (p.isFinite() && p > viewLo && p < viewHi) {
                        val y = yOf(p)
                        val col = if (lastClose > p) Color(0xAA22C55E) else Color(0xAAEF4444)
                        drawLine(col, Offset(0f, y), Offset(plotW, y), 1.5f)
                        drawIntoCanvas {
                            it.nativeCanvas.drawText(label, 4.dp.toPx(), y - 3.dp.toPx(), axisTextPaint)
                        }
                    }
                }
            }
        }

        if (!hideMainCandles) {
            view.forEachIndexed { vi, c ->
                val x = (vi + 0.5f) * barW
                val up = c.close >= c.open
                val col = if (up) Green else Red
                drawLine(col, Offset(x, yOf(c.high)), Offset(x, yOf(c.low)), 2f)
                val top = yOf(max(c.open, c.close))
                val bot = yOf(min(c.open, c.close))
                drawRect(col, Offset(x - bodyW / 2, top), Size(bodyW, max(bot - top, 1f)))
            }
        }

        result?.let { r ->
            if (showLinReg) {
                view.forEachIndexed { vi, _ ->
                    val i = vi + offsetBars
                    val lc = r.linregCandles.getOrNull(i)
                    if (lc != null) {
                        val x = (vi + 0.5f) * barW
                        val pos = r.positionState.getOrElse(i) { 0 }
                        val dirUp = lc.close >= lc.open
                        val upColor = when {
                            pos == 1 -> Green
                            pos == -1 -> Red
                            dirUp -> Green
                            else -> Red
                        }
                        val alpha = if (hideMainCandles) 0xFF else 0x88
                        val lcCol = upColor.copy(alpha = alpha / 255f)
                        drawLine(lcCol, Offset(x, yOf(lc.high)), Offset(x, yOf(lc.low)), if (hideMainCandles) 2f else 1.5f)
                        val lTop = yOf(max(lc.open, lc.close))
                        val lBot = yOf(min(lc.open, lc.close))
                        drawRect(lcCol, Offset(x - bodyW / 2, lTop), Size(bodyW, max(lBot - lTop, 1f)))
                    }
                }
            }

            fun pathOf(arr: DoubleArray, col: Color, width: Float) {
                val p = Path()
                var started = false
                val limit = min(offsetBars + view.size, arr.size)
                for (i in offsetBars until limit) {
                    val v = arr[i]
                    if (!v.isFinite()) { started = false; continue }
                    val x = xOf(i)
                    val y = yOf(v)
                    if (!started) { p.moveTo(x, y); started = true } else p.lineTo(x, y)
                }
                drawPath(p, col, style = Stroke(width))
            }
            if (showLinReg) pathOf(r.signalLine, Blue, 2.5f)
            if (showTrails) {
                pathOf(r.buyTrail, Color(0xCC22C55E), 1.5f)
                pathOf(r.sellTrail, Color(0xCCEF4444), 1.5f)
            }
            if (showMarkers) {
                r.buyMarkers.forEach { i ->
                    if (i in offsetBars until (offsetBars + view.size) && i in bList.indices) {
                        val y = yOf(bList[i].low) + 14.dp.toPx()
                        val boxW = 34.dp.toPx()
                        val boxH = 12.dp.toPx()
                        drawRoundRect(
                            color = Color(0xCC22C55E),
                            topLeft = Offset(xOf(i) - boxW / 2, y),
                            size = Size(boxW, boxH),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                        )
                        drawIntoCanvas { it.nativeCanvas.drawText("Buy", xOf(i), y + 9.dp.toPx(), whiteLabelPaint) }
                    }
                }
                r.sellMarkers.forEach { i ->
                    if (i in offsetBars until (offsetBars + view.size) && i in bList.indices) {
                        val y = yOf(bList[i].high) - 20.dp.toPx()
                        val boxW = 34.dp.toPx()
                        val boxH = 12.dp.toPx()
                        drawRoundRect(
                            color = Color(0xCCEF4444),
                            topLeft = Offset(xOf(i) - boxW / 2, y),
                            size = Size(boxW, boxH),
                            cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                        )
                        drawIntoCanvas { it.nativeCanvas.drawText("Sell", xOf(i), y + 9.dp.toPx(), whiteLabelPaint) }
                    }
                }
            }
        }

        val last = bList.last()
        val lastY = yOf(last.close)
        drawIntoCanvas {
            it.nativeCanvas.drawText(
                Formats.price(last.close, digits),
                plotW + 6.dp.toPx(),
                lastY.coerceIn(10f, max(plotH, 12f)),
                lastPricePaint
            )
        }
        drawLine(White, Offset(0f, lastY), Offset(plotW, lastY), 1f)

        val vols = view.map { it.volume }
        val vMax = max(vols.maxOrNull() ?: 1e-10, 1e-10)
        view.forEachIndexed { vi, c ->
            val h = (c.volume / vMax * (size.height - plotH) * 0.9f).toFloat()
            drawRect(
                if (c.close >= c.open) Color(0x4422C55E) else Color(0x44EF4444),
                Offset((vi + 0.15f) * barW, size.height - h),
                Size(bodyW, h)
            )
        }
    }
}
