package cn.yanxu.study.data

import com.google.gson.JsonParser
import org.junit.Assert.*
import org.junit.Test

class AiLocalDataTest {
    private fun call(type: String, fields: String, id: String = "current", create: Boolean = false): AiActionCall {
        val raw = """{"tool":"data.update","requestId":"r","args":{"type":"$type","id":"$id","create":$create,"fields":$fields}}"""
        return AiProtocol.extract("```yanxu-action\n$raw\n```").single()
    }
    private val s = StudySnapshot(profiles = listOf(UserProfile(name = "旧名", onboarded = true)))

    @Test fun partialProfileEditPreservesIdentityAndOnboarding() {
        val result = AiLocalData.proposed(s, call("profile", """{"name":"新名字"}"""))!!
        assertEquals("新名字", result.get("name").asString)
        assertEquals(1, result.get("id").asInt)
        assertTrue(result.get("onboarded").asBoolean)
        assertEquals(s.profile.dailyMinutes, result.get("dailyMinutes").asInt)
    }
    @Test fun unknownInternalTypesAndFieldsNeverPassProtocol() {
        listOf("sql", "ai-action", "chat-msg", "task-quiz", "api-key", "mastery", "schema", "guard").forEach {
            assertNotNull(it, AiProtocol.validate(call(it, """{"name":"x"}""")))
        }
        listOf("id", "onboarded", "apiKey", "baseUrl", "permission", "schemaVersion").forEach {
            assertNotNull(it, AiProtocol.validate(call("profile", """{"$it":"x"}""")))
        }
    }
    @Test fun nestedPayloadIsNotAGenericJsonWriteEscape() {
        assertNotNull(AiProtocol.validate(call("profile", """{"name":{"sql":"DELETE"}}""")))
        assertNotNull(AiProtocol.validate(call("profile", """{"name":null}""")))
        assertNotNull(AiProtocol.validate(call("profile", """{"dailyMinutes":25.5}""")))
        assertNotNull(AiProtocol.validate(call("profile", """{"willingToIncrease":"true"}""")))
        assertNotNull(AiProtocol.validate(call("profile", """{"dailyMinutes":"25"}""")))
    }
    @Test fun profileBusinessLimitsAreValidatedBeforeExecution() {
        assertNotNull(runCatching { AiLocalData.proposed(s, call("profile", """{"dailyMinutes":601}""")) }.exceptionOrNull())
        assertNotNull(runCatching { AiLocalData.proposed(s, call("profile", """{"reviewIntervals":"7,3"}""")) }.exceptionOrNull())
        assertNotNull(AiProtocol.validate(call("profile", """{"startDate":"2026-02-30x"}""")))
    }
    @Test fun noFabricatedObjectiveLearningEvidence() {
        listOf("accuracy", "effective", "successfulReviews", "resolved", "archived", "originalRecognition", "aiAnswer").forEach {
            assertNotNull(AiProtocol.validate(call("wrongcontent", """{"$it":"x"}""", "w1")))
        }
        assertNotNull(AiProtocol.validate(call("difficulty", """{"accuracy":100}""", "t1")))
        assertNotNull(AiProtocol.validate(call("wrongrule", """{"confirmedAt":100}""")))
    }
    @Test fun createIsExplicitAndCannotOverwriteExistingRows() {
        assertNotNull(runCatching { AiLocalData.proposed(s, call("vocab", """{"meaning":"词义"}""", "missing")) }.exceptionOrNull())
        assertNotNull(runCatching { AiLocalData.proposed(s, call("profile", """{"name":"覆盖"}""", create = true)) }.exceptionOrNull())
    }
    @Test fun vocabularyNeedsRealContextAndValidReferences() {
        val valid = call("vocab", """{"word":"cache","sentence":"The cache stores data.","meaning":"缓存"}""", "v1", true)
        assertNull(AiProtocol.validate(valid))
        assertEquals("cache", AiLocalData.proposed(s, valid)!!.get("word").asString)
        assertNotNull(runCatching { AiLocalData.proposed(s, call("vocab", """{"word":"cache","meaning":"缓存"}""", "v2", true)) }.exceptionOrNull())
    }
    @Test fun filteredNodesMustExistAndArraysHaveExactTypes() {
        assertNotNull(AiProtocol.validate(call("filter", """{"nodeIds":[1]}""", "f", true)))
        assertNotNull(AiProtocol.validate(call("filter", """{"personalDifficulty":["3"]}""", "f", true)))
        assertNotNull(runCatching { AiLocalData.proposed(s, call("filter", """{"name":"错题","nodeIds":["missing"]}""", "f", true)) }.exceptionOrNull())
    }
    @Test fun unverifiedTocDoesNotBecomeVerifiedAndRejectsHiddenFields() {
        val c = call("booktoc", """{"book":"计组","edition":"2027","entries":[{"title":"第一章"}]}""", "计组|2027", true)
        val row = AiLocalData.proposed(s, c)!!.getAsJsonArray("entries")[0].asJsonObject
        assertFalse(row.get("pageVerified").asBoolean)
        assertFalse(row.has("page"))
        assertNotNull(AiProtocol.validate(call("booktoc", """{"entries":[{"title":"x","fileName":"../../key"}]}""", "b")))
        assertNotNull(AiProtocol.validate(call("booktoc", """{"entries":[{"title":"x","pageVerified":true}]}""", "b")))
    }
    @Test fun singletonIdsAndPathsCannotAddressInternalRecords() {
        assertNotNull(AiProtocol.validate(call("profile", """{"name":"x"}""", "ai-key")))
        assertNotNull(AiProtocol.validate(call("vocab", """{"meaning":"x"}""", "../../key")))
        val delete = AiActionCall("data.delete", "r", JsonParser.parseString("""{"type":"profile","id":"current"}""").asJsonObject, "")
        assertNotNull(AiProtocol.validate(delete))
    }
    @Test fun catalogAndConfirmationMatchTheActualRegistry() {
        AiLocalData.types.forEach { (name, spec) ->
            assertTrue(AiProtocol.promptCatalog().contains("$name（${spec.label}）"))
            spec.fields.keys.forEach { assertTrue(AiLocalData.catalog().contains(it)) }
        }
        assertTrue(AiProtocol.spec("data.update")!!.confirm)
        assertTrue(AiProtocol.spec("data.delete")!!.confirm)
        assertEquals("query", AiProtocol.spec("data.query")!!.action)
    }
    @Test fun explicitNoWriteCannotBeOverriddenByOtherWriteWords() {
        assertTrue(AiAuthPolicy.of("不要修改，分析如何修改这条记录").readOnly)
        assertTrue(AiAuthPolicy.of("别删除，告诉我删除的后果").readOnly)
        assertTrue(AiAuthPolicy.of("只分析这些记录应该如何修改").readOnly)
        assertFalse(AiAuthPolicy.of("把生词本这条记录的词义改成缓存").readOnly)
    }
}
