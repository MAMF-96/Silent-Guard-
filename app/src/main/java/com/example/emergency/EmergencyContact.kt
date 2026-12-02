package com.example.emergency

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class EmergencyContact(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val phoneNumber: String,
    val notifyBySms: Boolean = true
) {
    fun toJson(): JSONObject {
        return JSONObject().apply {
            put("id", id)
            put("name", name)
            put("phoneNumber", phoneNumber)
            put("notifyBySms", notifyBySms)
        }
    }

    companion object {
        fun fromJson(json: JSONObject): EmergencyContact {
            return EmergencyContact(
                id = json.optString("id", UUID.randomUUID().toString()),
                name = json.optString("name", "Unknown Contact"),
                phoneNumber = json.optString("phoneNumber", ""),
                notifyBySms = json.optBoolean("notifyBySms", true)
            )
        }

        fun encodeList(contacts: List<EmergencyContact>): String {
            val array = JSONArray()
            contacts.forEach { array.put(it.toJson()) }
            return array.toString()
        }

        fun decodeList(jsonStr: String): List<EmergencyContact> {
            if (jsonStr.isBlank()) return emptyList()
            return try {
                val array = JSONArray(jsonStr)
                val list = mutableListOf<EmergencyContact>()
                for (i in 0 until array.length()) {
                    list.add(fromJson(array.getJSONObject(i)))
                }
                list
            } catch (e: Exception) {
                emptyList()
            }
        }
    }
}
