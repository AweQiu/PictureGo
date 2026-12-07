<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Modal, message } from 'ant-design-vue'
import {
  DeleteOutlined,
  DownOutlined,
  EditOutlined,
  FileSearchOutlined,
  PlusOutlined,
  SearchOutlined,
} from '@ant-design/icons-vue'
import type { TablePaginationConfig } from 'ant-design-vue'
import { addUser, deleteUser, getUserById, listUserVOByPage, updateUser } from '../api/user'
import { listSpaceVOByPage } from '../api/space'
import { USER_ROLE, USER_ROLE_OPTIONS, USER_ROLE_TEXT } from '../constants/enums'
import { useUserStore } from '../store/user'
import { formatDateTime } from '../utils/format'
import AvatarUpload from '../components/AvatarUpload.vue'
import UserAvatar from '../components/UserAvatar.vue'
import SpaceManageModal from '../components/SpaceManageModal.vue'

const userStore = useUserStore()
const router = useRouter()

// ---------- 查询与分页 ----------
const queryForm = reactive({
  userAccount: '',
  userName: '',
  userRole: undefined as string | undefined,
})

const userList = ref<UserVO[]>([])
const loading = ref(false)
const total = ref(0)
const pagination = reactive({
  current: 1,
  pageSize: 10,
})

/** 用户 ID -> 编辑时间（UserVO 不含 updateTime，按需从 /user/get 取） */
const updateTimeMap = reactive<Record<string, string>>({})
interface UserSpaces {
  privateSpace: SpaceVO | null
  teamSpace: SpaceVO | null
}

const spaceMap = reactive<Record<string, UserSpaces>>({})

async function resolveUpdateTimes(records: UserVO[]) {
  await Promise.all(
    records.map(async (record) => {
      if (record.id in updateTimeMap) return
      try {
        const user = await getUserById(record.id)
        updateTimeMap[record.id] = user.updateTime
      } catch {
        updateTimeMap[record.id] = ''
      }
    }),
  )
}

async function resolveSpaces(records: UserVO[]) {
  await Promise.all(
    records.map(async (record) => {
      if (record.id in spaceMap) return
      try {
        const page = await listSpaceVOByPage({ userId: record.id, current: 1, pageSize: 2 })
        const spaces = page.records ?? []
        spaceMap[record.id] = {
          privateSpace: spaces.find((space) => space.spaceType === 0) ?? null,
          teamSpace: spaces.find((space) => space.spaceType === 1) ?? null,
        }
      } catch {
        spaceMap[record.id] = { privateSpace: null, teamSpace: null }
      }
    }),
  )
}

async function fetchData() {
  loading.value = true
  try {
    const page = await listUserVOByPage({
      current: pagination.current,
      pageSize: pagination.pageSize,
      userAccount: queryForm.userAccount || undefined,
      userName: queryForm.userName || undefined,
      userRole: queryForm.userRole || undefined,
    })
    const records = page.records ?? []
    userList.value = records
    total.value = Number(page.total ?? 0)
    await Promise.all([resolveUpdateTimes(records), resolveSpaces(records)])
  } catch (error) {
    message.error(error instanceof Error ? error.message : '查询用户失败')
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  pagination.current = 1
  fetchData()
}

function handleReset() {
  queryForm.userAccount = ''
  queryForm.userName = ''
  queryForm.userRole = undefined
  handleSearch()
}

function handleTableChange(pager: TablePaginationConfig) {
  pagination.current = pager.current ?? 1
  pagination.pageSize = pager.pageSize ?? 10
  fetchData()
}

onMounted(fetchData)

// ---------- 表格 ----------
const columns = [
  { title: 'ID', dataIndex: 'id', key: 'id', width: 140, ellipsis: true },
  { title: '账号', dataIndex: 'userAccount', key: 'userAccount', width: 130, ellipsis: true },
  { title: '用户名', dataIndex: 'userName', key: 'userName', width: 130, ellipsis: true },
  { title: '头像', dataIndex: 'userAvatar', key: 'userAvatar', width: 80 },
  { title: '角色', dataIndex: 'userRole', key: 'userRole', width: 100 },
  { title: '创建时间', dataIndex: 'createTime', key: 'createTime', width: 170 },
  { title: '编辑时间', key: 'updateTime', width: 170 },
  { title: '空间', key: 'space', width: 160, ellipsis: true },
  { title: '操作', key: 'action', width: 210, fixed: 'right' as const },
]

const roleColorMap: Record<string, string> = {
  [USER_ROLE.SUPERADMIN]: 'red',
  [USER_ROLE.ADMIN]: 'blue',
  [USER_ROLE.USER]: 'default',
}

// ---------- 详情浮窗 ----------
const detailVisible = ref(false)
const detailUser = ref<UserVO | null>(null)

function openDetail(record: UserVO) {
  detailUser.value = record
  detailVisible.value = true
}

// ---------- 空间详情 / 编辑 / 删除 ----------
const spaceDetailVisible = ref(false)
const selectedSpace = ref<SpaceVO | null>(null)

function openSpaceDetail(record: UserVO, spaceType: 0 | 1) {
  const spaces = spaceMap[record.id]
  const space = spaceType === 0 ? spaces?.privateSpace : spaces?.teamSpace
  if (!space) return
  selectedSpace.value = space
  spaceDetailVisible.value = true
}

function handleSpaceSaved(space: SpaceVO) {
  const spaces = spaceMap[space.userId]
  if (spaces) {
    if (space.spaceType === 0) spaces.privateSpace = space
    else spaces.teamSpace = space
  }
  selectedSpace.value = space
}

function handleSpaceDeleted(space: SpaceVO) {
  const spaces = spaceMap[space.userId]
  if (spaces) {
    if (space.spaceType === 0) spaces.privateSpace = null
    else spaces.teamSpace = null
  }
  selectedSpace.value = null
}

// ---------- 新增 / 编辑 ----------
const editVisible = ref(false)
const editLoading = ref(false)
const dialogMode = ref<'add' | 'edit'>('add')
const editingId = ref<string | null>(null)
const editForm = reactive({
  userAccount: '',
  userName: '',
  userAvatar: '',
  userProfile: '',
  userRole: USER_ROLE.USER as string,
})

const dialogTitle = computed(() =>
  dialogMode.value === 'add' ? '新增用户' : '编辑用户',
)

function openAdd() {
  dialogMode.value = 'add'
  editingId.value = null
  Object.assign(editForm, {
    userAccount: '',
    userName: '',
    userAvatar: '',
    userProfile: '',
    userRole: USER_ROLE.USER,
  })
  editVisible.value = true
}

function openEdit(record: UserVO) {
  dialogMode.value = 'edit'
  editingId.value = record.id
  // 后端可能返回 null，统一归一化为字符串，避免提交时对 null 调用 trim
  Object.assign(editForm, {
    userAccount: record.userAccount ?? '',
    userName: record.userName ?? '',
    userAvatar: record.userAvatar ?? '',
    userProfile: record.userProfile ?? '',
    userRole: record.userRole,
  })
  editVisible.value = true
}

/** 归一化输入：null/undefined 视为空字符串 */
function toText(value: string | null | undefined): string {
  return (value ?? '').trim()
}

async function handleDialogSubmit() {
  const userAccount = toText(editForm.userAccount)
  if (!userAccount) {
    message.warning('账号不能为空')
    return
  }
  if (!editForm.userRole) {
    message.warning('请选择角色')
    return
  }
  // 用户名、简介选填；留空即清空原内容（后端接受空字符串）
  const payload = {
    userAccount,
    userName: toText(editForm.userName),
    userAvatar: editForm.userAvatar ?? '',
    userProfile: toText(editForm.userProfile),
    userRole: editForm.userRole,
  }
  editLoading.value = true
  try {
    if (dialogMode.value === 'add') {
      await addUser(payload)
      message.success('新增用户成功')
    } else {
      await updateUser({ id: editingId.value!, ...payload })
      message.success('用户信息已更新')
    }
    editVisible.value = false
    // 编辑会刷新 updateTime，清掉缓存以便重新拉取
    if (editingId.value) delete updateTimeMap[editingId.value]
    fetchData()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存失败')
  } finally {
    editLoading.value = false
  }
}

// ---------- 创建空间 ----------
function openCreateSpace(record: UserVO) {
  router.push({ name: 'spaceCreate', query: { userId: record.id } })
}

// ---------- 删除 ----------
function confirmDelete(record: UserVO) {
  Modal.confirm({
    title: '删除用户',
    content: `确定删除用户「${record.userName || record.userAccount}」吗？`,
    okText: '确定',
    cancelText: '取消',
    onOk: () => handleDelete(record),
  })
}

async function handleDelete(record: UserVO) {
  try {
    await deleteUser({ id: record.id })
    message.success(`已删除用户「${record.userName}」`)
    delete updateTimeMap[record.id]
    if (userList.value.length === 1 && pagination.current > 1) {
      pagination.current -= 1
    }
    fetchData()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '删除失败')
  }
}
</script>

<template>
  <a-card :bordered="false" title="用户管理" class="user-manage-card">
    <div class="toolbar">
      <a-input
        v-model:value="queryForm.userAccount"
        class="toolbar-item"
        placeholder="搜索账号"
        allow-clear
        @press-enter="handleSearch"
      >
        <template #prefix>
          <SearchOutlined />
        </template>
      </a-input>
      <a-input
        v-model:value="queryForm.userName"
        class="toolbar-item"
        placeholder="搜索用户名"
        allow-clear
        @press-enter="handleSearch"
      >
        <template #prefix>
          <SearchOutlined />
        </template>
      </a-input>
      <a-select
        v-model:value="queryForm.userRole"
        class="toolbar-role"
        placeholder="按角色筛选"
        allow-clear
        :options="USER_ROLE_OPTIONS"
      />
      <a-button type="primary" @click="handleSearch">搜索</a-button>
      <a-button @click="handleReset">重置</a-button>
      <a-button type="primary" class="toolbar-add" @click="openAdd">
        <template #icon><PlusOutlined /></template>
        新增用户
      </a-button>
    </div>

    <a-table
      :columns="columns"
      :data-source="userList"
      :loading="loading"
      :pagination="{
        current: pagination.current,
        pageSize: pagination.pageSize,
        total,
        showSizeChanger: true,
        pageSizeOptions: ['10', '20', '50'],
        showTotal: (count: number) => `共 ${count} 条`,
      }"
      :scroll="{ x: 1290 }"
      row-key="id"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'userAvatar'">
          <UserAvatar :src="record.userAvatar" :size="40" />
        </template>
        <template v-else-if="column.key === 'userRole'">
          <a-tag :color="roleColorMap[record.userRole] ?? 'default'">
            {{ USER_ROLE_TEXT[record.userRole] ?? record.userRole }}
          </a-tag>
        </template>
        <template v-else-if="column.key === 'createTime'">
          <span>{{ formatDateTime(record.createTime) }}</span>
        </template>
        <template v-else-if="column.key === 'updateTime'">
          <span>{{ formatDateTime(updateTimeMap[record.id]) }}</span>
        </template>
        <template v-else-if="column.key === 'space'">
          <a-space :size="0">
            <a-button
              type="link"
              size="small"
              :disabled="!spaceMap[record.id]?.privateSpace"
              @click="openSpaceDetail(record, 0)"
            >
              私有
            </a-button>
            <a-button
              type="link"
              size="small"
              :disabled="!spaceMap[record.id]?.teamSpace"
              @click="openSpaceDetail(record, 1)"
            >
              团队
            </a-button>
          </a-space>
        </template>
        <template v-else-if="column.key === 'action'">
          <a-space :size="0">
            <a-button type="link" size="small" @click="openDetail(record)">
              <template #icon><FileSearchOutlined /></template>
              详情
            </a-button>
            <a-dropdown :trigger="['click']">
              <a-button type="link" size="small">
                更多
                <DownOutlined style="font-size: 10px" />
              </a-button>
              <template #overlay>
                <a-menu>
                  <a-menu-item key="edit" @click="openEdit(record)">
                    <EditOutlined />
                    编辑
                  </a-menu-item>
                  <a-menu-item key="createSpace" @click="openCreateSpace(record)">
                    <PlusOutlined />
                    创建空间
                  </a-menu-item>
                  <a-menu-item
                    key="delete"
                    danger
                    :disabled="record.id === userStore.loginUser?.id"
                    @click="confirmDelete(record)"
                  >
                    <DeleteOutlined />
                    删除
                  </a-menu-item>
                </a-menu>
              </template>
            </a-dropdown>
          </a-space>
        </template>
      </template>
    </a-table>
  </a-card>

  <a-modal
    v-model:open="detailVisible"
    title="用户详情"
    :footer="null"
    width="480px"
    centered
  >
    <div v-if="detailUser" class="detail-body">
      <div class="detail-avatar">
        <UserAvatar :src="detailUser.userAvatar" :size="72" />
        <div class="detail-name">{{ detailUser.userName || detailUser.userAccount }}</div>
        <a-tag :color="roleColorMap[detailUser.userRole] ?? 'default'">
          {{ USER_ROLE_TEXT[detailUser.userRole] ?? detailUser.userRole }}
        </a-tag>
      </div>
      <a-descriptions :column="1" size="small" bordered>
        <a-descriptions-item label="用户 ID">{{ detailUser.id }}</a-descriptions-item>
        <a-descriptions-item label="账号">{{ detailUser.userAccount }}</a-descriptions-item>
        <a-descriptions-item label="用户名">
          {{ detailUser.userName || '—' }}
        </a-descriptions-item>
        <a-descriptions-item label="简介">
          {{ detailUser.userProfile || '—' }}
        </a-descriptions-item>
        <a-descriptions-item label="创建时间">
          {{ formatDateTime(detailUser.createTime) }}
        </a-descriptions-item>
        <a-descriptions-item label="编辑时间">
          {{ formatDateTime(updateTimeMap[detailUser.id]) }}
        </a-descriptions-item>
      </a-descriptions>
    </div>
  </a-modal>

  <a-modal
    v-model:open="editVisible"
    :title="dialogTitle"
    ok-text="保存"
    cancel-text="取消"
    :confirm-loading="editLoading"
    centered
    @ok="handleDialogSubmit"
  >
    <a-form layout="vertical" class="edit-form">
      <a-form-item label="头像">
        <AvatarUpload v-model:value="editForm.userAvatar" />
      </a-form-item>
      <a-form-item label="账号" required>
        <a-input v-model:value="editForm.userAccount" placeholder="请输入账号" />
      </a-form-item>
      <a-form-item label="用户名">
        <a-input
          v-model:value="editForm.userName"
          :placeholder="dialogMode === 'add' ? '选填，默认为账号' : '选填，留空则清空用户名'"
        />
      </a-form-item>
      <a-form-item label="简介">
        <a-textarea
          v-model:value="editForm.userProfile"
          placeholder="选填，留空即清空简介"
          :rows="3"
          :maxlength="100"
          show-count
        />
      </a-form-item>
      <a-form-item label="角色" required>
        <a-select v-model:value="editForm.userRole" :options="USER_ROLE_OPTIONS" />
      </a-form-item>
    </a-form>
  </a-modal>

  <SpaceManageModal
    v-model:open="spaceDetailVisible"
    :space="selectedSpace"
    @saved="handleSpaceSaved"
    @deleted="handleSpaceDeleted"
  />
</template>

<style scoped>
.user-manage-card {
  border-radius: 12px;
}

.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}

.toolbar-item {
  width: 200px;
}

.toolbar-role {
  width: 160px;
}

.toolbar-add {
  margin-left: auto;
}

.detail-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.detail-avatar {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 8px;
}

.detail-name {
  font-size: 16px;
  font-weight: 600;
  color: #1f2d3d;
}
</style>
