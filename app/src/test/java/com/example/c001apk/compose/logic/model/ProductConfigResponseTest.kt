package com.example.c001apk.compose.logic.model

import com.google.gson.Gson
import com.google.gson.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Test

class ProductConfigResponseTest {
    @Test
    fun keepsExplicitStorageUnitsAndAddsMissingOnes() {
        val rows = listOf("1TB", "512GB", "256", "1 TB", "-").map { capacity ->
            val data = ProductConfigItemData("ROM容量", "GB", JsonPrimitive(capacity), null)
            ProductConfigRow("itemData", null, null, data)
        }
        val items = ProductConfigData(null, mapOf("存储" to rows)).specSections().single().items
        assertEquals(listOf("1TB", "512GB", "256GB", "1 TB", "-"), items.map { it.value })
    }

    @Test
    fun preservesGroupsWhenFieldNamesRepeat() {
        val response = Gson().fromJson(
            """
            {
              "title": "12GB+256GB",
              "dataRows": {
                "影像": [
                  {"type":"groupData","keyName":"前置主摄参数","depth":1},
                  {"type":"itemData","data":{"title":"型号","unit":"","show_value":"A","addition_value":"1/3英寸"}},
                  {"type":"groupData","keyName":"后置主摄参数","depth":1},
                  {"type":"itemData","data":{"title":"型号","unit":"","show_value":"B","addition_value":"1/1.3英寸"}},
                  {"type":"itemData","data":{"title":"像素","unit":"万像素","show_value":5000,"addition_value":""}}
                ]
              }
            }
            """.trimIndent(),
            ProductConfigResponse::class.java,
        )

        val sections = ProductConfigData(response.title, response.dataRows.orEmpty()).specSections()
        val items = sections.single().items

        assertEquals(listOf("前置主摄参数", "后置主摄参数", "后置主摄参数"), items.map { it.group })
        assertEquals(listOf("型号", "型号", "像素"), items.map { it.name })
        assertEquals(listOf("A\n1/3英寸", "B\n1/1.3英寸", "5000万像素"), items.map { it.value })
    }

    private fun sections(rows: String): List<ProductSpecSection> {
        val response = Gson().fromJson("""{"dataRows":$rows}""", ProductConfigResponse::class.java)
        return ProductConfigData(response.title, response.dataRows.orEmpty()).specSections()
    }

    @Test fun y700Gen5PreservesNamedFieldsAndDecodesInchMark() {
        val result = sections(
            """{
                "性能":{"处理器":"骁龙8 Elite Gen5 处理器","运行内存":"LPDDR5T","存储":"UFS4.1 Pro"},
                "屏幕":{"屏幕尺寸与类型":"8.8&amp;quot; 165Hz 华星LCD","屏幕比例":"16"},
                "充电":{"电池与充电":"9000mAh+68W 续航组合｜旁路充电"}
            }"""
        )
        assertEquals(listOf("性能", "屏幕", "充电"), result.map { it.title })
        assertEquals(listOf("处理器", "运行内存", "存储"), result.first().items.map { it.name })
        assertEquals("8.8\" 165Hz 华星LCD", result[1].items.first().value)
        assertEquals("9000mAh+68W 续航组合｜旁路充电", result.last().items.single().value)
    }

    @Test fun y700WujiPreservesRepeatedKeysInDifferentSections() {
        val result = sections(
            """{
                "核心配置":{"处理器":"第五代骁龙8至尊领先版","屏幕规格":"8.4英寸OLED"},
                "外观&amp;机身":{"厚度重量":"6.5mm丨298g"},
                "性能":{"处理器":"第五代骁龙8至尊领先版（4.74GHz）"},
                "续航":{"电池容量":"7470mAh","有线快充":"68W快充"}
            }"""
        )
        assertEquals("外观&机身", result[1].title)
        assertEquals("第五代骁龙8至尊领先版", result.first().items.first().value)
        assertEquals("第五代骁龙8至尊领先版（4.74GHz）", result[2].items.single().value)
        assertEquals("7470mAh", result.last().items.first().value)
    }

    @Test fun mixedSectionsKeepStructuredUnitsAndSkipMissingValues() {
        val result = sections(
            """{
                "空":{}, "忽略":null, "缺失":{"字段":null},
                "存储":[{"type":"itemData","data":{"title":"容量","unit":"GB","show_value":"1TB"}}],
                "其他":{"接口":["USB-C","USB-A"],"数量":2,"名称":"RAM & ROM"}
            }"""
        )
        assertEquals(listOf("存储", "其他"), result.map { it.title })
        assertEquals("1TB", result.first().items.single().value)
        assertEquals(listOf("USB-C / USB-A", "2", "RAM & ROM"), result.last().items.map { it.value })
    }
}
