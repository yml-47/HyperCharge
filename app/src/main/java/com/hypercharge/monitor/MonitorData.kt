package com.hypercharge.monitor

import com.google.gson.annotations.SerializedName

/**
 * 实时充电监控数据。
 * 由 Hook 端从 sysfs 采集 → 序列化为 JSON → UI 端读取并渲染。
 */
data class MonitorData(
    /** 当前电池功率 (W) = voltage × current / 1e6 */
    @SerializedName("power")
    val power: Float = 0f,

    /** 电池电压 (V)，从 battery/voltage_now / 1e6 换算 */
    @SerializedName("voltage")
    val voltage: Float = 0f,

    /** 充电电流 (mA)，从 battery/current_now / 1000 换算 */
    @SerializedName("current")
    val current: Float = 0f,

    /** 电池温度 (°C)，从 battery/temp / 10 换算 */
    @SerializedName("temp")
    val temp: Float = 0f,

    /** 电池电量百分比 (0~100) */
    @SerializedName("level")
    val level: Int = 0,

    /** 充电状态: Charging / Discharging / Full / Not charging */
    @SerializedName("status")
    val status: String = "Unknown",

    /** 是否处于限流状态（温控触发或亮屏降功率） */
    @SerializedName("limited")
    val limited: Boolean = false,

    /** 模块是否进行了干预操作 */
    @SerializedName("intervened")
    val intervened: Boolean = false,

    /** 当前生效档位 */
    @SerializedName("effective_level")
    val effectiveLevel: String = "120W",

    /** 时间戳 (ms) */
    @SerializedName("timestamp")
    val timestamp: Long = System.currentTimeMillis()
)