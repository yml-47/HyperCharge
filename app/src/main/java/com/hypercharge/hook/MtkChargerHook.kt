package com.hypercharge.hook

import com.highcapable.yukihookapi.hook.log.YLog
import com.hypercharge.config.ChargeConfig
import com.hypercharge.config.PowerLevel
import com.hypercharge.monitor.MtkSysfsNodes
import java.io.File

/**
 * ─────────────────────────────────────────
 * MTK 充电IC直接控制 Hook
 * ─────────────────────────────────────────
 *
 * 天玑平台特有：部分充电策略由 MTK kernel 驱动直接管理，
 * Java 层 Hook 可能无法完全覆盖。此模块直接通过 sysfs + proc
 * 节点控制充电IC行为。
 *
 * 目标节点:
 *   /sys/kernel/charge_control/enable_direct_charge  — MTK 直充开关
 *   /sys/class/power_supply/battery/constant_charge_current_max
 *   /sys/class/power_supply/battery/input_current_max
 *   /sys/class/power_supply/battery/charge_control_limit
 *
 * 注意事项:
 *   1) 不修改 /proc/mtk_battery_cmd/current_cmd (电池命令接口)，
 *      该节点用于电池校准，修改可能导致电量显示异常。
 *   2) 不改写 /sys/class/power_supply/battery/input_suspend，
 *      暂停充电需谨慎。
 *   3) constant_charge_voltage_max 保持 PMIC 出厂值 (4450000µV)，
 *      不暴力拉高，防止过压损伤电池。
 */
object MtkChargerHook {

    /** PMIC 安全电压上限 (µV) — 单电芯 Li-Po 4.45V，不做修改 */
    private const val SAFE_VOLTAGE_MAX = 4_450_000

    fun register() {
        YLog.info("HyperCharge", "MtkChargerHook: MTK 平台充电控制已就绪")
        // MTK 平台主要通过 sysfs 直接控制，Java Hook 为辅
        // 核心控制逻辑已在 BatteryServiceHook.applyChargeCurrent() 中实现
        // 此处保留扩展点，用于后续适配更多 MTK 特性
        ensureSysfsWritable()
    }

    /**
     * 验证关键 sysfs 节点是否可写。
     * 若节点不存在或权限不足，记录警告但继续运行。
     */
    private fun ensureSysfsWritable() {
        val nodes = listOf(
            MtkSysfsNodes.CHARGE_CURRENT_MAX,
            MtkSysfsNodes.INPUT_CURRENT_MAX,
            MtkSysfsNodes.CHARGE_CONTROL_LIMIT
        )

        for (path in nodes) {
            val file = File(path)
            if (file.exists() && file.canWrite()) {
                YLog.info("HyperCharge", "sysfs 节点可写: $path")
            } else if (file.exists()) {
                YLog.warn("HyperCharge", "sysfs 节点存在但不可写: $path，需要在 system_server 上下文中运行")
            } else {
                YLog.warn("HyperCharge", "sysfs 节点不存在: $path，可能不兼容此设备")
            }
        }
    }

    /**
     * 强制写入充电电流到 sysfs（公开方法，供其他 Hook 调用）。
     */
    fun forceApply(level: PowerLevel) {
        try {
            File(MtkSysfsNodes.CHARGE_CURRENT_MAX).writeText(level.chargeCurrentMax.toString())
            File(MtkSysfsNodes.INPUT_CURRENT_MAX).writeText(level.inputCurrentMax.toString())
            File(MtkSysfsNodes.CHARGE_CONTROL_LIMIT).writeText("0")
        } catch (e: Exception) {
            YLog.error("HyperCharge", "MtkChargerHook 强制写入失败: ${e.message}")
        }
    }

    /**
     * 临时恢复系统默认充电控制（解除模块干预）。
     * 写入 0 到 CHARGE_CONTROL_LIMIT 表示清除限制。
     */
    fun restoreDefault() {
        try {
            File(MtkSysfsNodes.CHARGE_CONTROL_LIMIT).writeText("0")
            YLog.info("HyperCharge", "MtkChargerHook: 已恢复系统默认充电控制")
        } catch (e: Exception) {
            YLog.debug("HyperCharge", "恢复默认失败: ${e.message}")
        }
    }
}