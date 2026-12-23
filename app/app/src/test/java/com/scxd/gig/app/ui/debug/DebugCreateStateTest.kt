package com.scxd.gig.app.ui.debug

import com.scxd.gig.app.data.model.ProcessDto
import com.scxd.gig.app.data.model.ProductDto
import com.scxd.gig.app.data.model.UserAccountDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugCreateStateTest {

    private val draft = DebugCreateViewModel.UiState(
        loading = false,
        machineId = 10,
        productId = 20,
        processId = 30,
        products = listOf(ProductDto(id = 20, processIds = listOf(30))),
        processes = listOf(ProcessDto(id = 30)),
        canDispatch = true
    )

    private val ready = draft.copy(readyItems = DebugPreparationItem.entries.toSet())

    @Test
    fun `初始待准备只记录四个必备缺项并要求填写说明`() {
        assertTrue(draft.readyItems.isEmpty())
        assertEquals(
            listOf("机台清扫", "机台可作业条件", "刀具", "夹具"),
            draft.missingItems
        )
        assertFalse(draft.requiredReady)
        assertFalse(draft.canSubmit)
        assertTrue(draft.copy(preparationDescription = "正在准备全部条件").canSubmit)
    }

    @Test
    fun `未勾选的必备条件按既有接口文字记录缺项`() {
        val missing = ready.copy(
            readyItems = ready.readyItems - DebugPreparationItem.MACHINE_READY
        )

        assertEquals(listOf("机台可作业条件"), missing.missingItems)
        assertFalse(missing.requiredReady)
        assertFalse(missing.copy(preparationDescription = " ").canSubmit)
        assertFalse(missing.canSubmit)
        assertTrue(missing.copy(preparationDescription = "机台尚未解除停机").canSubmit)
    }

    @Test
    fun `准备齐备后默认指定调试员且可切换随机`() {
        assertTrue(ready.requiredReady)
        assertTrue(ready.missingItems.isEmpty())
        assertEquals(DebugDispatchMode.DESIGNATED, ready.dispatchMode)
        assertFalse(ready.canSubmit)
        assertFalse(ready.copy(assigneeId = 100).canSubmit)
        assertTrue(ready.copy(
            assigneeId = 100,
            candidates = listOf(UserAccountDto(id = 100))
        ).canSubmit)
        assertTrue(ready.copy(dispatchMode = DebugDispatchMode.RANDOM).canSubmit)
        assertFalse(ready.copy(dispatchMode = DebugDispatchMode.RANDOM, candidatesLoaded = true).canSubmit)
    }

    @Test
    fun `只勾前四项可指定或随机派发但仍须有派单权限`() {
        val four = ready.copy(readyItems = ready.readyItems - DebugPreparationItem.OTHER)
        assertTrue(four.requiredReady)
        assertTrue(four.missingItems.isEmpty())
        assertEquals("必选 4/4", four.readyItems.confirmationProgress())
        assertEquals("必选 4/4", ready.readyItems.confirmationProgress())
        assertFalse(four.canSubmit)
        val designated = four.copy(assigneeId = 100, candidates = listOf(UserAccountDto(id = 100)))
        assertTrue(designated.canSubmit)
        assertFalse(designated.copy(canDispatch = false).canSubmit)
        assertTrue(four.copy(dispatchMode = DebugDispatchMode.RANDOM).canSubmit)
    }

    @Test
    fun `直接派发仅能选择产品已关联的启用工序`() {
        val unlinked = ready.copy(
            products = listOf(ProductDto(id = 20)),
            dispatchMode = DebugDispatchMode.RANDOM
        )

        assertTrue(unlinked.availableProcesses.isEmpty())
        assertFalse(unlinked.canSubmit)
    }
}
