package com.hypercharge.ui

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.github.mikephil.charting.charts.LineChart
import com.google.android.material.slider.Slider
import com.hypercharge.R
import com.hypercharge.config.ChargeConfig
import com.hypercharge.config.PowerLevel
import com.hypercharge.monitor.ChargeMonitor
import com.hypercharge.monitor.MonitorData
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * HyperCharge 设置页面 Activity。
 *
 * UI 布局 (自上而下):
 *   1. MPAndroidChart 实时充电曲线 (功率·电压·温度)
 *   2. 实时指标卡片 (功率/电压/电流/电量/限流状态)
 *   3. 温度保护上限滑动条 (40°C ~ 50°C)
 *   4. 充电功率档位下拉选择 (15W/30W/60W/90W/120W)
 *   5. 运行日志区域
 *
 * 数据刷新: 每 1s 轮询 IPC 文件 (/data/local/tmp/hypercharge/status.json)
 */
class SettingsActivity : AppCompatActivity() {

    // ── 视图引用 ──
    private lateinit var chart: LineChart
    private lateinit var tvPower: TextView
    private lateinit var tvVoltage: TextView
    private lateinit var tvTemp: TextView
    private lateinit var tvCurrent: TextView
    private lateinit var tvLevel: TextView
    private lateinit var tvLimit: TextView
    private lateinit var tvTempThreshold: TextView
    private lateinit var tvLog: TextView

    private lateinit var sliderTemp: Slider
    private lateinit var spinnerPower: android.widget.Spinner

    // ── 数据 ──
    private val handler = Handler(Looper.getMainLooper())
    private var pollingRunning = false
    private val logBuilder = StringBuilder()
    private val dateFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    private var logLineCount = 0
    private val maxLogLines = 200

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_settings)

        // 绑定视图
        bindViews()

        // 初始化图表
        ChartHelper.initChart(chart)

        // 加载配置 & 初始化控件
        val config = ChargeConfig.load()
        setupTempSlider(config)
        setupPowerSpinner(config)

        // 启动轮询
        startPolling()
    }

    override fun onDestroy() {
        super.onDestroy()
        pollingRunning = false
        handler.removeCallbacksAndMessages(null)
    }

    // ═══════════════ 视图绑定 ═══════════════

    private fun bindViews() {
        chart = findViewById(R.id.chart)
        tvPower = findViewById(R.id.tv_power)
        tvVoltage = findViewById(R.id.tv_voltage)
        tvTemp = findViewById(R.id.tv_temp)
        tvCurrent = findViewById(R.id.tv_current)
        tvLevel = findViewById(R.id.tv_level)
        tvLimit = findViewById(R.id.tv_limit)
        tvTempThreshold = findViewById(R.id.tv_temp_threshold)
        tvLog = findViewById(R.id.tv_log)
        sliderTemp = findViewById(R.id.slider_temp)
        spinnerPower = findViewById(R.id.spinner_power)
    }

    // ═══════════════ 温度滑动条 ═══════════════

    private fun setupTempSlider(config: ChargeConfig) {
        sliderTemp.value = config.tempThreshold
        tvTempThreshold.text = "${config.tempThreshold.toInt()}°C"

        sliderTemp.setLabelFormatter { value -> "${value.toInt()}°C" }

        sliderTemp.addOnChangeListener { _, value, fromUser ->
            if (fromUser) {
                tvTempThreshold.text = "${value.toInt()}°C"
                ChargeConfig.update { it.tempThreshold = value }
                appendLog("⚙ 温度阈值 → ${value.toInt()}°C")
            }
        }
    }

    // ═══════════════ 功率档位下拉 ═══════════════

    private fun setupPowerSpinner(config: ChargeConfig) {
        val levels = PowerLevel.entries.map { it.label }.toTypedArray()
        val adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_item,
            levels
        ).apply {
            setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
        }
        spinnerPower.adapter = adapter

        // 选中当前档位
        val currentIdx = PowerLevel.entries.indexOfFirst { it.label == config.powerLevel }
        if (currentIdx >= 0) spinnerPower.setSelection(currentIdx)

        spinnerPower.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(
                parent: AdapterView<*>?,
                view: android.view.View?,
                position: Int,
                id: Long
            ) {
                val selectedLabel = levels[position]
                ChargeConfig.update { it.powerLevel = selectedLabel }
                appendLog("⚙ 功率档位 → $selectedLabel")
            }

            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    // ═══════════════ 定时轮询 ═══════════════

    private fun startPolling() {
        pollingRunning = true
        val pollRunnable = object : Runnable {
            override fun run() {
                if (!pollingRunning) return

                val data = ChargeMonitor.readStatus()
                if (data != null) {
                    updateUI(data)
                }

                handler.postDelayed(this, 1000)
            }
        }
        handler.post(pollRunnable)
    }

    // ═══════════════ UI 更新 ═══════════════

    private fun updateUI(data: MonitorData) {
        // ── 指标卡片 ──
        tvPower.text = String.format("%.1f W", data.power)
        tvVoltage.text = String.format("%.2f V", data.voltage)
        tvTemp.text = String.format("%.1f°C", data.temp)
        tvCurrent.text = String.format("%.0f mA", data.current)
        tvLevel.text = String.format("%d%%", data.level)

        // ── 限流 / 干预状态 ──
        if (data.intervened && data.limited) {
            tvLimit.text = "温控降档"
            tvLimit.setTextColor(getColor(R.color.accent_warn))
        } else if (data.intervened) {
            tvLimit.text = "模块活跃"
            tvLimit.setTextColor(getColor(R.color.accent))
        } else {
            tvLimit.text = "待命"
            tvLimit.setTextColor(getColor(R.color.text_secondary))
        }

        // ── 图表数据点 ──
        ChartHelper.addEntry(chart, data.power, data.voltage, data.temp)

        // ── 运行日志 ──
        appendLog(formatLogLine(data))
    }

    // ═══════════════ 日志系统 ═══════════════

    /**
     * 格式化心跳日志行。
     * 格式: HH:mm:ss | P:xxx.xW | V:x.xxV | I:xxxmA | T:xx.x°C | Lvl:xx% | 限流:是/否 | 干预:是/否
     */
    private fun formatLogLine(data: MonitorData): String {
        val time = dateFormat.format(Date(data.timestamp))
        val limitStr = if (data.limited) "限流" else "正常"
        val interveneStr = if (data.intervened) "干预" else "待命"
        return String.format(
            "%s | P:%5.1fW | V:%4.2fV | I:%5.0fmA | T:%4.1f°C | Lvl:%2d%% | %s | %s",
            time, data.power, data.voltage, data.current,
            data.temp, data.level, limitStr, interveneStr
        )
    }

    private fun appendLog(line: String) {
        logBuilder.append(line).append("\n")
        logLineCount++

        // 限制日志行数，防止内存溢出
        while (logLineCount > maxLogLines) {
            val idx = logBuilder.indexOf("\n")
            if (idx >= 0) {
                logBuilder.delete(0, idx + 1)
                logLineCount--
            } else break
        }

        tvLog.text = logBuilder.toString()

        // 自动滚动到底部
        findViewById<android.widget.ScrollView>(R.id.scroll_log).post {
            findViewById<android.widget.ScrollView>(R.id.scroll_log).fullScroll(
                android.view.View.FOCUS_DOWN
            )
        }
    }
}