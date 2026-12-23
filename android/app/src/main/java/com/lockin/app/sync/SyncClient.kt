package com.lockin.app.sync

import com.lockin.app.data.TaskStore
import com.lockin.app.model.TaskEngine
import com.lockin.app.model.TaskItem
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant

data class SyncResult(val ok: Boolean, val message: String)

object SyncClient {

    fun syncNow(store: TaskStore): SyncResult {
        val baseUrl = store.getSettings().syncUrl.trim().trimEnd('/')
        if (baseUrl.isBlank()) return SyncResult(false, "Add laptop URL first")
        val endpoint = "$baseUrl/api/sync"

        return try {
            val payload = JSONObject().apply {
                put("tasks", encodeTasks(store.getAllTasksIncludingDeleted()))
            }

            val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 4000
                readTimeout = 5000
                doOutput = true
                setRequestProperty("Content-Type", "application/json; charset=utf-8")
            }

            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(payload.toString())
            }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = BufferedReader(InputStreamReader(stream, Charsets.UTF_8)).use { it.readText() }
            conn.disconnect()

            if (code !in 200..299) {
                return SyncResult(false, "Offline ($code)")
            }

            val json = JSONObject(body)
            val tasksArr = json.optJSONArray("tasks") ?: JSONArray()
            val today = TaskEngine.todayIso()

            for (i in 0 until tasksArr.length()) {
                val obj = tasksArr.getJSONObject(i)
                val touchedMs = parseIsoOrLong(obj.opt("lastTouchedAt"))
                val createdMs = parseIsoOrLong(obj.opt("createdAt"))
                val doneAtMs = parseIsoOrLong(obj.opt("doneAt"))
                val minutesObj = obj.optJSONObject("minutesByDate")
                val minsToday = minutesObj?.optInt(today, 0) ?: obj.optInt("todayMinutes", 0)

                val item = TaskItem(
                    id = obj.getString("id"),
                    title = obj.optString("title", "Untitled"),
                    deadline = obj.optString("deadline", ""),
                    internalDate = obj.optString("internalDate", ""),
                    nextAction = obj.optString("nextAction", ""),
                    category = obj.optString("category", "Work"),
                    done = obj.optBoolean("done", false),
                    doneAt = doneAtMs,
                    createdAt = if (createdMs > 0L) createdMs else touchedMs,
                    lastTouchedAt = if (touchedMs > 0L) touchedMs else System.currentTimeMillis(),
                    todayMinutes = minsToday,
                    todayDate = today,
                    deferCount = obj.optInt("deferCount", 0),
                    lastDeferReason = obj.optString("lastDeferReason", ""),
                    repeatRule = obj.optString("repeatRule", ""),
                    deleted = obj.optBoolean("deleted", false)
                )
                store.upsertTask(item)
            }
            SyncResult(true, "Synced")
        } catch (_: Exception) {
            SyncResult(false, "Offline")
        }
    }

    private fun encodeTasks(tasks: List<TaskItem>): JSONArray {
        val arr = JSONArray()
        for (t in tasks) {
            val obj = JSONObject().apply {
                put("id", t.id)
                put("title", t.title)
                put("deadline", t.deadline)
                put("internalDate", t.internalDate)
                put("nextAction", t.nextAction)
                put("category", t.category)
                put("done", t.done)
                put("doneAt", if (t.doneAt > 0L) Instant.ofEpochMilli(t.doneAt).toString() else JSONObject.NULL)
                put("createdAt", Instant.ofEpochMilli(t.createdAt).toString())
                put("lastTouchedAt", Instant.ofEpochMilli(t.lastTouchedAt).toString())
                put("deferCount", t.deferCount)
                put("lastDeferReason", t.lastDeferReason)
                put("repeatRule", t.repeatRule)
                put("deleted", t.deleted)
                val mins = JSONObject()
                if (t.todayDate.isNotBlank() && t.todayMinutes > 0) {
                    mins.put(t.todayDate, t.todayMinutes)
                }
                put("minutesByDate", mins)
            }
            arr.put(obj)
        }
        return arr
    }

    private fun parseIsoOrLong(raw: Any?): Long {
        if (raw == null || raw == JSONObject.NULL) return 0L
        if (raw is Number) return raw.toLong()
        val s = raw.toString()
        if (s.isBlank()) return 0L
        return runCatching { Instant.parse(s).toEpochMilli() }
            .getOrElse { s.toLongOrNull() ?: 0L }
    }
}
