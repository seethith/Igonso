package com.igonso.eh

import com.igonso.eh.tags.EhTagTranslator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.StringReader

class EhTagTranslatorTest {

    @Test
    fun builtinTranslationAndBilingualAutocompleteWork() {
        val translator = EhTagTranslator()
        assertEquals("语言", translator.translateNamespace("language"))
        assertEquals("中文", translator.translateTag("language", "chinese"))
        assertEquals("蔚蓝档案", translator.translateTag("parody", "blue archive"))

        val zhSuggestions = translator.suggest("蔚蓝")
        assertTrue(zhSuggestions.any { it.rawName == "blue archive" && it.toSearchToken() == "parody:\"blue archive$\"" })

        val enSuggestions = translator.suggest("stock")
        assertTrue(enSuggestions.any { it.rawName == "stockings" && it.zhName == "丝袜" })
    }

    @Test
    fun importsOfficialEhTagDatabaseJsonFormat() {
        val translator = EhTagTranslator()
        val json = """
            {
              "data": [
                {
                  "namespace": "character",
                  "data": {
                    "hoshino takanashi": {
                      "name": "小鸟游星野",
                      "intro": "阿拜多斯对策委员会"
                    }
                  }
                }
              ]
            }
        """.trimIndent()

        val loaded = translator.loadEhTagDatabaseJson(StringReader(json))
        assertEquals(1, loaded)
        assertEquals("小鸟游星野", translator.translateTag("character", "hoshino takanashi"))
        assertEquals("阿拜多斯对策委员会", translator.explainTag("character", "hoshino takanashi"))
        assertTrue(translator.explainTag("female", "stockings").isNotBlank())
        assertTrue(translator.size() >= 100)
        val hits = translator.suggest("星野")
        assertEquals(1, hits.size)
        assertEquals("character:\"hoshino takanashi$\"", hits.first().toSearchToken())
    }
}
