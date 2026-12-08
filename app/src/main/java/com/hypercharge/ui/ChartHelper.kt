package com.hypercharge.ui

import android.content.Context
import android.graphics.Color
import android.graphics.DashPathEffect
import com.github.mikephil.charting.charts.LineChart
import com.github.mikephil.charting.components.Legend
import com.github.mikephil.charting.components.XAxis
import com.github.mikephil.charting.components.YAxis
import com.github.mikephil.charting.data.Entry
import com.github.mikephil.charting.data.LineData
import com.github.mikephil.charting.data.LineDataSet
import com.github.mikephil.charting.interfaces.datasets.ILineDataSet
import com.hypercharge.R

/**
 * MPAndroidChart 图表配置助手。
 *
 * 实时充电曲线图：
 *   左Y轴: 功率 (W) / 电压 (V)
 *   右Y轴: 温度 (°C)
 *   X轴: 时间（最近 N 个数据点）
 *
 * 风格: 深色背景，三色曲线，截图一致风格。
 */
object ChartHelper {

    /** 图表保留最大数据点数（约 60s @ 1s/点） */
    private const val MAX_DATA_POINTS = 60

    /**
     * 初始化 LineChart 基本样式（深色主题）。
     */
    fun initChart(chart: LineChart) {
        chart.apply {
            // ── 基础设置 ──
            setBackgroundColor(Color.parseColor("#0A0A1A"))
            description.isEnabled = false
            setTouchEnabled(true)
            isDragEnabled = true
            setScaleEnabled(true)
            setPinchZoom(true)
            setDrawGridBackground(false)
            isAutoScaleMinMaxEnabled = true
            setVisibleXRangeMaximum(30f)
            setExtraOffsets(8f, 4f, 8f, 12f)

            // ── 图例 ──
            legend.apply {
                form = Legend.LegendForm.LINE
                textSize = 10f
                textColor = Color.parseColor("#AAAAAA")
                verticalAlignment = Legend.LegendVerticalAlignment.TOP
                horizontalAlignment = Legend.LegendHorizontalAlignment.RIGHT
                orientation = Legend.LegendOrientation.HORIZONTAL
                setDrawInside(false)
                yOffset = -4f
            }

            // ── X 轴 ──
            xAxis.apply {
                position = XAxis.XAxisPosition.BOTTOM
                textColor = Color.parseColor("#667788")
                textSize = 9f
                setDrawGridLines(true)
                gridColor = Color.parseColor("#1AFFFFFF")
                setDrawAxisLine(true)
                axisLineColor = Color.parseColor("#33FFFFFF")
                granularity = 1f
                labelCount = 5
                valueFormatter = TimeAxisFormatter()
            }

            // ── 左 Y 轴 (功率 + 电压) ──
            axisLeft.apply {
                textColor = Color.parseColor("#667788")
                textSize = 9f
                setDrawGridLines(true)
                gridColor = Color.parseColor("#1AFFFFFF")
                setDrawAxisLine(true)
                axisLineColor = Color.parseColor("#33FFFFFF")
                setPosition(YAxis.YAxisLabelPosition.OUTSIDE_CHART)
                axisMinimum = 0f
                setLabelCount(5, true)
            }

            // ── 右 Y 轴 (温度) ──
            axisRight.apply {
                textColor = Color.parseColor("#FF375F")
                textSize = 9f
                setDrawGridLines(false)
                setDrawAxisLine(true)
                axisLineColor = Color.parseColor("#33FFFFFF")
                setPosition(YAxis.YAxisLabelPosition.OUTSIDE_CHART)
                axisMinimum = 20f
                axisMaximum = 55f
                setLabelCount(4, true)
            }

            // ── 初始数据集 ──
            data = LineData(
                createPowerDataSet(),
                createVoltageDataSet(),
                createTempDataSet()
            )
        }
    }

    /**
     * 向图表追加一个数据点。
     * @param chart LineChart 实例
     * @param powerW 功率 (W)
     * @param voltageV 电压 (V)
     * @param tempC 温度 (°C)
     */
    fun addEntry(chart: LineChart, powerW: Float, voltageV: Float, tempC: Float) {
        val data = chart.data ?: return

        // 功率 (左Y轴)
        val powerSet = data.getDataSetByIndex(0) as? LineDataSet ?: return
        val voltageSet = data.getDataSetByIndex(1) as? LineDataSet ?: return
        val tempSet = data.getDataSetByIndex(2) as? LineDataSet ?: return

        // 计算 X 索引（自动递增）
        val xIndex = (powerSet.entryCount).toFloat()

        data.addEntry(Entry(xIndex, powerW), 0)
        data.addEntry(Entry(xIndex, voltageV), 1)
        data.addEntry(Entry(xIndex, tempC), 2)

        // 移除超出窗口的旧数据
        trimDataSets(powerSet, voltageSet, tempSet)

        data.notifyDataChanged()
        chart.notifyDataSetChanged()

        // 滚动到最新数据
        chart.setVisibleXRangeMaximum(30f)
        chart.moveViewToX(xIndex - 29f)

        // 动态调整左Y轴（功率）范围
        chart.axisLeft.axisMaximum = maxOf(powerW * 1.15f, 10f)
    }

    /** 裁剪数据集，保持 MAX_DATA_POINTS 个点以内 */
    private fun trimDataSets(vararg sets: LineDataSet) {
        for (set in sets) {
            while (set.entryCount > MAX_DATA_POINTS) {
                set.removeFirst()
            }
        }
    }

    // ═══════════════ 数据集构建 ═══════════════

    /** 功率曲线 (黄色) */
    private fun createPowerDataSet(): LineDataSet {
        return LineDataSet(mutableListOf(), "功率(W)").apply {
            color = Color.parseColor("#FFD60A")
            lineWidth = 2f
            setCircleColor(Color.parseColor("#FFD60A"))
            circleRadius = 3f
            setDrawCircleHole(false)
            setDrawValues(false)
            mode = LineDataSet.Mode.CUBIC_BEZIER
            setDrawFilled(true)
            fillColor = Color.parseColor("#1AFFD60A")
            fillAlpha = 50
            axisDependency = YAxis.AxisDependency.LEFT
        }
    }

    /** 电压曲线 (绿色) */
    private fun createVoltageDataSet(): LineDataSet {
        return LineDataSet(mutableListOf(), "电压(V)").apply {
            color = Color.parseColor("#30D158")
            lineWidth = 1.5f
            setCircleColor(Color.parseColor("#30D158"))
            circleRadius = 2.5f
            setDrawCircleHole(false)
            setDrawValues(false)
            mode = LineDataSet.Mode.CUBIC_BEZIER
            axisDependency = YAxis.AxisDependency.LEFT
        }
    }

    /** 温度曲线 (红色) */
    private fun createTempDataSet(): LineDataSet {
        return LineDataSet(mutableListOf(), "温度(°C)").apply {
            color = Color.parseColor("#FF375F")
            lineWidth = 2f
            setCircleColor(Color.parseColor("#FF375F"))
            circleRadius = 3f
            setDrawCircleHole(false)
            setDrawValues(false)
            mode = LineDataSet.Mode.CUBIC_BEZIER
            axisDependency = YAxis.AxisDependency.RIGHT
            // 40°C 警告线 (虚线)
            enableDashedLine(40f, 1f, 0f)
        }
    }

    /**
     * X 轴时间格式化器。
     * 显示相对秒数 (-60s ~ now)。
     */
    private class TimeAxisFormatter : com.github.mikephil.charting.formatter.ValueFormatter() {
        override fun getFormattedValue(value: Float): String {
            val idx = value.toInt()
            val remaining = MAX_DATA_POINTS - idx
            return if (remaining <= 0) "now"
            else "-${remaining}s"
        }
    }
}