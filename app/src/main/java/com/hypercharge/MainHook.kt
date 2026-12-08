package com.hypercharge

import android.annotation.SuppressLint
import com.highcapable.yukihookapi.YukiHookAPI
import com.highcapable.yukihookapi.hook.factory.configs
import com.highcapable.yukihookapi.hook.factory.encase
import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.xposed.event.HookFrameworkEvents
import com.highcapable.yukihookapi.hook.xposed.prefs.data.PrefsData
import com.hypercharge.config.ChargeConfig
import com.hypercharge.hook.BatteryServiceHook
import com.hypercharge.hook.MtkChargerHook
import com.hypercharge.hook.PowerManagerHook
import com.hypercharge.hook.ThermalEngineHook
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.IXposedHookZygoteInit
import de.robv.android.xposed.callbacks.XC_LoadPackage

/**
 * ─────────────────────────────────────────────────
 * HyperCharge — LSPosed 模块入口
 * ─────────────────────────────────────────────────
 *
 * 基于 YukiHookAPI 框架，专为红米K80至尊（天玑9400+ / HyperOS）适配。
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
@SuppressLint("StaticFieldLeak")
object MainHook : IXposedHookLoadPackage, IXposedHookZygoteInit {

    // ── 日志 TAG ──
    private const val TAG = "HyperCharge"

    // ── 目标进程 ──
    private const val SYSTEM_SERVER = "android"

    // ── 模块版本 ──
    private const val VERSION = "1.0.0"

    /**
     * Zygote 初始化阶段回调。
     * 在系统启动早期触发，可用于注册全局资源和日志。
     */
    override fun initZygote(startupParam: IXposedHookZygoteInit.StartupParam?) {
        YLog.info(TAG, "========================================")
        YLog.info(TAG, "HyperCharge v$VERSION — Zygote 初始化")
        YLog.info(TAG, "设备: 红米K80至尊 (天玑9400+)")
        YLog.info(TAG, "系统: HyperOS (Android 14)")
        YLog.info(TAG, "========================================")
    }

    /**
     * 包加载阶段回调。
     * 仅在目标进程 (android / system_server) 中注册 Hook。
     */
    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam?) {
        if (lpparam == null) return

        // ── 仅处理 system_server ──
        if (lpparam.packageName != SYSTEM_SERVER) return

        YLog.info(TAG, ">>> system_server 已加载，开始注册 Hook")

        // ═══════════════════════════════════
        // YukiHookAPI 配置入口
        // ═══════════════════════════════════
        YukiHookAPI.configs {
            // 启用调试日志（正式版可关闭）
            isDebug = false

            // 日志 TAG
            debugTag { "HyperCharge-Debug" }

            // 使用 encase 注册 Hook 逻辑
            encase {
                // 加载配置（首次运行写入默认值）
                loadAppHelper()
                val config = ChargeConfig.load()
                YLog.info(TAG, "配置加载: powerLevel=${config.powerLevel}, " +
                    "tempThreshold=${config.tempThreshold}°C")

                // ═══════════════════════════════════
                // 逐个注册 Hook 模块
                // ═══════════════════════════════════

                // 1. BatteryService — 充电策略拦截（核心）
                YLog.info(TAG, "[1/4] 注册 BatteryServiceHook")
                BatteryServiceHook.register()

                // 2. PowerManagerService — 亮屏降功率拦截
                YLog.info(TAG, "[2/4] 注册 PowerManagerHook")
                PowerManagerHook.register()

                // 3. MTK Charger — sysfs 直接控制
                YLog.info(TAG, "[3/4] 注册 MtkChargerHook")
                MtkChargerHook.register()

                // 4. ThermalEngine — 温控拦截
                YLog.info(TAG, "[4/4] 注册 ThermalEngineHook")
                ThermalEngineHook.register()

                YLog.info(TAG, "========================================")
                YLog.info(TAG, "HyperCharge 全部 Hook 注册完成 ✅")
                YLog.info(TAG, "========================================")
            }
        }

        // ═══════════════════════════════════
        // 框架事件监听
        // ═══════════════════════════════════
        HookFrameworkEvents.configs {
            // 模块被 LSPosed 激活时打印信息
            onModuleActivate {
                YLog.info(TAG, "HyperCharge 模块已激活 (v$VERSION)")
                YLog.info(TAG, "作用域: android (system_server)")
            }
        }
    }

    /**
     * 加载模块辅助资源。
     * 创建默认配置文件等初始化工作。
     */
    private fun loadAppHelper() {
        try {
            // 确保配置目录存在
            val config = ChargeConfig.load()
            YLog.debug(TAG, "配置初始化完成: $config")
        } catch (e: Exception) {
            YLog.error(TAG, "配置加载异常: ${e.message}")
        }
    }
}