package com.hypercharge

import android.util.Log
import com.highcapable.yukihookapi.annotation.xposed.YukiHookXposed82Entry
import com.highcapable.yukihookapi.hook.xposed.YukiHookXposedModule
import com.hypercharge.config.ChargeConfig
import com.hypercharge.hook.BatteryServiceHook
import com.hypercharge.hook.PowerManagerHook
import com.hypercharge.hook.ThermalEngineHook

/**
 * ─────────────────────────────────────────────────
 * HyperCharge — LSPosed 模块入口 (YukiHook 1.5.x)
 * ─────────────────────────────────────────────────
 *
 * 基于 YukiHookAPI 1.5.1，专为红米K80至尊（天玑9400+ / HyperOS）适配。
 *
 * ┌─ 作用域 ─────────────────────────────────────┐
 * │ android (system_server)                       │
 * │   ├─ com.android.server.BatteryService        │
 * │   ├─ com.android.server.power.PowerManager*   │
 * │   └─ com.android.server.thermal.*             │
 * │                                               │
 * │ 注: 仅 Hook 系统电池/电源/温控服务，           │
 * │     不触碰第三方应用。                         │
 * └───────────────────────────────────────────────┘
 *
 * ┌─ 核心功能 ───────────────────────────────────┐
 * │ 1. 解除亮屏充电降功率 → 拦截 BatteryService   │
 * │    的 processValuesLocked / update 方法        │
 * │ 2. 温度保护 → 超过阈值自动降一档(40~50°C)      │
 * │ 3. 手动功率档位 → 15W/30W/60W/90W/120W 可选   │
 * │ 4. 实时监控 → sysfs 采集 → IPC 文件 → UI 展示 │
 * │ 5. MTK PMIC 安全阈值 → 不暴力超限              │
 * └───────────────────────────────────────────────┘
 *
 * @author HyperCharge
 * @version 1.0.0
 * @target Redmi K80 Ultra (Dimensity 9400+ / HyperOS)
 */
@YukiHookXposed82Entry
object MainHook : YukiHookXposedModule {

    private const val TAG = "HyperCharge"
    private const val VERSION = "1.0.0"

    /**
     * 模块初始化阶段。
     * 在 Zygote 启动时调用，用于配置日志、调试模式等。
     * 不要在此处执行 Hook 操作。
     */
    override fun onInit() = configure {
        // 日志配置
        debugTag = "HyperCharge-Debug"
        // 正式发布关闭调试日志
        isDebug = false

        Log.i(TAG, "========================================")
        Log.i(TAG, "HyperCharge v$VERSION — 模块初始化")
        Log.i(TAG, "设备: 红米K80至尊 (天玑9400+)")
        Log.i(TAG, "系统: HyperOS (Android 14)")
        Log.i(TAG, "========================================")
    }

    /**
     * Hook 加载阶段。
     * 在目标进程 (system_server) 中注册所有 Hook。
     */
    override fun onHook() = encase {
        // ═══════════════════════════════════
        // 仅在 system_server 中生效
        // ═══════════════════════════════════
        loadSystem {
            Log.i(TAG, ">>> system_server 已加载，开始注册 Hook")

            // 加载配置
            val config = ChargeConfig.load()
            Log.i(TAG, "配置加载: powerLevel=${config.powerLevel}, " +
                "tempThreshold=${config.tempThreshold}°C")

            // ═══════════════════════════════════
            // 逐个注册 Hook 模块
            // ═══════════════════════════════════

            // 1. BatteryService — 充电策略拦截（核心）
            Log.i(TAG, "[1/3] 注册 BatteryServiceHook")
            BatteryServiceHook.register()

            // 2. PowerManagerService — 亮屏降功率拦截
            Log.i(TAG, "[2/3] 注册 PowerManagerHook")
            PowerManagerHook.register()

            // 3. ThermalEngine — 温控拦截
            Log.i(TAG, "[3/3] 注册 ThermalEngineHook")
            ThermalEngineHook.register()

            // MtkChargerHook 是工具类，由 BatteryServiceHook 内部调用，
            // 不需要单独注册。

            Log.i(TAG, "========================================")
            Log.i(TAG, "HyperCharge 全部 Hook 注册完成 ✅")
            Log.i(TAG, "========================================")
        }
    }
}