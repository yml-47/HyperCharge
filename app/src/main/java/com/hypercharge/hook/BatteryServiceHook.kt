package com.hypercharge.hook

import com.highcapable.yukihookapi.hook.factory.field
import com.highcapable.yukihookapi.hook.factory.method
import com.highcapable.yukihookapi.hook.log.YLog
import com.highcapable.yukihookapi.hook.type.android.BatteryPropertiesClass
import com.highcapable.yukihookapi.hook.type.java.IntType
import com.hypercharge.config.ChargeConfig
import com.hypercharge.config.PowerLevel
import com.hypercharge.monitor.ChargeMonitor
import com.hypercharge.monitor.MonitorData
import com.hypercharge.monitor.MtkSysfsNodes
import java.io.File

/**
 * ─────────────────────────────────────────
 * BatteryService Hook
 * ─────────────────────────────────────────
 *
 * 目标类: com.android.server.BatteryService
 * 作用:
 *   1) 拦截 processValuesLocked / update 方法，解除亮屏充电降功率限制
 *   2) 注入模块自定义的充电电流上限
 *   3) 实时采集电池数据并写入 IPC 文件
 *
 * HyperOS (Android 14) 上 BatteryService 的关键方法:
 *   - update(BatteryProperties): 电池属性更新入口，系统服务调用
 *   - processValuesLocked(boolean): 处理电池值，应用充电策略
 *   - updateBatteryWarningLevelLocked(): 低电量警告
 *
 * 亮屏降功率机制:
 *   HyperOS 在 processValuesLocked 中检测屏幕状态，
 *   若屏幕亮则通过 Health HAL 降低充电电流。
 *   本 Hook 拦截此行为，维持用户选定的充电功率。
 */
object BatteryServiceHook {

    /** BatteryService 完整类名 (Android 14 / HyperOS) */
    private const val BATTERY_SERVICE = "com.android.server.BatteryService"

    // ═══════════════ 监控线程 ═══════════════
    @Volatile
    private var monitorRunning = false
    private var monitorThread: Thread? = null

    /**
     * 注册 BatteryService 的所有 Hook。
     * 仅在 system_server 进程中执行。
     */
    fun register() {
        YLog.info("HyperCharge", "BatteryServiceHook: 开始注册 Hook (MTK 天玑平台)")

        hookProcessValuesLocked()
        hookUpdate()
        startMonitorThread()

        YLog.info("HyperCharge", "BatteryServiceHook: Hook 注册完成")
    }

    // ══════════════════════════════════════════
    // Hook 1: processValuesLocked — 拦截充电策略
    // ══════════════════════════════════════════

    /**
     * Hook processValuesLocked(boolean force)。
     * 在方法执行后修改 mBatteryProps 中的充电电流限制字段，
     * 将系统下发的受限电流替换为模块设定的值。
     *
     * 同时解除亮屏降功率: 系统会在屏幕亮时修改 chargingCurrent，
     * 我们在这里用模块设定的值覆盖回去。
     */
    private fun hookProcessValuesLocked() {
        BATTERY_SERVICE.hook {
            // Hook processValuesLocked(Z)V
            method {
                name = "processValuesLocked"
                param(IntType) // boolean 在字节码中为 int
            }.after {
                YLog.debug("HyperCharge", "processValuesLocked 被调用，应用充电策略覆盖")

                val config = ChargeConfig.load()
                if (!config.enabled) return@after

                // 读取当前电池温度用于温控判断
                val currentTemp = ChargeMonitor.readTemp()
                val powerLevel = PowerLevel.fromLabel(config.powerLevel)

                // ── 温控逻辑 ──
                var effectiveLevel = powerLevel
                var throttled = false

                if (currentTemp >= config.tempThreshold && powerLevel != PowerLevel.LEVEL_15W) {
                    // 温度超标 → 降一档
                    effectiveLevel = powerLevel.lowerOneStep()
                    throttled = true
                    YLog.warn("HyperCharge",
                        "温控: 温度 ${currentTemp}°C >= 阈值 ${config.tempThreshold}°C，" +
                        "功率 ${powerLevel.label} → ${effectiveLevel.label}"
                    )
                } else if (currentTemp <= config.tempThreshold - 2f &&
                           config.thermalThrottled && throttled) {
                    // 温度回落到阈值-2°C → 恢复选定档位
                    effectiveLevel = powerLevel
                    throttled = false
                    YLog.info("HyperCharge",
                        "温控恢复: 温度 ${currentTemp}°C <= ${config.tempThreshold - 2f}°C，" +
                        "恢复 ${powerLevel.label}"
                    )
                }

                // ── 写入 MTK sysfs 控制节点 ──
                applyChargeCurrent(effectiveLevel)

                // ── 更新配置中的生效档位 ──
                ChargeConfig.update {
                    it.effectiveLevel = effectiveLevel.label
                    it.thermalThrottled = throttled
                }

                // ── 拦截 BatteryService 内部对充电电流的限制 ──
                // 尝试修改 mBatteryProps 对象中的充电电流值
                try {
                    val batteryProps = instance.field { name = "mBatteryProps" }.any()
                    if (batteryProps != null) {
                        // BatteryProperties 的 chargerAcCurrentLimit / chargerUsbCurrentLimit
                        batteryProps.field { name = "chargerAcCurrentLimit" }
                            .set(effectiveLevel.inputCurrentMax / 1000) // 转换为 mA
                    }
                } catch (e: Exception) {
                    YLog.debug("HyperCharge", "修改 mBatteryProps 失败: ${e.message}")
                }

                // ── 收集并写入监控数据 ──
                val data = ChargeMonitor.collect()
                    .copy(
                        limited = throttled,
                        intervened = true,
                        effectiveLevel = effectiveLevel.label
                    )
                ChargeMonitor.writeStatus(data)
            }
        }
    }

    // ══════════════════════════════════════════
    // Hook 2: update — 电池属性更新入口
    // ══════════════════════════════════════════

    /**
     * Hook update(BatteryProperties props)。
     * 在系统更新电池属性时拦截，覆盖亮屏触发的降流逻辑。
     *
     * HyperOS 在 BatteryService.update 或内部调用链中会检测 DisplayState，
     * 亮屏时会将 chargerAcCurrentLimit 限制到 ~2000mA 左右。
     * 我们在 after 中覆盖此值。
     */
    private fun hookUpdate() {
        BATTERY_SERVICE.hook {
            method {
                name = "update"
                param(BatteryPropertiesClass)
            }.after {
                val config = ChargeConfig.load()
                if (!config.enabled) return@after

                val powerLevel = PowerLevel.fromLabel(
                    if (config.thermalThrottled) config.effectiveLevel
                    else config.powerLevel
                )

                // 覆盖亮屏降功率: 将充电电流上限恢复为模块设定值
                try {
                    val batteryProps = instance.field { name = "mBatteryProps" }.any()
                    batteryProps?.field { name = "chargerAcCurrentLimit" }
                        ?.set(powerLevel.inputCurrentMax / 1000) // mA

                    YLog.debug("HyperCharge",
                        "update: 覆盖充电电流限制 → ${powerLevel.inputCurrentMax / 1000}mA " +
                        "(档位: ${powerLevel.label})"
                    )
                } catch (e: Exception) {
                    YLog.debug("HyperCharge", "update 覆盖失败: ${e.message}")
                }
            }
        }
    }

    // ══════════════════════════════════════════
    // sysfs 写入: 实际电流控制
    // ══════════════════════════════════════════

    /**
     * 将充电电流限制写入 MTK sysfs 节点。
     * 这是最终生效的硬件级控制。
     *
     * @param level 目标功率档位
     */
    private fun applyChargeCurrent(level: PowerLevel) {
        try {
            // 写入 constant_charge_current_max (µA)
            File(MtkSysfsNodes.CHARGE_CURRENT_MAX).writeText(level.chargeCurrentMax.toString())
            // 写入 input_current_max (µA)
            File(MtkSysfsNodes.INPUT_CURRENT_MAX).writeText(level.inputCurrentMax.toString())
            // 解除 HyperOS 的 charge_control_limit
            try {
                File(MtkSysfsNodes.CHARGE_CONTROL_LIMIT).writeText("0")
            } catch (_: Exception) { }

            YLog.debug("HyperCharge",
                "sysfs: constant_charge_current_max=${level.chargeCurrentMax}, " +
                "input_current_max=${level.inputCurrentMax} (${level.label})"
            )
        } catch (e: Exception) {
            YLog.error("HyperCharge", "sysfs 写入失败: ${e.message}")
        }
    }

    // ══════════════════════════════════════════
    // 后台监控线程
    // ══════════════════════════════════════════

    /**
     * 启动后台监控线程，每 ~1s 采集一次电池数据并写入 IPC 文件。
     * 此线程在 system_server 进程中运行，可直接读取 sysfs 无需 root。
     */
    private fun startMonitorThread() {
        if (monitorRunning) return
        monitorRunning = true
        monitorThread = Thread({
            YLog.info("HyperCharge", "监控线程启动")
            while (monitorRunning) {
                try {
                    val config = ChargeConfig.load()
                    val data = ChargeMonitor.collect().copy(
                        effectiveLevel = config.effectiveLevel,
                        limited = config.thermalThrottled,
                        intervened = config.enabled
                    )
                    ChargeMonitor.writeStatus(data)
                    Thread.sleep(1000)
                } catch (e: InterruptedException) {
                    break
                } catch (e: Exception) {
                    YLog.debug("HyperCharge", "监控采集异常: ${e.message}")
                    Thread.sleep(2000)
                }
            }
            YLog.info("HyperCharge", "监控线程退出")
        }, "HyperCharge-Monitor").apply {
            isDaemon = true
            start()
        }
    }

    /** 停止监控线程 */
    fun stopMonitor() {
        monitorRunning = false
        monitorThread?.interrupt()
    }
}