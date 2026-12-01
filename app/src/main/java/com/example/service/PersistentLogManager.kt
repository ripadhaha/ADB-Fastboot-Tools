package com.example.service

import android.content.Context
import android.util.Log
import com.example.model.PersistentTerminalLogRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Manages persistent storage of terminal command executions to a local JSON file.
 * Allows exporting and revisiting previous root or ADB execution sessions.
 */
class PersistentLogManager(private val context: Context) {

  companion object {
    private const val TAG = "PersistentLogManager"
    private const val FILE_NAME = "root_terminal_history.json"
    private const val MAX_SAVED_RECORDS = 500
  }

  private val logFile: File
    get() = File(context.filesDir, FILE_NAME)

  private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault())

  suspend fun appendRecord(
    command: String,
    output: String,
    status: String = "SUCCESS",
    executionMode: String = "ROOT"
  ): PersistentTerminalLogRecord = withContext(Dispatchers.IO) {
    val record = PersistentTerminalLogRecord(
      id = java.util.UUID.randomUUID().toString(),
      timestampEpoch = System.currentTimeMillis(),
      timestampFormatted = dateFormat.format(Date()),
      command = command.trim(),
      output = output.trim(),
      status = status,
      executionMode = executionMode
    )

    try {
      val existing = loadRecordsInternal().toMutableList()
      existing.add(0, record) // Newest first
      val trimmed = if (existing.size > MAX_SAVED_RECORDS) existing.take(MAX_SAVED_RECORDS) else existing
      writeRecordsInternal(trimmed)
    } catch (e: Exception) {
      Log.e(TAG, "Failed to append persistent log: ${e.message}", e)
    }

    record
  }

  suspend fun getAllRecords(): List<PersistentTerminalLogRecord> = withContext(Dispatchers.IO) {
    try {
      loadRecordsInternal()
    } catch (e: Exception) {
      Log.e(TAG, "Failed to read persistent logs: ${e.message}", e)
      emptyList()
    }
  }

  suspend fun clearAllRecords(): Boolean = withContext(Dispatchers.IO) {
    try {
      if (logFile.exists()) {
        logFile.delete()
      }
      true
    } catch (e: Exception) {
      Log.e(TAG, "Failed to clear logs: ${e.message}", e)
      false
    }
  }

  suspend fun exportJsonString(): String = withContext(Dispatchers.IO) {
    try {
      if (logFile.exists()) {
        logFile.readText()
      } else {
        "[]"
      }
    } catch (e: Exception) {
      "[]"
    }
  }

  fun getFileSizeFormatted(): String {
    return try {
      if (logFile.exists()) {
        val bytes = logFile.length()
        when {
          bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
          bytes >= 1024 -> String.format(Locale.US, "%.1f KB", bytes / 1024.0)
          else -> "$bytes B"
        }
      } else {
        "0 B"
      }
    } catch (_: Exception) {
      "0 B"
    }
  }

  private fun loadRecordsInternal(): List<PersistentTerminalLogRecord> {
    if (!logFile.exists()) return emptyList()
    val text = logFile.readText().trim()
    if (text.isBlank() || text == "[]") return emptyList()

    val jsonArray = JSONArray(text)
    val list = mutableListOf<PersistentTerminalLogRecord>()
    for (i in 0 until jsonArray.length()) {
      val obj = jsonArray.optJSONObject(i) ?: continue
      list.add(
        PersistentTerminalLogRecord(
          id = obj.optString("id", java.util.UUID.randomUUID().toString()),
          timestampEpoch = obj.optLong("timestampEpoch", System.currentTimeMillis()),
          timestampFormatted = obj.optString("timestampFormatted", ""),
          command = obj.optString("command", ""),
          output = obj.optString("output", ""),
          status = obj.optString("status", "SUCCESS"),
          executionMode = obj.optString("executionMode", "ROOT")
        )
      )
    }
    return list
  }

  private fun writeRecordsInternal(records: List<PersistentTerminalLogRecord>) {
    val jsonArray = JSONArray()
    for (r in records) {
      val obj = JSONObject().apply {
        put("id", r.id)
        put("timestampEpoch", r.timestampEpoch)
        put("timestampFormatted", r.timestampFormatted)
        put("command", r.command)
        put("output", r.output)
        put("status", r.status)
        put("executionMode", r.executionMode)
      }
      jsonArray.put(obj)
    }
    logFile.writeText(jsonArray.toString(2))
  }
}
