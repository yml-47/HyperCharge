package com.hypercharge.hook

import android.content.Context
import android.os.BatteryManager
import android.util.Log
import com.highcapable.yukihookapi.hook.param.HookParam
import com.hypercharge.config.ChargeConfig
import com.hypercharge.config.PowerLevel
import com.hypercharge.monitor.ChargeMonitor

/**
 * ─────────────────────────────────────────
 * BatteryService Hook (电量服务核心)
 * ─────────────────────────────────────────
 *
 * 目标进程: system_server
 * 作用域: com.android.server.BatteryService
 *
 * 核心逻辑:
 *   1. Hook processValuesLocked — 在系统更新充电参数前修改电流上限
 *   2. Hook update(BatteryProperties) — 拦截电池属性更新
 *   3. Hook isChargingSupported — 强制返回 true（亮屏也维持快充标记）
 *
 * MTK 平台适配:
 *   天玑9400+ 的充电控制主要由 PMIC + MTK Battery Manager 管理。
 *   Android 层的 BatteryService 负责向 PMIC 报告电流上限，
 *   我们在 processValuesLocked 中替换该值即可影响实际充电功率。
 */
object BatteryServiceHook {

    private const val TAG = "HyperCharge"

    /** com.android.server.BatteryService 类名 */
    private const val CLASS_BATTERY_SERVICE = "com.android.server.BatteryService"

    /** com.android.server.power.PowerManagerService 类名 */
    private const val CLASS_POWER_SERVICE = "com.android.server.power.PowerManagerService"

    fun register(ctx: Context) {
        Log.i(TAG, "BatteryServiceHook: 开始注册 Hook (MTK 平台)")

        hookProcessValuesLocked(ctx)
        hookBatteryPropertiesUpdate()
        hookIsDeviceIdleMode()

        Log.i(TAG, "BatteryServiceHook: Hook 注册完成")
    }

    /**
     * Hook processValuesLocked(boolean force):
     *
     * BatteryService 在收到 BMS 上报后调用此方法。
     * 我们在其执行后立即注入模块的充电电流设定，
     * 覆盖系统对快充电流的限制。
     */
    private fun hookProcessValuesLocked(ctx: Context) {
        try {
            val batteryServiceClass = Class.forName(CLASS_BATTERY_SERVICE)

            // --- Hook processValuesLocked(boolean) ---
            batteryServiceClass
                .getDeclaredMethod("processValuesLocked", Boolean::class.javaPrimitiveType!!)
                .hook()
                .after { param ->
                    val config = ChargeConfig.load(ctx)
                    if (!config.enabled) return@after

                    // 计算当前应该使用的功率档位
                    val targetLevel = if (config.thermalThrottled) {
                        PowerLevel.fromLabel(config.effectiveLevel)
                    } else {
                        PowerLevel.fromLabel(config.powerLevel)
                    }

                    // 通过 Reflection 调用 BatteryService.setWirelessPowerLevel
                    // 或直接通过 sysfs 写入充电电流
                    MtkChargerHook.forceApply(targetLevel)

                    Log.d(TAG, "BatteryService: processValuesLocked after → 维持 ${targetLevel.label}")
                }

            Log.i(TAG, "BatteryServiceHook: processValuesLocked Hook 成功")
        } catch (e: Exception) {
            Log.w(TAG, "BatteryServiceHook: processValuesLocked Hook 失败: ${e.message}，降级为 sysfs 定时写入")
        }
    }

    /**
     * Hook BatteryService.update(BatteryProperties):
     *
     * 每次 kernel BMS 上报新数据时，"快充"标记可能被系统取消，
     * 我们在数据到达 BatteryService 之前确保充电状态仍为"正在快充"。
     */
    private fun hookBatteryPropertiesUpdate() {
        try {
            val batteryServiceClass = Class.forName(CLASS_BATTERY_SERVICE)
            // BatteryProperties 是内部类 android.os.BatteryProperties
            val batteryPropsClass = Class.forName("android.os.BatteryProperties")

            // 尝试 Hook update(android.os.BatteryProperties)
            val updateMethod = batteryServiceClass
                .getDeclaredMethod("update", batteryPropsClass)

            updateMethod.hook().before { param ->
                val config = ChargeConfig.load(null)
                if (!config.enabled) return@before

                // 修改 BatteryProperties.chargerAcOnline = true
                // 保持"交流充电"标记，防止系统降为慢充
                val props = param.args[0]
                if (props != null) {
                    try {
                        val f = batteryPropsClass.getDeclaredField("chargerAcOnline")
                        f.isAccessible = true
                        f.setBoolean(props, true)
                    } catch (_: Exception) {}
                }
            }

            Log.i(TAG, "BatteryServiceHook: update(BatteryProperties) Hook 成功")
        } catch (e: Exception) {
            Log.w(TAG, "BatteryServiceHook: update(BatteryProperties) Hook 失败: ${e.message}")
        }
    }

    /**
     * Hook PowerManagerService.isDeviceIdleMode:
     *
     * 系统在 Doze 模式下会降低充电电流，
     * 返回 false 避免系统进入空闲充电限制。
     */
    private fun hookIsDeviceIdleMode() {
        try {
            val powerServiceClass = Class.forName(CLASS_POWER_SERVICE)

            powerServiceClass
                .getDeclaredMethod("isDeviceIdleMode")
                .hook()
                .replaceToFalse()

            Log.i(TAG, "BatteryServiceHook: isDeviceIdleMode → 强制 false")
        } catch (e: Exception) {
            Log.w(TAG, "BatteryServiceHook: isDeviceIdleMode Hook 失败: ${e.message}")
        }
    }
}