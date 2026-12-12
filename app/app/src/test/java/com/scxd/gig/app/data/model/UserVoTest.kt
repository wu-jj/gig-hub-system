package com.scxd.gig.app.data.model

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 登录资料按原模型持久化，新增组织名称不改变权限和旧会话读取。 */
class UserVoTest {
    @Test
    fun `登录组织名称随本人资料保存且无组织查询权限也能读取`() {
        val user = Json.decodeFromString<UserVo>("""{
            "userId":8,"factoryId":1,"factoryName":"一厂","workshopId":2,"workshopName":"甲车间","permissionCodes":[100111]
        }""")
        val cached = Json.decodeFromString<UserVo>(Json.encodeToString(UserVo.serializer(), user))
        assertEquals("一厂", cached.factoryName)
        assertEquals("甲车间", cached.workshopName)
        assertEquals(listOf(100111L), cached.permissionCodes)
    }

    @Test
    fun `未提供名称的旧会话保留原组织编号`() {
        val user = Json.decodeFromString<UserVo>("""{"userId":8,"factoryId":1,"workshopId":2}""")
        assertEquals(1L, user.factoryId)
        assertEquals(2L, user.workshopId)
        assertNull(user.factoryName)
        assertNull(user.workshopName)
    }
}
