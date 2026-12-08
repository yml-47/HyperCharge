package com.hypercharge.hook

import android.util.Log
import com.hypercharge.config.PowerLevel

/**
 * ─────────────────────────────────────────
 * MTK Charger Hook (联发科充电器直控)
 * ─────────────────────────────────────────
 *
 * 功能: 通过 sysfs / kernel 节点直接控制充电电流/功率
 *
 * MTK 平台充电控制路径:
 *   天玑9400+ 的 PMIC 充电控制通过以下 sysfs 节点:
 *   /sys/class/power_supply/battery/constant_charge_current
 *     → 恒流充电电流 (μA 或 mA)
 *   /sys/class/power_supply/battery/input_current_limit
 *     → 输入电流限制
 *   /sys/class/power_supply/battery/constant_charge_voltage
 *     → 恒压充电电压
 *   /sys/class/power_supply/battery/charging_enabled
 *     → 充电开关
 *   /sys/class/power_supply/battery/batt_tune_*  (MTK 扩展)
 *     → MTK 调谐参数
 *   /sys/devices/platform/mtk_charger/
 *     → MTK 充电器驱动专用节点
 *
 * 安全说明:
 *   - 电流上限遵循 MTK PMIC 硬件安全阈值
 *   - 不绕过 kernel 层的硬件保护
 *   - 不修改电池保护板 (BMS) 的过流保护
 */
object MtkChargerHook {

    private const val TAG = "HyperCharge"

    // ── MTK 平台 sysfs 充电节点 ──

    /** 恒流充电电流 (mA) */
    private const val NODE_CHARGE_CURRENT =
        "/sys/class/power_supply/battery/constant_charge_current"

    /** 输入电流限制 (mA / μA) */
    private const val NODE_INPUT_CURRENT =
        "/sys/class/power_supply/battery/input_current_limit"

    /** 充电使能 */
    private const val NODE_CHARGING_ENABLED =
        "/sys/class/power_supply/battery/charging_enabled"

    /** MTK 充电状态信息 */
    private const val NODE_MTK_CHARGER_STATUS =
        "/sys/class/power_supply/battery/status"

    /**
     * 通过 sysfs 强制写入充电电流值。
     *
     * @param level 目标功率档位
     */
    fun forceApply(level: PowerLevel) {
        val currentMa = level.currentMa
        val success = writeSysfs(NODE_CHARGE_CURRENT, currentMa.toString())

        if (success) {
            Log.i(TAG, "MtkCharger: sysfs 写入成功 → ${level.label} (${currentMa}mA)")
        } else {
            Log.w(TAG, "MtkCharger: sysfs 写入失败 (权限不足或节点不存在)")
            // 尝试备用路径
            tryBackupWrite(level)
        }
    }

    /**
     * 禁用充电（应急）
     */
    fun disableCharging() {
        writeSysfs(NODE_CHARGING_ENABLED, "0")
        Log.w(TAG, "MtkCharger: 充电已禁用")
    }

    /**
     * 启用充电
     */
    fun enableCharging() {
        writeSysfs(NODE_CHARGING_ENABLED, "1")
        Log.i(TAG, "MtkCharger: 充电已启用")
    }

    /**
     * 尝试写入备用 MTK 节点。
     * 某些红米 K80 至尊固件的节点路径不同。
     */
    private fun tryBackupWrite(level: PowerLevel) {
        val altNodes = arrayOf(
            "/sys/class/power_supply/battery/input_current_limit",
            "/sys/devices/platform/mtk_charger/charge_current",
            "/sys/class/power_supply/battery/batt_tune_charging_current"
        )
        for (node in altNodes) {
            if (writeSysfs(node, level.currentMa.toString())) {
                Log.i(TAG, "MtkCharger: 备用节点写入成功 → $node")
                return
            }
        }

        // 最后尝试写入电压节点
        writeSysfs(
            "/sys/class/power_supply/battery/constant_charge_voltage",
            level.voltageMv.toString()
        )
    }

    /**
     * 向 sysfs 写入值。
     *
     * @param path sysfs 节点路径
     * @param value 要写入的字符串值
     * @return true 如果写入成功
     */
    private fun writeSysfs(path: String, value: String): Boolean {
        return try {
            val writer = java.io.FileWriter(path)
            writer.write(value)
            writer.flush()
            writer.close()
            true
        } catch (e: Exception) {
            false
        }
    }
}