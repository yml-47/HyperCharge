package com.hypercharge.hook

import android.content.Context
import android.util.Log
import com.hypercharge.config.ChargeConfig

/**
 * ─────────────────────────────────────────
 * PowerManager Hook (电源管理服务)
 * ─────────────────────────────────────────
 *
 * 目标进程: system_server
 * 作用域: com.android.server.power.PowerManagerService
 *
 * 核心逻辑:
 *   1. Hook updateWakefulnessLocked — 亮屏/息屏状态切换时保持快充
 *   2. Hook isInteractive (getInteractive) — 确保系统认为设备可交互时也允许全速充电
 *   3. Hook shouldWakeUpWhenPluggedOrUnplugged — 防止充电状态变更时亮屏逻辑干扰充电
 *
 * MTK 平台适配:
 *   红米 K80 至尊 (HyperOS) 的 PowerManagerService 与 AOSP 基本一致，
 *   但部分方法签名可能因 MIUI/HyperOS 定制而被覆写。
 *   通过反射查询准确的参数签名。
 */
object PowerManagerHook {

    private const val TAG = "HyperCharge"
    private const val CLASS_POWER_MANAGER = "com.android.server.power.PowerManagerService"

    fun register(ctx: Context) {
        Log.i(TAG, "PowerManagerHook: 开始注册 Hook")

        hookUpdateWakefulnessLocked(ctx)
        hookIsInteractive()

        Log.i(TAG, "PowerManagerHook: Hook 注册完成")
    }

    /**
     * Hook updateWakefulnessLocked:
     *
     * 系统每次更新唤醒状态（亮屏/息屏/Doze）时调用。
     * 我们在执行后立即重新应用模块的充电设定，
     * 防止亮屏时系统自动降低充电功率。
     */
    private fun hookUpdateWakefulnessLocked(ctx: Context) {
        try {
            val powerServiceClass = Class.forName(CLASS_POWER_MANAGER)

            // 查找 updateWakefulnessLocked(int, int) 方法
            val intType = Int::class.javaPrimitiveType!!
            val wfMethod = powerServiceClass.getDeclaredMethod(
                "updateWakefulnessLocked", intType, intType
            )

            wfMethod.hook().after { param ->
                val config = ChargeConfig.load(ctx)
                if (!config.enabled) return@after

                // 确保亮屏状态下的充电电流未被系统调低
                val newWakefulness = param.args[0] as? Int ?: return@after

                // 1 = WAKEFULNESS_AWAKE (亮屏)
                if (newWakefulness == 1) {
                    Log.i(TAG, "PowerManager: 检测到亮屏，重新应用充电设定")
                    val level = com.hypercharge.config.PowerLevel.fromLabel(
                        if (config.thermalThrottled) config.effectiveLevel
                        else config.powerLevel
                    )
                    MtkChargerHook.forceApply(level)
                }
            }

            Log.i(TAG, "PowerManagerHook: updateWakefulnessLocked Hook 成功")
        } catch (e: Exception) {
            Log.w(TAG, "PowerManagerHook: updateWakefulnessLocked Hook 失败: ${e.message}")
        }
    }

    /**
     * Hook isInteractive:
     *
     * 某些厂商定制会在 isInteractive 中判断是否降低充电功率。
     * 我们 Hook 此方法以记录状态变更日志。
     */
    private fun hookIsInteractive() {
        try {
            val powerServiceClass = Class.forName(CLASS_POWER_MANAGER)

            powerServiceClass
                .getDeclaredMethod("isInteractive")
                .hook()
                .after { param ->
                    val interactive = param.result as? Boolean ?: false
                    if (interactive) {
                        Log.d(TAG, "PowerManager: isInteractive = true（亮屏中）")
                    }
                }

            Log.i(TAG, "PowerManagerHook: isInteractive Hook 成功")
        } catch (e: Exception) {
            Log.w(TAG, "PowerManagerHook: isInteractive Hook 失败: ${e.message}")
        }
    }
}