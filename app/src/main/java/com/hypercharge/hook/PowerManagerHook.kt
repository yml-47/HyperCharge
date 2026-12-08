package com.hypercharge.hook

import android.util.Log
import com.highcapable.yukihookapi.hook.factory.field
import com.highcapable.yukihookapi.hook.factory.method
import com.highcapable.yukihookapi.hook.type.java.BooleanType
import com.highcapable.yukihookapi.hook.type.java.IntType
import com.hypercharge.config.ChargeConfig
import com.hypercharge.config.PowerLevel
import com.hypercharge.monitor.MtkSysfsNodes
import java.io.File

/**
 * ─────────────────────────────────────────
 * PowerManagerService Hook
 * ─────────────────────────────────────────
 *
 * 目标类: com.android.server.power.PowerManagerService
 * 作用:
 *   1) 监听屏幕亮灭事件，屏幕亮时不降低充电功率
 *   2) 拦截 powerHint / setPowerSaveMode 等影响充电的策略
 *
 * HyperOS 在 PowerManagerService 中通过以下机制限制亮屏充电:
 *   - wakefulness 变化回调 → 通知 BatteryService 降低充电电流
 *   - thermal HAL 回调 → 根据屏幕状态调节充电功率
 *   - setPowerMode / powerHint → MTK perfservice 联动充电限制
 *
 * 关键方法:
 *   - updatePowerStateLocked(): 电源状态更新
 *   - updateWakefulnessLocked(int): 唤醒状态变化
 *   - setPowerMode(int, boolean): 性能模式设置
 */
object PowerManagerHook {

    /** PowerManagerService 完整类名 */
    private const val POWER_SERVICE = "com.android.server.power.PowerManagerService"

    // ══════════════════════════════════════════
    // 屏幕状态追踪
    // ══════════════════════════════════════════

    /**
     * Wakefulness 常量 (PowerManagerInternal)
     * 0 = ASLEEP, 1 = WAKEFULNESS_AWAKE, 2 = DREAMING, 3 = DOZING
     */
    @Volatile
    private var isScreenOn = false

    fun register() {
        Log.i("HyperCharge", "PowerManagerHook: 开始注册 Hook")

        hookUpdateWakefulness()
        hookUpdatePowerState()
        hookSetPowerMode()

        Log.i("HyperCharge", "PowerManagerHook: Hook 注册完成")
    }

    // ══════════════════════════════════════════
    // Hook 1: updateWakefulnessLocked — 屏幕唤醒状态
    // ══════════════════════════════════════════

    /**
     * Hook updateWakefulnessLocked(int dirty, int wakefulness)。
     * 检测到屏幕唤醒时立即恢复充电功率，防止降流。
     *
     * 通常系统在屏幕亮后会有一小段延时再通知 BatteryService 降流；
     * 我们在 wakefulness 变为 AWAKE 时主动写入一次充电电流，
     * 覆盖可能到来的降流。
     */
    private fun hookUpdateWakefulness() {
        POWER_SERVICE.hook {
            method {
                name = "updateWakefulnessLocked"
                param(IntType, IntType)
            }
        }.after {
            val config = ChargeConfig.load()
            if (!config.enabled) return@after

            // 参数获取(wakefulness 是第二个参数)
            val args = this.args
            if (args.size < 2) return@after
            val wakefulness = args[1] as? Int ?: return@after

            // WAKEFULNESS_AWAKE = 1
            val wasScreenOn = isScreenOn
            isScreenOn = (wakefulness == 1)

            if (isScreenOn && !wasScreenOn) {
                // 屏幕刚亮 → 立即写入充电电流，对抗系统降流
                Log.i("HyperCharge", "屏幕亮起，立即恢复充电功率")
                applyConfigToSysfs(config)
            } else if (!isScreenOn && wasScreenOn) {
                // 屏幕刚灭 → 记录状态
                Log.d("HyperCharge", "屏幕熄灭")
            }
        }
    }

    // ══════════════════════════════════════════
    // Hook 2: updatePowerStateLocked — 电源状态更新
    // ══════════════════════════════════════════

    /**
     * Hook updatePowerStateLocked()。
     * 在电源状态每次更新时检查充电电流是否被系统修改，
     * 若被修改则恢复。
     */
    private fun hookUpdatePowerState() {
        POWER_SERVICE.hook {
            method { name = "updatePowerStateLocked" }
        }.after {
            val config = ChargeConfig.load()
            if (!config.enabled || !isScreenOn) return@after

            // 亮屏状态下每次电源状态更新都检查并恢复
            applyConfigToSysfs(config)
        }
    }

    // ══════════════════════════════════════════
    // Hook 3: setPowerMode — 性能/省电模式
    // ══════════════════════════════════════════

    /**
     * Hook setPowerMode(int mode, boolean enabled)。
     * HyperOS 的省电模式会降低充电功率，此处拦截。
     *
     * mode 取值 (PowerManagerInternal):
     *   MODE_POWER_SAVE (可能 0 或其他)
     *   MODE_LOW_POWER = 1
     */
    private fun hookSetPowerMode() {
        POWER_SERVICE.hook {
            method {
                name = "setPowerMode"
                param(IntType, BooleanType)
            }
        }.after {
            val config = ChargeConfig.load()
            if (!config.enabled) return@after

            val args = this.args
            if (args.size < 2) return@after
            val mode = args[0] as? Int ?: return@after

            // MODE_LOW_POWER = 1，省电模式
            if (mode == 1) {
                Log.i("HyperCharge", "检测到省电模式变化，维持充电功率")
                applyConfigToSysfs(config)
            }
        }
    }

    // ══════════════════════════════════════════
    // 辅助方法: 写入 sysfs
    // ══════════════════════════════════════════

    private fun applyConfigToSysfs(config: ChargeConfig) {
        val level = PowerLevel.fromLabel(
            if (config.thermalThrottled) config.effectiveLevel
            else config.powerLevel
        )
        try {
            File(MtkSysfsNodes.CHARGE_CURRENT_MAX).writeText(level.chargeCurrentMax.toString())
            File(MtkSysfsNodes.INPUT_CURRENT_MAX).writeText(level.inputCurrentMax.toString())
            try { File(MtkSysfsNodes.CHARGE_CONTROL_LIMIT).writeText("0") } catch (_: Exception) { }
        } catch (e: Exception) {
            Log.d("HyperCharge", "PowerManagerHook sysfs 写入失败: ${e.message}")
        }
    }
}