package com.example.ui.settings

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class GlassStylePreset(val id: String, val label: String, val transparency: Float, val blur: Float, val border: Float, val tint: Float) {
  FROSTED_SILK("FROSTED_SILK", "Frosted Silk", 0.15f, 12f, 0.32f, 0.0f),
  CLEAR_CRYSTAL("CLEAR_CRYSTAL", "Clear Crystal", 0.08f, 18f, 0.45f, 0.0f),
  OBSIDIAN_GLASS("OBSIDIAN_GLASS", "Obsidian Glass", 0.25f, 16f, 0.40f, 0.2f),
  SATIN_MATTE("SATIN_MATTE", "Satin Matte", 0.30f, 8f, 0.25f, 0.1f),
  TRANSPARENT_LIQUID("TRANSPARENT_LIQUID", "Transparent Liquid", 0.05f, 24f, 0.50f, 0.05f);

  companion object {
    fun fromId(id: String): GlassStylePreset {
      return entries.find { it.id.equals(id, true) } ?: FROSTED_SILK
    }
  }
}

data class CustomGlassProfile(
  val id: String = UUID.randomUUID().toString(),
  val name: String,
  val transparency: Float,
  val blur: Float,
  val border: Float,
  val tint: Float,
  val presetId: String
) {
  fun toJson(): JSONObject = JSONObject().apply {
    put("id", id)
    put("name", name)
    put("transparency", transparency.toDouble())
    put("blur", blur.toDouble())
    put("border", border.toDouble())
    put("tint", tint.toDouble())
    put("presetId", presetId)
  }

  companion object {
    fun fromJson(obj: JSONObject): CustomGlassProfile = CustomGlassProfile(
      id = obj.optString("id", UUID.randomUUID().toString()),
      name = obj.optString("name", "Custom Profile"),
      transparency = obj.optDouble("transparency", 0.15).toFloat(),
      blur = obj.optDouble("blur", 12.0).toFloat(),
      border = obj.optDouble("border", 0.32).toFloat(),
      tint = obj.optDouble("tint", 0.0).toFloat(),
      presetId = obj.optString("presetId", "FROSTED_SILK")
    )

    fun parseListJson(json: String?): List<CustomGlassProfile> {
      if (json.isNullOrBlank()) return emptyList()
      return try {
        val arr = JSONArray(json)
        val list = mutableListOf<CustomGlassProfile>()
        for (i in 0 until arr.length()) {
          val item = arr.optJSONObject(i)
          if (item != null) list.add(fromJson(item))
        }
        list
      } catch (_: Throwable) {
        emptyList()
      }
    }

    fun listToJson(list: List<CustomGlassProfile>): String {
      val arr = JSONArray()
      list.forEach { arr.put(it.toJson()) }
      return arr.toString()
    }
  }
}
