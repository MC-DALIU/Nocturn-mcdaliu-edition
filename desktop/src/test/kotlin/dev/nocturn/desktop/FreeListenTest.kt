package dev.nocturn.desktop

import dev.nocturn.app.data.model.FreeListenRights
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class FreeListenTest {
    @Test
    fun parsesRightsAndNormalizesVideoCopy() {
        val body = Json.parseToJsonElement(
            """
            {"code":200,"data":{"rightsRemainingTime":1800000,"rightsEndTime":2000000,
             "rightsCoverToday":true,"rightsUpperLimit":false,"status":"active",
             "title":"看视频免费听VIP歌曲","vipInfoContent":"看视频免费听歌","cardContent":{"actionTitle":"领取30分钟"}}}
            """.trimIndent(),
        ).jsonObject
        val rights = parseFreeListenRights(body)
        assertEquals(FreeListenRights(
            remainingMs = 1800000,
            endTimeMs = 2000000,
            coverToday = true,
            upperLimit = false,
            status = "active",
            title = "免费听",
            vipInfoContent = "免费听",
            actionTitle = "领取 30 分钟",
        ), rights)
        assertTrue(rights.isUnlocked)
    }

    @Test
    fun parsesClaimSuccessAndFailure() {
        val success = parseFreeListenClaim(Json.parseToJsonElement(
            """{"code":200,"data":{"gainFlag":true,"showContent":"看视频免费听成功","gainRightsDuration":1800000}}""",
        ).jsonObject)
        assertTrue(success.success)
        assertEquals("免费听成功", success.message)
        assertEquals(1800000, success.durationMs)
        assertFalse(success.upperLimit)

        val failure = parseFreeListenClaim(Json.parseToJsonElement(
            """{"code":400,"data":{"gainFlag":false,"rightsUpperLimit":true}}""",
        ).jsonObject)
        assertFalse(failure.success)
        assertTrue(failure.upperLimit)
    }
}
