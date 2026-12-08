package com.hypercharge.config

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import java.io.File

/**
 * 充电模块运行配置。
 * 通过 JSON 文件在 Hook 进程（system_server）和 UI 进程之间共享。
 *
 * IPC 路径: /data/local/tmp/hypercharge/config.json
 * - system_server (UID 1000) 可读写 /data/local/tmp
 * - UI 进程通过 world-readable 权限读取
 */
data class ChargeConfig(
    /** 用户选定的充电功率档位 */
    @SerializedName("power_level")
    var powerLevel: String = "120W",

    /** 温度保护上限 (°C)，范围 40~50 */
    @SerializedName("temp_threshold")
    var tempThreshold: Float = 48.0f,

    /** 当前实际生效的功率档位（可能因温控被自动降低） */
    @SerializedName("effective_level")
    var effectiveLevel: String = "120W",

    /** 是否处于温控降档状态 */
    @SerializedName("thermal_throttled")
    var thermalThrottled: Boolean = false,

    /** 模块总开关 */
    @SerializedName("enabled")
    var enabled: Boolean = true
) {
    companion object {
        private const val CONFIG_PATH = "/data/local/tmp/hypercharge/config.json"
        private val gson = Gson()

        /** 从文件加载配置，不存在则返回默认 */
        fun load(): ChargeConfig {
            return try {
                val file = File(CONFIG_PATH)
                if (file.exists()) {
                    gson.fromJson(file.readText(), ChargeConfig::class.java)
                } else {
                    ChargeConfig().also { it.save() }
                }
            } catch (e: Exception) {
                ChargeConfig()
            }
        }

        /** 线程安全的加载+修改+保存 */
        @Synchronized
        fun update(modifier: (ChargeConfig) -> Unit): ChargeConfig {
            val config = load()
            modifier(config)
            config.save()
            return config
        }
    }

    /** 保存到文件，设置 world-readable 权限供 UI 读取 */
    fun save() {
        try {
            val file = File(CONFIG_PATH)
            file.parentFile?.mkdirs()
            file.writeText(gson.toJson(this))
            // 设置权限：system_server 可读写，其他可读
            file.setReadable(true, false)
            file.setWritable(true, true)
        } catch (e: Exception) {
            // 静默失败，不影响 Hook 核心逻辑
        }
    }
}