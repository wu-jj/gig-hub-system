package com.scxd.gig.app.core.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PersonSnapshotTest {

    @Test
    fun `结构化快照优先显示历史姓名`() {
        val snapshot = """{"userId":12,"name":"验收维修员","employeeNo":"WX-12","roles":["维修员"],"workshopId":1}"""

        assertEquals("验收维修员", snapshot.snapshotDisplayName())
    }

    @Test
    fun `无姓名的历史快照使用工号或账号`() {
        val employee = """{"name":null,"employeeNo":"WX-12","username":"worker12"}"""
        val username = """{"name":" ","employeeNo":"","username":"worker12"}"""

        assertEquals("WX-12", employee.snapshotDisplayName())
        assertEquals("worker12", username.snapshotDisplayName())
    }

    @Test
    fun `旧文本直接显示且空快照留给页面占位`() {
        assertEquals("张工", " 张工 ".snapshotDisplayName())
        assertNull(null.snapshotDisplayName())
        assertNull(" ".snapshotDisplayName())
    }

    @Test
    fun `损坏或无可显示字段的快照不会显示原始数据`() {
        assertNull("""{"userId":12,"name":false}""".snapshotDisplayName())
        assertNull("""{"userId":12,"name":""".snapshotDisplayName())
    }
}
