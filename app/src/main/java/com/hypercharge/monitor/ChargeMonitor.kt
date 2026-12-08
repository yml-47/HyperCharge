package com.hypercharge.monitor

import com.google.gson.Gson
import java.io.File

/**
 * 充电实时监控器 — 从 MTK sysfs 节点读取数据。
 *
 * 路径注释：此工具类在 system_server Hook 进程中使用时可直接读取 sysfs；
 * 在 UI 进程中使用时需 root 权限（通过 su 执行），因为普通应用无权访问 /sys/class/power_supply/。
 */
object ChargeMonitor {

    private val gson = Gson()

    // ═══════════════ sysfs 读取辅助 ═══════════════

    /** 读取 sysfs 节点整数值，失败返回 0 */
    private fun readInt(path: String): Int {
        return try {
            File(path).readText().trim().toIntOrNull() ?: 0
        } catch (_: Exception) { 0 }
    }

    /** 读取 sysfs 节点字符串，去除换行 */
    private fun readStr(path: String): String {
        return try {
            File(path).readText().trim()
        } catch (_: Exception) { "" }
    }

    // ═══════════════ 单项读取 ═══════════════

    /** 电池电压 (V) */
    fun readVoltage(): Float = readInt(MtkSysfsNodes.VOLTAGE_NOW) / 1_000_000f

    /** 充电电流 (mA，正=充电，负=放电) */
    fun readCurrent(): Float = readInt(MtkSysfsNodes.CURRENT_NOW) / 1000f

    /** 电池温度 (°C) */
    fun readTemp(): Float = readInt(MtkSysfsNodes.TEMP) / 10f

    /** 电池电量 (0~100) */
    fun readLevel(): Int = readInt(MtkSysfsNodes.CAPACITY)

    /** 充电状态字符串 */
    fun readChargeStatus(): String = readStr(MtkSysfsNodes.STATUS)

    // ═══════════════ 复合采集 ═══════════════

    /**
     * 一次性读取所有监控数据。
     * 在 system_server 进程中运行，每隔 ~1s 被调用。
     */
    fun collect(): MonitorData {
        val voltage = readVoltage()
        val current = readCurrent()
        val temp = readTemp()
        val level = readLevel()
        val status = readChargeStatus()
        val power = voltage * (current / 1000f) // mA→A 换算

        // 判断是否为充电状态
        val isCharging = status in listOf("Charging", "Full")
        // 电流为负表示放电
        val absPower = if (current < 0) -power else power

        return MonitorData(
            power = absPower,
            voltage = voltage,
            current = if (current < 0) -current else current,
            temp = temp,
            level = level,
            status = status,
            limited = false,     // 由 Hook 层填充
            intervened = false,  // 由 Hook 层填充
            effectiveLevel = "120W",
            timestamp = System.currentTimeMillis()
        )
    }

    // ═══════════════ 状态文件 IPC ═══════════════

    private const val STATUS_PATH = "/data/local/tmp/hypercharge/status.json"

    /**
     * 将监控数据写入 IPC 文件，供 UI 进程读取。
     * 设置 world-readable 权限。
     */
    fun writeStatus(data: MonitorData) {
        try {
            val file = File(STATUS_PATH)
            file.parentFile?.mkdirs()
            file.writeText(gson.toJson(data))
            file.setReadable(true, false)
        } catch (_: Exception) { }
    }

    /**
     * 从 IPC 文件读取最近一次监控数据。
     * UI 进程通过定时轮询此方法获取实时数据。
     */
    fun readStatus(): MonitorData? {
        return try {
            val file = File(STATUS_PATH)
            if (file.exists()) {
                gson.fromJson(file.readText(), MonitorData::class.java)
            } else null
        } catch (_: Exception) { null }
    }
}