<template>
  <div class="gig-page">
    <el-card shadow="never">
      <template #header>
        <div class="account-header">
          <span class="gig-section-title">账号与授权</span>
          <el-button
            v-if="auth.has(PERM.USER_REGISTER)"
            type="primary"
            @click="openRegister"
          >
            注册账号
          </el-button>
        </div>
      </template>

      <el-alert type="info" :closable="false" style="margin-bottom: 12px">
        <template #title>账号列表展示登录账号、邮箱、昵称与当前账号状态</template>
        点击「授权维护」可查看该账号当前的授权信息并在此基础上修改，未改动的字段保持原值。
        停用并删除为软删除且不可恢复，临时停用请在授权维护中将启用状态切换为停用。
      </el-alert>

      <div class="gig-toolbar">
        <el-input
          v-model="filters.username"
          placeholder="登录账号（模糊）"
          clearable
          style="width: 180px"
          @keyup.enter="reload"
        />
        <el-input
          v-model="filters.email"
          placeholder="邮箱（模糊）"
          clearable
          style="width: 200px"
          @keyup.enter="reload"
        />
        <el-input
          v-model="filters.nickname"
          placeholder="昵称（精确）"
          clearable
          style="width: 180px"
          @keyup.enter="reload"
        />
        <el-button type="primary" @click="reload">查询</el-button>
        <el-button @click="resetFilters">重置</el-button>
      </div>

      <el-table v-loading="loading" :data="rows" border size="small" empty-text="暂无账号">
        <el-table-column prop="username" label="登录账号" min-width="140" />
        <el-table-column prop="email" label="邮箱" min-width="200" />
        <el-table-column prop="nickname" label="昵称" min-width="140">
          <template #default="{ row }">{{ row.nickname || '-' }}</template>
        </el-table-column>
        <el-table-column label="账号状态" width="150">
          <template #default="{ row }">
            <StatusTag :map="ACCOUNT_STATUS" :value="accountStatusOf(row)" />
          </template>
        </el-table-column>
        <el-table-column label="操作" width="190" fixed="right">
          <template #default="{ row }">
            <el-button
              v-if="auth.has(PERM.USER_AUTHORITY)"
              link
              type="primary"
              @click="openAuthority(row)"
            >
              授权维护
            </el-button>
            <el-button
              v-if="auth.has(PERM.USER_DISABLE)"
              link
              type="danger"
              :disabled="Boolean(row.deleted)"
              @click="confirmDisable(row)"
            >
              停用并删除
            </el-button>
            <span v-if="!auth.has(PERM.USER_AUTHORITY) && !auth.has(PERM.USER_DISABLE)" class="gig-muted">
              只读
            </span>
          </template>
        </el-table-column>
      </el-table>

      <div class="gig-pager">
        <el-pagination
          v-model:current-page="page"
          v-model:page-size="size"
          :page-sizes="[10, 20, 50]"
          :total="total"
          layout="total, sizes, prev, pager, next"
          @current-change="reload"
          @size-change="reload"
        />
      </div>
    </el-card>

    <el-card v-if="lastAuthority" shadow="never" style="margin-top: 12px">
      <template #header><span class="gig-section-title">最近一次授权维护结果</span></template>
      <el-descriptions :column="2" size="small" border>
        <el-descriptions-item label="登录账号">{{ lastAuthority.username }}</el-descriptions-item>
        <el-descriptions-item label="工号">{{ lastAuthority.employeeNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="展示称呼">{{ lastAuthority.displayName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="可用端">
          {{ labelOf(CLIENT_SCOPE, lastAuthority.clientScope) }}
        </el-descriptions-item>
        <el-descriptions-item label="所属工厂">
          {{ factoryName(lastAuthority.factoryId) }}
        </el-descriptions-item>
        <el-descriptions-item label="所属车间">
          {{ workshopName(lastAuthority.workshopId) }}
        </el-descriptions-item>
        <el-descriptions-item label="授权角色">
          {{ (lastAuthority.roles ?? []).join('、') || '-' }}
        </el-descriptions-item>
        <el-descriptions-item label="账号状态">
          <StatusTag :map="ACCOUNT_STATUS" :value="accountStatusOf(lastAuthority)" />
        </el-descriptions-item>
      </el-descriptions>
    </el-card>

    <el-dialog v-model="authorityVisible" title="授权维护" width="620px">
      <el-alert
        :type="currentUser?.deleted ? 'warning' : 'info'"
        :closable="false"
        style="margin-bottom: 12px"
      >
        <template #title>
          账号：{{ currentUser?.username }}
          <StatusTag
            :map="ACCOUNT_STATUS"
            :value="accountStatusOf(currentUser || {})"
            style="margin-left: 6px"
          />
        </template>
        {{
          currentUser?.deleted
            ? '该账号已停用（已删除），仅可查看当前授权信息，不能继续维护。'
            : '下方展示该账号当前拥有的授权信息并已回填表单，修改后保存；未改动字段保持原值；选择车间时以车间所属工厂为准；派工类业务角色必须归属车间。'
        }}
      </el-alert>

      <el-descriptions v-if="currentUser" :column="2" size="small" border>
        <el-descriptions-item label="工号">{{ currentUser.employeeNo || '-' }}</el-descriptions-item>
        <el-descriptions-item label="展示称呼">{{ currentUser.displayName || '-' }}</el-descriptions-item>
        <el-descriptions-item label="所属工厂">{{ factoryName(currentUser.factoryId) }}</el-descriptions-item>
        <el-descriptions-item label="所属车间">{{ workshopName(currentUser.workshopId) }}</el-descriptions-item>
        <el-descriptions-item label="可用端">
          {{ labelOf(CLIENT_SCOPE, currentUser.clientScope) }}
        </el-descriptions-item>
        <el-descriptions-item label="授权角色">
          {{ (currentUser.roleNames ?? []).join('、') || '-' }}
        </el-descriptions-item>
      </el-descriptions>

      <el-form
        ref="authorityFormRef"
        :model="authorityForm"
        :disabled="Boolean(currentUser?.deleted)"
        label-width="110px"
        style="margin-top: 12px"
      >
        <el-form-item label="工号">
          <el-input v-model="authorityForm.employeeNo" maxlength="32" placeholder="留空清空工号" />
        </el-form-item>
        <el-form-item label="展示称呼">
          <el-input v-model="authorityForm.displayName" maxlength="64" placeholder="留空清空展示称呼" />
        </el-form-item>
        <el-form-item label="所属车间">
          <el-select v-model="authorityForm.workshopId" placeholder="未归属车间" style="width: 100%">
            <el-option
              v-for="item in workshopOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="所属工厂">
          <el-select
            v-model="authorityForm.factoryId"
            :disabled="authorityForm.workshopId != null"
            placeholder="未归属工厂"
            style="width: 100%"
          >
            <el-option
              v-for="item in factoryOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="可用端">
          <el-select v-model="authorityForm.clientScope" placeholder="未设置" style="width: 100%">
            <el-option
              v-for="item in clientScopeOptions"
              :key="item.value"
              :label="item.label"
              :value="item.value"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="授权角色">
          <el-select
            v-model="authorityForm.roleIds"
            multiple
            placeholder="请选择授权角色"
            style="width: 100%"
          >
            <el-option
              v-for="role in roles"
              :key="role.roleId"
              :label="role.roleName"
              :value="role.roleId"
            />
          </el-select>
        </el-form-item>
        <el-form-item label="启用状态">
          <el-radio-group v-model="authorityForm.enabled">
            <el-radio value="true">启用</el-radio>
            <el-radio value="false">停用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="authorityVisible = false">取消</el-button>
        <el-button
          v-if="!currentUser?.deleted"
          type="primary"
          :loading="saving"
          @click="submitAuthority"
        >
          保存
        </el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="registerVisible" title="注册账号" width="460px">
      <el-form ref="registerFormRef" :model="registerForm" :rules="registerRules" label-width="90px">
        <el-form-item label="登录账号" prop="username">
          <el-input v-model="registerForm.username" maxlength="20" placeholder="3-20 位字母数字下划线" />
        </el-form-item>
        <el-form-item label="密码" prop="password">
          <el-input v-model="registerForm.password" type="password" maxlength="20" show-password />
        </el-form-item>
        <el-form-item label="邮箱" prop="email">
          <el-input v-model="registerForm.email" maxlength="100" />
        </el-form-item>
        <el-form-item label="昵称" prop="nickname">
          <el-input v-model="registerForm.nickname" maxlength="50" placeholder="可不填" />
        </el-form-item>
      </el-form>
      <el-alert type="info" :closable="false">
        注册后账号没有任何角色与车间归属，需再通过「授权维护」授权后才能登录使用。
      </el-alert>

      <template #footer>
        <el-button @click="registerVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submitRegister">注册</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { useAuthStore } from '@/stores/auth'
import { PERM } from '@/constants/permissions'
import { ACCOUNT_STATUS, CLIENT_SCOPE, accountStatusOf, labelOf, optionsOf } from '@/constants/enums'
import StatusTag from '@/components/StatusTag.vue'
import { disableUser, listRoles, queryUsers, registerUser, updateUserAuthority } from '@/api/account'
import { listFactories, listWorkshops } from '@/api/organization'
import { emptyPage } from '@/api/http'

const auth = useAuthStore()

const loading = ref(false)
const saving = ref(false)
const rows = ref([])
const total = ref(0)
const page = ref(1)
const size = ref(10)
const filters = reactive({ username: '', email: '', nickname: '' })

const factories = ref([])
const workshops = ref([])
const roles = ref([])
const lastAuthority = ref(null)

const authorityVisible = ref(false)
const currentUser = ref(null)
const authorityBaseline = ref(null)
const authorityFormRef = ref()
const authorityForm = reactive({
  employeeNo: '',
  displayName: '',
  factoryId: null,
  workshopId: null,
  clientScope: '',
  roleIds: [],
  enabled: 'true'
})

const registerVisible = ref(false)
const registerFormRef = ref()
const registerForm = reactive({ username: '', password: '', email: '', nickname: '' })

const registerRules = {
  username: [
    { required: true, message: '请填写登录账号', trigger: 'blur' },
    { min: 3, max: 20, message: '长度需在 3-20 个字符', trigger: 'blur' },
    { pattern: /^[a-zA-Z0-9_]+$/, message: '只能包含字母、数字和下划线', trigger: 'blur' }
  ],
  password: [
    { required: true, message: '请填写密码', trigger: 'blur' },
    { min: 6, max: 20, message: '长度需在 6-20 个字符', trigger: 'blur' }
  ],
  email: [
    { required: true, message: '请填写邮箱', trigger: 'blur' },
    { type: 'email', message: '邮箱格式不正确', trigger: 'blur' }
  ],
  nickname: [{ max: 50, message: '昵称不能超过 50 个字符', trigger: 'blur' }]
}

const clientScopeOptions = optionsOf(CLIENT_SCOPE)

const factoryOptions = computed(() =>
  factories.value.map((item) => ({ value: item.id, label: `${item.code} ${item.name}` }))
)

const workshopOptions = computed(() =>
  workshops.value.map((item) => ({
    value: item.id,
    label: `${factoryName(item.factoryId)} / ${item.code} ${item.name}`
  }))
)

function factoryName(id) {
  if (id == null) return '-'
  const item = factories.value.find((factory) => factory.id === id)
  return item ? `${item.code} ${item.name}` : `工厂 #${id}`
}

function workshopName(id) {
  if (id == null) return '-'
  const item = workshops.value.find((workshop) => workshop.id === id)
  return item ? `${item.code} ${item.name}` : `车间 #${id}`
}

async function reload() {
  loading.value = true
  try {
    const result = await queryUsers(
      {
        username: filters.username.trim() || undefined,
        email: filters.email.trim() || undefined,
        nickname: filters.nickname.trim() || undefined
      },
      page.value,
      size.value
    )
    const pageData = result ?? emptyPage()
    rows.value = pageData.content ?? []
    total.value = pageData.totalElements ?? 0
  } finally {
    loading.value = false
  }
}

function resetFilters() {
  filters.username = ''
  filters.email = ''
  filters.nickname = ''
  page.value = 1
  reload()
}

async function loadOptions() {
  if (auth.has(PERM.FACTORY_QUERY)) {
    factories.value = (await listFactories().catch(() => [])) ?? []
  }
  if (auth.has(PERM.WORKSHOP_QUERY)) {
    const lists = await Promise.all(
      factories.value.map((factory) => listWorkshops(factory.id).catch(() => []))
    )
    workshops.value = lists.flat()
  }
  if (auth.has(PERM.ROLE_MANAGE)) {
    roles.value = (await listRoles().catch(() => [])) ?? []
  }
}

function openAuthority(row) {
  currentUser.value = row
  // 以当前账号信息为基线回填表单；保存时只提交有改动的字段，避免无意义覆盖或触发角色校验。
  authorityBaseline.value = {
    employeeNo: row.employeeNo || '',
    displayName: row.displayName || '',
    factoryId: row.factoryId ?? null,
    workshopId: row.workshopId ?? null,
    clientScope: row.clientScope || '',
    roleIds: [...(row.roleIds ?? [])].sort((a, b) => a - b),
    enabled: row.enabled === false ? 'false' : 'true'
  }
  authorityForm.employeeNo = authorityBaseline.value.employeeNo
  authorityForm.displayName = authorityBaseline.value.displayName
  authorityForm.factoryId = authorityBaseline.value.factoryId
  authorityForm.workshopId = authorityBaseline.value.workshopId
  authorityForm.clientScope = authorityBaseline.value.clientScope
  authorityForm.roleIds = [...authorityBaseline.value.roleIds]
  authorityForm.enabled = authorityBaseline.value.enabled
  authorityVisible.value = true
}

async function submitAuthority() {
  if (!currentUser.value || !authorityBaseline.value) return
  const base = authorityBaseline.value
  if (!authorityForm.roleIds.length && base.roleIds.length) {
    ElMessage.warning('至少需要保留一个业务角色')
    return
  }

  const command = { userId: currentUser.value.id }
  const employeeNo = authorityForm.employeeNo.trim()
  const displayName = authorityForm.displayName.trim()
  if (employeeNo !== base.employeeNo) command.employeeNo = employeeNo
  if (displayName !== base.displayName) command.displayName = displayName
  if (authorityForm.workshopId != null && authorityForm.workshopId !== base.workshopId) {
    command.workshopId = authorityForm.workshopId
  } else if (
    authorityForm.workshopId == null &&
    authorityForm.factoryId != null &&
    authorityForm.factoryId !== base.factoryId
  ) {
    command.factoryId = authorityForm.factoryId
  }
  if (authorityForm.clientScope && authorityForm.clientScope !== base.clientScope) {
    command.clientScope = authorityForm.clientScope
  }
  const roleIds = [...authorityForm.roleIds].sort((a, b) => a - b)
  if (JSON.stringify(roleIds) !== JSON.stringify(base.roleIds)) command.roleIds = roleIds
  if (authorityForm.enabled !== base.enabled) command.enabled = authorityForm.enabled === 'true'

  saving.value = true
  try {
    lastAuthority.value = await updateUserAuthority(command)
    ElMessage.success('授权已保存')
    authorityVisible.value = false
    await reload()
  } finally {
    saving.value = false
  }
}

function openRegister() {
  registerForm.username = ''
  registerForm.password = ''
  registerForm.email = ''
  registerForm.nickname = ''
  registerVisible.value = true
}

async function submitRegister() {
  if (!registerFormRef.value) return
  const valid = await registerFormRef.value.validate().catch(() => false)
  if (!valid) return

  saving.value = true
  try {
    await registerUser({
      username: registerForm.username.trim(),
      password: registerForm.password,
      email: registerForm.email.trim(),
      nickname: registerForm.nickname.trim() || undefined
    })
    ElMessage.success('账号已注册，请继续授权')
    registerVisible.value = false
    await reload()
  } finally {
    saving.value = false
  }
}

async function confirmDisable(row) {
  try {
    await ElMessageBox.confirm(
      `停用账号【${row.username}】会标记为已删除且不可恢复，历史单据保留。确定继续吗？`,
      '停用并删除账号',
      { type: 'warning', confirmButtonText: '确认停用', cancelButtonText: '取消' }
    )
  } catch {
    return
  }

  saving.value = true
  try {
    await disableUser(row.id)
    ElMessage.success('账号已停用')
    await reload()
  } finally {
    saving.value = false
  }
}

onMounted(() => {
  loadOptions()
  reload()
})
</script>

<style scoped>
.account-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}
</style>
