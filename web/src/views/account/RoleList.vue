<template>
  <div class="gig-page">
    <el-card shadow="never">
      <template #header>
        <div class="role-header">
          <span class="gig-section-title">角色与权限</span>
          <el-button type="primary" @click="openCreate">新增角色</el-button>
        </div>
      </template>

      <el-alert type="info" :closable="false" style="margin-bottom: 12px">
        权限清单来自后端种子脚本 seed-rbac.sql 的固定权限标识；后端新增权限后需同步
        <code>src/constants/permissions.js</code>，否则这里选不到新权限。
        超级管理员（10000）不允许修改或删除，实际权限仍以服务端每次请求校验为准。
      </el-alert>

      <el-table v-loading="loading" :data="roles" border size="small" empty-text="暂无角色">
        <el-table-column prop="roleId" label="角色标识" width="100" />
        <el-table-column prop="roleName" label="角色名称" width="160" />
        <el-table-column label="权限数" width="90">
          <template #default="{ row }">{{ (row.permissions ?? []).length }}</template>
        </el-table-column>
        <el-table-column label="已授权权限" min-width="320">
          <template #default="{ row }">
            <div class="perm-cell">
              <el-tag
                v-for="perm in sortedPermissions(row)"
                :key="perm.permissionId"
                size="small"
                type="info"
                class="perm-tag"
              >
                {{ perm.permissionName || PERM_LABEL[perm.permissionId] || perm.permissionId }}
              </el-tag>
              <span v-if="!(row.permissions ?? []).length" class="gig-muted">未授权任何权限</span>
            </div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="140" fixed="right">
          <template #default="{ row }">
            <template v-if="row.roleId !== ADMIN_ROLE_ID">
              <el-button link type="primary" @click="openEdit(row)">编辑</el-button>
              <el-button link type="danger" @click="confirmDelete(row)">删除</el-button>
            </template>
            <span v-else class="gig-muted">系统内置</span>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialogVisible" :title="editing ? '编辑角色' : '新增角色'" width="720px">
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="角色名称" prop="roleName">
          <el-input v-model="form.roleName" maxlength="50" placeholder="例如：产线班长" />
        </el-form-item>
        <el-form-item label="权限">
          <div class="perm-groups">
            <div v-for="group in permissionGroups" :key="group.label" class="perm-group">
              <div class="perm-group-head">
                <span>{{ group.label }}</span>
                <el-button link type="primary" size="small" @click="toggleGroup(group, true)">
                  全选
                </el-button>
                <el-button link type="info" size="small" @click="toggleGroup(group, false)">
                  清空
                </el-button>
              </div>
              <el-checkbox-group v-model="form.permissionIds">
                <el-checkbox
                  v-for="perm in group.permissions"
                  :key="perm.id"
                  :value="perm.id"
                >
                  {{ perm.label }}
                </el-checkbox>
              </el-checkbox-group>
            </div>
          </div>
        </el-form-item>
      </el-form>

      <template #footer>
        <el-button @click="dialogVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="submit">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, onMounted, reactive, ref } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { createRole, deleteRole, listRoles, updateRole } from '@/api/account'
import { PERM, PERM_LABEL } from '@/constants/permissions'

const ADMIN_ROLE_ID = 10000

const loading = ref(false)
const saving = ref(false)
const roles = ref([])

const dialogVisible = ref(false)
const editing = ref(false)
const formRef = ref()
const form = reactive({ roleId: null, roleName: '', permissionIds: [] })

const rules = {
  roleName: [{ required: true, message: '请填写角色名称', trigger: 'blur' }]
}

function groupLabelOf(id) {
  if (id < 100020) return '基础资料查询与账号'
  if (id < 100100) return '基础资料维护'
  if (id < 100200) return '调试线'
  if (id < 100300) return '维修线'
  if (id < 100400) return '采购支线'
  if (id < 100500) return '附件'
  return '消息、待办与审计'
}

const permissionGroups = computed(() => {
  const groups = new Map()
  for (const id of Object.values(PERM)) {
    const label = groupLabelOf(id)
    if (!groups.has(label)) groups.set(label, [])
    groups.get(label).push({ id, label: `${PERM_LABEL[id] ?? id}（${id}）` })
  }
  return [...groups.entries()].map(([label, permissions]) => ({
    label,
    permissions: permissions.sort((a, b) => a.id - b.id)
  }))
})

function sortedPermissions(row) {
  return [...(row.permissions ?? [])].sort((a, b) => a.permissionId - b.permissionId)
}

async function reload() {
  loading.value = true
  try {
    roles.value = (await listRoles()) ?? []
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editing.value = false
  form.roleId = null
  form.roleName = ''
  form.permissionIds = []
  dialogVisible.value = true
}

function openEdit(row) {
  editing.value = true
  form.roleId = row.roleId
  form.roleName = row.roleName
  form.permissionIds = (row.permissions ?? []).map((perm) => perm.permissionId)
  dialogVisible.value = true
}

function toggleGroup(group, checked) {
  const ids = group.permissions.map((perm) => perm.id)
  if (checked) {
    form.permissionIds = [...new Set([...form.permissionIds, ...ids])]
    return
  }
  form.permissionIds = form.permissionIds.filter((id) => !ids.includes(id))
}

async function submit() {
  if (!formRef.value) return
  const valid = await formRef.value.validate().catch(() => false)
  if (!valid) return

  const data = {
    // 后端要求新增时角色标识为空。
    roleId: editing.value ? form.roleId : null,
    roleName: form.roleName.trim(),
    permissions: form.permissionIds.map((id) => ({
      permissionId: id,
      permissionName: PERM_LABEL[id] ?? String(id)
    }))
  }

  saving.value = true
  try {
    if (editing.value) {
      await updateRole(data)
    } else {
      await createRole(data)
    }
    ElMessage.success('保存成功')
    dialogVisible.value = false
    await reload()
  } finally {
    saving.value = false
  }
}

async function confirmDelete(row) {
  try {
    await ElMessageBox.confirm(
      `删除角色【${row.roleName}】后，已授权该角色的账号将失去对应权限。确定继续吗？`,
      '删除角色',
      { type: 'warning', confirmButtonText: '确认删除', cancelButtonText: '取消' }
    )
  } catch {
    return
  }

  saving.value = true
  try {
    await deleteRole(row.roleId)
    ElMessage.success('角色已删除')
    await reload()
  } finally {
    saving.value = false
  }
}

onMounted(reload)
</script>

<style scoped>
.role-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
}

.perm-cell {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  max-height: 110px;
  overflow-y: auto;
}

.perm-tag {
  margin: 0;
}

.perm-groups {
  width: 100%;
  max-height: 420px;
  overflow-y: auto;
  border: 1px solid var(--gig-border);
  border-radius: 6px;
  padding: 8px 12px;
}

.perm-group + .perm-group {
  margin-top: 10px;
  padding-top: 10px;
  border-top: 1px dashed var(--gig-border);
}

.perm-group-head {
  display: flex;
  align-items: center;
  gap: 8px;
  font-weight: 600;
  margin-bottom: 4px;
}
</style>
