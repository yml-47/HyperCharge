package com.hypercharge.monitor

/**
 * ─────────────────────────────────────────────
 * MTK 天玑平台电池 sysfs 节点常量
 * ─────────────────────────────────────────────
 *
 * 【重要说明】不要照搬骁龙机型的 sysfs 路径！
 *
 * 骁龙平台典型路径:
 *   /sys/class/power_supply/battery/constant_charge_current
 *   /sys/class/power_supply/battery/fast_charge_current
 *   /sys/class/power_supply/battery/battery_charging_enabled
 *
 * 联发科天玑 9400+ (MT6991) 平台路径:
 *   /sys/class/power_supply/battery/constant_charge_current_max  (充电电流上限)
 *   /sys/class/power_supply/battery/input_current_max             (输入电流上限)
 *   /sys/class/power_supply/battery/charge_control_limit          (HyperOS充电策略)
 *   /sys/devices/platform/charger/charge_power_info               (充电器信息)
 *   /sys/kernel/charge_control/enable_direct_charge               (MTK直充开关)
 *
 * 此外天玑平台还有特有的 PMIC 节点:
 *   /sys/class/power_supply/battery/fg_current  (fuel gauge 电流)
 *   /proc/mtk_battery_cmd/current_cmd           (MTK电池命令接口)
 */
object MtkSysfsNodes {
    // ═══════════════ 读取节点 ═══════════════
    /** 电池电压 (µV) → 除以 1e6 得 V */
    const val VOLTAGE_NOW = "/sys/class/power_supply/battery/voltage_now"
    /** 电池电流 (µA) → 除以 1000 得 mA */
    const val CURRENT_NOW = "/sys/class/power_supply/battery/current_now"
    /** 电池温度 (0.1°C) → 除以 10 得 °C */
    const val TEMP = "/sys/class/power_supply/battery/temp"
    /** 电池电量 (%) */
    const val CAPACITY = "/sys/class/power_supply/battery/capacity"
    /** 充电状态 (Charging/Discharging/Full/Not charging) */
    const val STATUS = "/sys/class/power_supply/battery/status"
    /** 充电类型 (USB/DCP/CDP/HVDCP/PD/Unknown) */
    const val CHARGE_TYPE = "/sys/class/power_supply/battery/charge_type"
    /** 电池健康状态 */
    const val HEALTH = "/sys/class/power_supply/battery/health"

    // ═══════════════ 控制节点 ═══════════════
    /** MTK 充电电流上限 (µA) — 核心控制节点 */
    const val CHARGE_CURRENT_MAX = "/sys/class/power_supply/battery/constant_charge_current_max"
    /** USB 输入电流上限 (µA) */
    const val INPUT_CURRENT_MAX = "/sys/class/power_supply/battery/input_current_max"
    /** 充电电压上限 (µV) */
    const val CHARGE_VOLTAGE_MAX = "/sys/class/power_supply/battery/constant_charge_voltage_max"
    /** HyperOS 充电策略限制 (0=无限制, >0=限制) */
    const val CHARGE_CONTROL_LIMIT = "/sys/class/power_supply/battery/charge_control_limit"
    /** 充电暂停控制 (0=正常, 1=暂停) */
    const val INPUT_SUSPEND = "/sys/class/power_supply/battery/input_suspend"

    // ═══════════════ MTK 特有节点 ═══════════════
    /** MTK 直充模式开关 (0=关闭, 1=开启) */
    const val MTK_DIRECT_CHARGE = "/sys/kernel/charge_control/enable_direct_charge"
    /** 充电器功率信息 (只读，格式: V:xxx I:xxx P:xxx) */
    const val CHARGER_POWER_INFO = "/sys/devices/platform/charger/charge_power_info"
    /** MTK 电池温度2（部分双电芯/多温度传感器） */
    const val TEMP2 = "/sys/class/power_supply/battery/temp_input"
    /** 充电IC温度 */
    const val CHARGER_TEMP = "/sys/class/power_supply/battery/charger_temp"

    /** 毫瓦时累积 */
    const val CHARGE_COUNTER = "/sys/class/power_supply/battery/charge_counter"
}