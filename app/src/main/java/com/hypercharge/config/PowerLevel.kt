package com.hypercharge.config

/**
 * 充电功率档位枚举。
 * 每个档位映射到 MTK PMIC 的 constant_charge_current_max (µA) 和 input_current_max (µA)。
 *
 * 数据基于红米K80至尊（天玑9400+）的硬件特性，遵循 MTK PMIC 安全阈值，不超出硬件上限。
 *
 * ─ 电流数值说明 ─
 * - constant_charge_current_max: 充电IC对电池的输出电流上限 (µA)
 * - input_current_max: 从USB/充电器抽取的输入电流上限 (µA)
 * - 天玑9400+ 平台 PMIC (MT6363/MT6373) 最大充电电流约 6A~6.5A
 *
 * ─ 功率计算 ─
 * 实际功率 = 电池电压 × 充电电流（双电芯时电压×2）
 * 这里电流值预留合理余量，不暴力拉满。
 */
enum class PowerLevel(
    val label: String,           // UI 显示名称
    val chargeCurrentMax: Int,  // constant_charge_current_max (µA)
    val inputCurrentMax: Int    // input_current_max (µA)
) {
    /** 15W 普通充电 (~5V/3A) */
    LEVEL_15W("15W", 3_000_000, 1_800_000),

    /** 30W 快充 (~9V/3.3A 或 5V/6A) */
    LEVEL_30W("30W", 4_000_000, 3_000_000),

    /** 60W 快充 (~20V/3A 双电芯) */
    LEVEL_60W("60W", 5_000_000, 4_000_000),

    /** 90W 快充 (~20V/4.5A 双电芯) */
    LEVEL_90W("90W", 5_500_000, 5_000_000),

    /** 120W 极速快充 (~20V/6A 双电芯，K80至尊满血档) */
    LEVEL_120W("120W", 6_000_000, 6_000_000);

    /** 电流值 (mA)，用于 sysfs 写入（某些节点以 mA 为单位） */
    val currentMa: Int get() = chargeCurrentMax / 1000

    /** 估算电压值 (mV)，用于 sysfs 恒压节点 */
    val voltageMv: Int get() = when (this) {
        LEVEL_15W -> 5_000
        LEVEL_30W -> 9_000
        LEVEL_60W -> 20_000
        LEVEL_90W -> 20_000
        LEVEL_120W -> 20_000
    }

    companion object {
        fun fromLabel(label: String): PowerLevel =
            entries.firstOrNull { it.label == label } ?: LEVEL_120W

        /** 获取降低一档后的功率 */
        fun PowerLevel.lowerOneStep(): PowerLevel {
            val idx = entries.indexOf(this)
            return if (idx > 0) entries[idx - 1] else this
        }

        /** 获取提高一档后的功率 */
        fun PowerLevel.raiseOneStep(): PowerLevel {
            val idx = entries.indexOf(this)
            return if (idx < entries.size - 1) entries[idx + 1] else this
        }
    }
}