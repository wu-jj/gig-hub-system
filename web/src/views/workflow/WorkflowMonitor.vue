<template>
  <div class="gig-page">
    <section v-loading="loading" class="gig-card">
      <div class="gig-toolbar">
        <strong>管理车间</strong>
        <el-select :model-value="shop?.id" filterable placeholder="选择车间" aria-label="管理车间"
                   :title="shop && shopLabel(shop)"
                   :disabled="!shops.length || rules?.saving" @change="selectShop">
          <el-option v-for="item in shops" :key="item.id" :label="shopLabel(item)" :value="item.id" />
        </el-select>
        <span class="gig-toolbar-spacer" />
        <template v-if="board">
          <span class="gig-muted">{{ board.updated }} · 每 30 秒刷新</span>
          <el-button icon="Refresh" :loading="board.loading" @click="board.refresh()">刷新</el-button>
        </template>
        <el-button v-else-if="!shop" icon="Refresh" @click="loadShops">刷新车间</el-button>
      </div>
      <el-empty v-if="!shop && !loading" :description="error || '暂无可管理的车间，请核对工厂归属与授权关系'" />
      <template v-if="shop">
        <el-tabs v-model="tab" :before-leave="allowLeave">
          <el-tab-pane label="人员实时状态" name="people" />
          <el-tab-pane label="异常工单" name="issues" />
          <el-tab-pane label="流程规则配置" name="rules" />
        </el-tabs>
        <!-- 人员与异常共用同一快照；切车间或进入规则页时销毁旧实例及其异步请求上下文。 -->
        <WorkflowRules v-if="tab === 'rules'" ref="rules" :key="`rules-${shop.id}`" :shop="shop" @denied="deny" />
        <WorkflowBoard v-else ref="board" :key="`board-${shop.id}`" :shop-id="shop.id" :tab="tab" @denied="deny" />
      </template>
    </section>
  </div>
</template>

<script setup>
import { onMounted, ref } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import { useAuthStore } from '@/stores/auth'
import { workflowWorkshops } from '@/api/workflow'
import WorkflowBoard from './WorkflowBoard.vue'
import WorkflowRules from './WorkflowRules.vue'

const auth = useAuthStore()
const shops = ref([])
const shop = ref(null)
const loading = ref(false)
const error = ref('')
const tab = ref('people')
const rules = ref()
const board = ref()

function shopLabel(item) {
  return shops.value.some(s => s.id !== item.id && s.name === item.name)
    ? `${item.name}（工厂 #${item.factoryId} · 车间 #${item.id}）` : item.name
}

/** 授权失效时同步移除车间列表、快照和规则，不沿用上一次选择。 */
function deny() {
  shop.value = null
  shops.value = []
  error.value = '车间或操作权限已变更，请刷新车间后重试'
}

async function loadShops() {
  if (loading.value) return
  loading.value = true
  error.value = ''
  try {
    // 厂长和生产经理可不绑定单个车间，范围完全取自服务端。
    shops.value = await workflowWorkshops()
    shop.value = shops.value.find(item => item.id === auth.workshopId) ?? shops.value[0]
  } catch (e) {
    if ([401, 403].includes(e.code)) deny()
    else error.value = '车间加载失败，请刷新重试'
  } finally {
    loading.value = false
  }
}

/** 切换页签、切换车间和路由离开复用同一份草稿确认。退出登录时直接清场。 */
function allowLeave() {
  return !auth.isLogged || !rules.value || rules.value.allowLeave()
}

async function selectShop(id) {
  if (await allowLeave()) shop.value = shops.value.find(item => item.id === id)
}

onBeforeRouteLeave(allowLeave)
onMounted(loadShops)
</script>
