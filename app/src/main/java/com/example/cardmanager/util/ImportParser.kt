package com.example.cardmanager.util

/**
 * 批量导入解析：
 * - 按行拆分，去掉首尾空白（含全角空格）
 * - 忽略空行
 * - 批内去重，保留首次出现的顺序
 * 是否与库存已有卡密重复，由仓库层查库判断。
 */
object ImportParser {

    data class Result(
        /** 去重后的有效卡密，保持粘贴顺序 */
        val codes: List<String>,
        /** 非空行数（含批内重复行） */
        val totalLines: Int,
        val blankLines: Int
    )

    fun parse(raw: String): Result {
        val lines = raw.lineSequence()
            .map { it.trim().removePrefix("\uFEFF") }
            .toList()
        val nonBlank = lines.filter { it.isNotEmpty() }
        val unique = LinkedHashSet(nonBlank).toList()
        return Result(
            codes = unique,
            totalLines = nonBlank.size,
            blankLines = lines.size - nonBlank.size
        )
    }
}
