package com.hypercharge.hook

import android.util.Log
import com.hypercharge.config.ChargeConfig
import com.hypercharge.config.PowerLevel
import com.hypercharge.monitor.ChargeMonitor

/**
 * ─────────────────────────────────────────
 * ThermalEngine Hook (MTK 温控引擎)
 * ─────────────────────────────────────────
 *
 * 目标: vendor.mediatek.hardware.thermal 或 com.android.server.thermal
 * 作用: 拦截充电相关的温控降流，防止系统在模块已管理温度的情况下二次降流。
 *
 * MTK 平台的温控机制:
 *   1) Linux Thermal Framework (/sys/class/thermal/)
 *   2) MTK Thermal Manager (kernel 层温控策略)
 *   3) Android Thermal HAL 2.0 → ThermalManagerService
 *
 * 天玑9400+ 的温控比较激进，CPU/GPU 发热会连带降低充电功率。
 * 此 Hook 的目的是: 温度由模块自行管理（通过温度保护上限+降档逻辑），
 * 阻止系统 Thermal HAL 在此之上额外降流。
 *
 * 【重要】不关闭 MTK 温控总开关，仅解除对充电电流的连带限制。
 * SoC 和电池的过温保护仍由硬件 PMIC 保障。
 */
object ThermalEngineHook {

    private const val TAG = "HyperCharge"

    /** ThermalManagerService 类名 */
    private const val CLASS_THERMAL_SERVICE = "com.android.server.thermal.ThermalManagerService"

    /** MTK Thermal HAL 服务 (Java 侧) */
    private const val CLASS_MTK_THERMAL = "vendor.mediatek.hardware.thermal.V2_0.IThermal"

    fun register() {
        Log.i(TAG, "ThermalEngineHook: 开始注册 Hook (MTK 平台)")

        hookThermalThrottling()
        hookMtkThermalHal()

        Log.i(TAG, "ThermalEngineHook: Hook 注册完成")
    }

    /**
     * Hook ThermalManagerService 中对充电电流的温控限制。
     */
    private fun hookThermalThrottling() {
        try {
            val thermalServiceClass = Class.forName(CLASS_THERMAL_SERVICE)

            // Hook notifyThrottling — 温控通知入口
            thermalServiceClass
                .getDeclaredMethod("notifyThrottling",
                    Class.forName("android.os.Temperature"),
                    Int::class.javaPrimitiveType!!
                )
                .hook()
                .before { param ->
                    val config = ChargeConfig.load(null)
                    if (!config.enabled) return@before

                    // 在系统温控通知到达 BatteryService 之前，
                    // 抢先应用模块的充电电流设定
                    val level = PowerLevel.fromLabel(
                        if (config.thermalThrottled) config.effectiveLevel
                        else config.powerLevel
                    )
                    MtkChargerHook.forceApply(level)
                    Log.d(TAG, "ThermalEngine: 温控通知拦截，维持 ${level.label}")
                }

            Log.i(TAG, "ThermalEngineHook: notifyThrottling Hook 成功")
        } catch (e: Exception) {
            Log.w(TAG, "ThermalManagerService Hook 失败: ${e.message}，继续使用 sysfs 直控")
        }
    }

    /**
     * Hook MTK 定制的 Thermal HAL。
     * 天玑平台在 HAL 层有充电电流限制逻辑，此处尝试拦截。
     */
    private fun hookMtkThermalHal() {
        try {
            val mtkThermalClass = Class.forName(CLASS_MTK_THERMAL)

            mtkThermalClass
                .getDeclaredMethod("getTemperatures")
                .hook()
                .after {
                    val config = ChargeConfig.load(null)
                    if (!config.enabled) return@after

                    val currentTemp = ChargeMonitor.readTemp()
                    if (currentTemp > 0f && currentTemp < config.tempThreshold) {
                        val level = PowerLevel.fromLabel(config.powerLevel)
                        MtkChargerHook.forceApply(level)
                    }
                }

            Log.i(TAG, "ThermalEngineHook: MTK Thermal HAL Hook 成功")
        } catch (e: Exception) {
            Log.d(TAG, "MTK Thermal HAL Hook 不可用 (HAL native 实现): ${e.message}")
        }
    }
}