package com.example.c001apk.compose.logic.model

import com.google.gson.JsonDeserializationContext
import com.google.gson.JsonDeserializer
import com.google.gson.JsonElement
import com.google.gson.annotations.JsonAdapter
import com.google.gson.annotations.SerializedName
import org.jsoup.parser.Parser
import java.lang.reflect.Type

data class ProductConfigResponse(
    val status: Int?,
    val message: String?,
    val title: String?,
    @SerializedName("dataRows")
    @JsonAdapter(ProductConfigRowsAdapter::class)
    val dataRows: Map<String, List<ProductConfigRow>>?,
)

// Phone sections contain ordered row arrays. Some tablets use a name/value object per section.
internal class ProductConfigRowsAdapter : JsonDeserializer<Map<String, List<ProductConfigRow>>> {
    override fun deserialize(
        json: JsonElement,
        typeOfT: Type,
        context: JsonDeserializationContext,
    ): Map<String, List<ProductConfigRow>> {
        if (!json.isJsonObject) return emptyMap()
        return buildMap {
            for ((title, section) in json.asJsonObject.entrySet()) {
                val rows = when {
                    section.isJsonArray -> section.asJsonArray.mapNotNull { row ->
                        if (row.isJsonObject) context.deserialize<ProductConfigRow>(row, ProductConfigRow::class.java)
                        else null
                    }
                    section.isJsonObject -> section.asJsonObject.entrySet().mapNotNull { (name, value) ->
                        if (name.isBlank() || value.isJsonNull) return@mapNotNull null
                        ProductConfigRow(
                            type = "itemData",
                            keyName = null,
                            depth = null,
                            data = ProductConfigItemData(name, null, value, null),
                        )
                    }
                    else -> continue
                }
                if (rows.isNotEmpty()) put(title, rows)
            }
        }
    }
}

// Some screen sizes contain double-escaped inch marks. Decode text without parsing HTML tags.
private fun String.decodeSpecText(): String {
    if ('&' !in this) return this
    val decoded = Parser.unescapeEntities(this, false)
    return if ("&amp;" in this) Parser.unescapeEntities(decoded, false) else decoded
}

data class ProductConfigData(
    val title: String?,
    val dataRows: Map<String, List<ProductConfigRow>>,
)

data class ProductConfigRow(
    val type: String?,
    @SerializedName("keyName")
    val keyName: String?,
    val depth: Int?,
    val data: ProductConfigItemData?,
)

data class ProductConfigItemData(
    val title: String?,
    val unit: String?,
    @SerializedName("show_value")
    val showValue: JsonElement?,
    @SerializedName("addition_value")
    val additionValue: JsonElement?,
)

data class ProductSpecSection(
    val title: String,
    val items: List<ProductSpecItem>,
)

data class ProductSpecItem(
    val name: String,
    val value: String,
    val group: String? = null,
)

fun ProductConfigData.specSections(): List<ProductSpecSection> = dataRows.mapNotNull { (title, rows) ->
    val groupPath = mutableListOf<String>()
    val items = buildList {
        rows.forEach { row ->
            when (row.type) {
                "groupData" -> {
                    val groupName = row.keyName?.trim().orEmpty()
                    if (groupName.isNotEmpty()) {
                        val depth = (row.depth ?: 1).coerceAtLeast(1)
                        while (groupPath.size >= depth) groupPath.removeAt(groupPath.lastIndex)
                        while (groupPath.size < depth - 1) groupPath += ""
                        groupPath += groupName
                    }
                }

                "itemData" -> row.data?.toSpecItem(
                    group = groupPath.filter { it.isNotEmpty() }.joinToString(" / ").ifBlank { null }
                )?.let(::add)
            }
        }
    }
    items.takeIf { it.isNotEmpty() }?.let { ProductSpecSection(title.decodeSpecText(), it) }
}

private val storageUnit = Regex("[KMGT]B", RegexOption.IGNORE_CASE)

private fun ProductConfigItemData.toSpecItem(group: String?): ProductSpecItem? {
    val name = title?.trim().orEmpty().decodeSpecText()
    val shown = showValue.displayValue() ?: return null
    if (name.isEmpty()) return null

    // A capacity such as 1TB may already carry a different unit from the default GB.
    val mainValue = when {
        shown == "-" || unit.isNullOrBlank() -> shown
        storageUnit.matches(unit.trim()) && storageUnit.matches(shown.takeLast(2)) -> shown
        else -> shown + unit
    }
    val addition = additionValue.displayValue()?.takeIf { it != "-" && it != mainValue }
    return ProductSpecItem(
        name = name,
        value = listOfNotNull(mainValue, addition).joinToString("\n"),
        group = group,
    )
}

private fun JsonElement?.displayValue(): String? {
    if (this == null || isJsonNull) return null
    val text = when {
        isJsonPrimitive -> asJsonPrimitive.asString.decodeSpecText()
        isJsonArray -> asJsonArray.mapNotNull { it.displayValue() }.joinToString(" / ")
        isJsonObject -> asJsonObject.entrySet().mapNotNull { (name, value) ->
            value.displayValue()?.let { "$name: $it" }
        }.joinToString(" / ")
        else -> toString()
    }
    return text.trim().takeIf { it.isNotEmpty() }
}
