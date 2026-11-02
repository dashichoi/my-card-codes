package com.example.cardmanager.util

import com.google.gson.Gson

object ImageNames {
    private val pattern = Regex("[a-f0-9]{64}\\.(jpg|png|webp|gif|heic|avif)")
    fun valid(name: String) = pattern.matches(name)
    fun decode(json: String): List<String> = runCatching {
        Gson().fromJson(json, Array<String>::class.java).orEmpty().filter(::valid).distinct()
    }.getOrDefault(emptyList())
    fun encode(names: List<String>): String = Gson().toJson(names.filter(::valid).distinct())
}
