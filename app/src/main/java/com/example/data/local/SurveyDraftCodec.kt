package com.example.data.local

import com.example.domain.SurveyDraftAnswers
import org.json.JSONArray
import org.json.JSONObject

/**
 * Dependency-free JSON codec using Android's built-in org.json to persist
 * multi-step survey draft answers safely in Room.
 */
object SurveyDraftCodec {
    fun encode(answers: SurveyDraftAnswers): String {
        val root = JSONObject()
        val singleObj = JSONObject()
        answers.singleAnswers.forEach { (k, v) -> singleObj.put(k, v) }
        root.put("single", singleObj)

        val multiObj = JSONObject()
        answers.multiAnswers.forEach { (k, values) ->
            val arr = JSONArray()
            values.forEach { arr.put(it) }
            multiObj.put(k, arr)
        }
        root.put("multi", multiObj)

        val ratingObj = JSONObject()
        answers.ratingAnswers.forEach { (k, v) -> ratingObj.put(k, v) }
        root.put("rating", ratingObj)

        val textObj = JSONObject()
        answers.textAnswers.forEach { (k, v) -> textObj.put(k, v) }
        root.put("text", textObj)

        return root.toString()
    }

    fun decode(rawJson: String): SurveyDraftAnswers {
        if (rawJson.isBlank()) return SurveyDraftAnswers()
        return try {
            val root = JSONObject(rawJson)
            val single = mutableMapOf<String, String>()
            root.optJSONObject("single")?.let { obj ->
                obj.keys().forEach { key -> single[key] = obj.optString(key) }
            }
            val multi = mutableMapOf<String, Set<String>>()
            root.optJSONObject("multi")?.let { obj ->
                obj.keys().forEach { key ->
                    val arr = obj.optJSONArray(key)
                    val set = mutableSetOf<String>()
                    if (arr != null) {
                        for (i in 0 until arr.length()) {
                            set.add(arr.optString(i))
                        }
                    }
                    multi[key] = set
                }
            }
            val rating = mutableMapOf<String, Int>()
            root.optJSONObject("rating")?.let { obj ->
                obj.keys().forEach { key -> rating[key] = obj.optInt(key) }
            }
            val text = mutableMapOf<String, String>()
            root.optJSONObject("text")?.let { obj ->
                obj.keys().forEach { key -> text[key] = obj.optString(key) }
            }
            SurveyDraftAnswers(
                singleAnswers = single,
                multiAnswers = multi,
                ratingAnswers = rating,
                textAnswers = text,
            )
        } catch (_: Exception) {
            SurveyDraftAnswers()
        }
    }
}
