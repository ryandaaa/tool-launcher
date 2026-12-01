package com.launcher.app.data.backup

import com.launcher.app.data.local.CustomCommandEntity
import com.launcher.app.data.local.NotificationFilterRuleEntity
import com.launcher.app.data.local.VipAppEntity
import com.launcher.app.data.prefs.FontScalePreset
import com.launcher.app.data.prefs.LauncherUserPreferences
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

data class BackupData(
    val schemaVersion: Int = BackupManager.SCHEMA_VERSION,
    val vipApps: List<VipAppEntity>,
    val customCommands: List<CustomCommandEntity>,
    val notificationFilterRules: List<NotificationFilterRuleEntity>,
    val preferences: LauncherUserPreferences
)

object BackupManager {

    const val SCHEMA_VERSION = 1

    fun serialize(data: BackupData): String {
        val root = JSONObject()
        root.put("schemaVersion", data.schemaVersion)

        val vipArray = JSONArray()
        data.vipApps.sortedBy { it.sortOrder }.forEach { vip ->
            vipArray.put(
                JSONObject().apply {
                    put("packageName", vip.packageName)
                    put("activityName", vip.activityName)
                    put("sortOrder", vip.sortOrder)
                }
            )
        }
        root.put("vipApps", vipArray)

        val cmdArray = JSONArray()
        data.customCommands.forEach { cmd ->
            cmdArray.put(
                JSONObject().apply {
                    put("prefix", cmd.prefix)
                    put("label", cmd.label)
                    put("urlTemplate", cmd.urlTemplate)
                    put("isPinnedChip", cmd.isPinnedChip)
                }
            )
        }
        root.put("customCommands", cmdArray)

        val ruleArray = JSONArray()
        data.notificationFilterRules.forEach { rule ->
            ruleArray.put(
                JSONObject().apply {
                    put("packageName", rule.packageName ?: JSONObject.NULL)
                    put("keyword", rule.keyword ?: JSONObject.NULL)
                    put("autoDismiss", rule.autoDismiss)
                    put("isEnabled", rule.isEnabled)
                }
            )
        }
        root.put("notificationFilterRules", ruleArray)

        val prefsObj = JSONObject().apply {
            put("autoFocusTerminalKeyboard", data.preferences.autoFocusTerminalKeyboard)
            put("glassOpacity", data.preferences.glassOpacity.toDouble())
            put("showAppIconsOnHome", data.preferences.showAppIconsOnHome)
            put("fontScalePreset", data.preferences.fontScalePreset.name)
        }
        root.put("preferences", prefsObj)

        return root.toString(2)
    }

    fun deserialize(jsonString: String): Result<BackupData> {
        return try {
            if (jsonString.isBlank()) {
                return Result.failure(IllegalArgumentException("File backup kosong"))
            }
            val root = JSONObject(jsonString)
            if (!root.has("schemaVersion")) {
                return Result.failure(IllegalArgumentException("Field schemaVersion tidak ditemukan"))
            }
            val version = root.getInt("schemaVersion")
            if (version != SCHEMA_VERSION) {
                return Result.failure(IllegalArgumentException("Versi schema tidak didukung: $version"))
            }

            val vipApps = mutableListOf<VipAppEntity>()
            val vipArray = root.optJSONArray("vipApps") ?: JSONArray()
            for (i in 0 until vipArray.length()) {
                val obj = vipArray.getJSONObject(i)
                val pkg = obj.optString("packageName", "").trim()
                val act = obj.optString("activityName", "").trim()
                if (pkg.isNotEmpty() && act.isNotEmpty()) {
                    vipApps.add(
                        VipAppEntity(
                            packageName = pkg,
                            activityName = act,
                            sortOrder = obj.optInt("sortOrder", i)
                        )
                    )
                }
            }

            val customCommands = mutableListOf<CustomCommandEntity>()
            val cmdArray = root.optJSONArray("customCommands") ?: JSONArray()
            for (i in 0 until cmdArray.length()) {
                val obj = cmdArray.getJSONObject(i)
                val prefix = obj.optString("prefix", "").trim().lowercase()
                val label = obj.optString("label", "").trim()
                val urlTemplate = obj.optString("urlTemplate", "").trim()
                if (prefix.isNotEmpty() && !prefix.contains(' ') && label.isNotEmpty() && urlTemplate.contains("{query}")) {
                    customCommands.add(
                        CustomCommandEntity(
                            prefix = prefix,
                            label = label,
                            urlTemplate = urlTemplate,
                            isPinnedChip = obj.optBoolean("isPinnedChip", true)
                        )
                    )
                }
            }

            val rules = mutableListOf<NotificationFilterRuleEntity>()
            val ruleArray = root.optJSONArray("notificationFilterRules") ?: JSONArray()
            for (i in 0 until ruleArray.length()) {
                val obj = ruleArray.getJSONObject(i)
                val pkg = if (obj.isNull("packageName")) null else obj.optString("packageName", "").trim().takeIf { it.isNotEmpty() }
                val kw = if (obj.isNull("keyword")) null else obj.optString("keyword", "").trim().takeIf { it.isNotEmpty() }
                if (pkg != null || kw != null) {
                    rules.add(
                        NotificationFilterRuleEntity(
                            packageName = pkg,
                            keyword = kw,
                            autoDismiss = obj.optBoolean("autoDismiss", false),
                            isEnabled = obj.optBoolean("isEnabled", true)
                        )
                    )
                }
            }

            val prefsObj = root.optJSONObject("preferences") ?: JSONObject()
            val preferences = LauncherUserPreferences(
                autoFocusTerminalKeyboard = prefsObj.optBoolean("autoFocusTerminalKeyboard", true),
                glassOpacity = prefsObj.optDouble("glassOpacity", 0.62).toFloat().coerceIn(0.35f, 0.88f),
                showAppIconsOnHome = prefsObj.optBoolean("showAppIconsOnHome", true),
                fontScalePreset = FontScalePreset.fromName(prefsObj.optString("fontScalePreset", "COMFORTABLE"))
            )

            Result.success(
                BackupData(
                    schemaVersion = version,
                    vipApps = vipApps.take(8),
                    customCommands = customCommands,
                    notificationFilterRules = rules,
                    preferences = preferences
                )
            )
        } catch (e: JSONException) {
            Result.failure(IllegalArgumentException("Format JSON backup tidak valid: ${e.message}", e))
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
