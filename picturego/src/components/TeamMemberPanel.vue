<script setup lang="ts">
import { onMounted, ref } from 'vue'
import { Modal, message } from 'ant-design-vue'
import { UserAddOutlined } from '@ant-design/icons-vue'
import { addSpaceUser, deleteSpaceUser, editSpaceUser, listSpaceUser } from '../api/spaceUser'
import { formatDateTime } from '../utils/format'
import UserAvatar from './UserAvatar.vue'

const props = defineProps<{
  spaceId: string
}>()

const memberList = ref<SpaceUserVO[]>([])
const loading = ref(false)
const inviteVisible = ref(false)
const inviteLoading = ref(false)
const inviteUserId = ref('')
const inviteError = ref('')
const editVisible = ref(false)
const editLoading = ref(false)
const editingMember = ref<SpaceUserVO | null>(null)
const editingRole = ref<'viewer' | 'editor'>('viewer')

const roleText: Record<SpaceRole, string> = {
  viewer: '浏览者',
  editor: '编辑者',
  admin: '管理员',
}
const roleColor: Record<SpaceRole, string> = {
  viewer: 'default',
  editor: 'green',
  admin: 'gold',
}

const columns = [
  { title: '成员', key: 'user', width: 240 },
  { title: '账号', key: 'userAccount', ellipsis: true },
  { title: '空间角色', key: 'spaceRole', width: 120 },
  { title: '加入时间', key: 'createTime', width: 180 },
  { title: '操作', key: 'action', width: 150, fixed: 'right' as const },
]

async function fetchMembers() {
  loading.value = true
  try {
    memberList.value = (await listSpaceUser({ spaceId: props.spaceId })) ?? []
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载空间成员失败')
  } finally {
    loading.value = false
  }
}

function openInvite() {
  inviteUserId.value = ''
  inviteError.value = ''
  inviteVisible.value = true
}

async function handleInviteSubmit() {
  if (inviteLoading.value) return
  const userId = inviteUserId.value.trim()
  inviteError.value = !userId
    ? '请输入用户 ID'
    : /^[1-9]\d*$/.test(userId)
      ? ''
      : '请输入有效的用户 ID'
  if (inviteError.value) return
  inviteLoading.value = true
  try {
    await addSpaceUser({
      spaceId: props.spaceId,
      userId,
      spaceRole: 'viewer',
    })
    message.success('邀请成功，用户已以浏览者身份加入团队')
    inviteVisible.value = false
    await fetchMembers()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '邀请用户失败')
  } finally {
    inviteLoading.value = false
  }
}

function openEdit(member: SpaceUserVO) {
  if (member.spaceRole === 'admin') return
  editingMember.value = member
  editingRole.value = member.spaceRole
  editVisible.value = true
}

async function handleEditSubmit() {
  const member = editingMember.value
  if (!member) return
  editLoading.value = true
  try {
    await editSpaceUser({ id: member.id, spaceRole: editingRole.value })
    message.success('空间角色已更新')
    editVisible.value = false
    await fetchMembers()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '修改空间角色失败')
  } finally {
    editLoading.value = false
  }
}

function confirmRemove(member: SpaceUserVO) {
  const name = member.user?.userName || member.user?.userAccount || '该成员'
  Modal.confirm({
    title: '移除空间成员',
    content: `确定将「${name}」移出团队吗？仅移除空间成员关系，不会删除用户账号。`,
    okText: '确定移除',
    okButtonProps: { danger: true },
    cancelText: '取消',
    onOk: async () => {
      try {
        await deleteSpaceUser({ id: member.id })
        message.success('成员已移出团队')
        await fetchMembers()
      } catch (error) {
        message.error(error instanceof Error ? error.message : '移除成员失败')
        throw error
      }
    },
  })
}

onMounted(fetchMembers)
</script>

<template>
  <div class="member-toolbar">
    <div>
      <div class="member-title">空间成员</div>
      <div class="member-subtitle">共 {{ memberList.length }} 名成员</div>
    </div>
    <a-button type="primary" @click="openInvite">
      <template #icon><UserAddOutlined /></template>
      邀请用户
    </a-button>
  </div>

  <a-table
    :columns="columns"
    :data-source="memberList"
    :loading="loading"
    :pagination="false"
    :scroll="{ x: 760 }"
    row-key="id"
  >
    <template #bodyCell="{ column, record }">
      <template v-if="column.key === 'user'">
        <div class="member-user">
          <UserAvatar :src="record.user?.userAvatar" :size="40" />
          <div class="member-user-text">
            <div class="member-name">
              {{ record.user?.userName || record.user?.userAccount || '未知用户' }}
            </div>
            <div class="member-id">ID：{{ record.userId }}</div>
          </div>
        </div>
      </template>
      <template v-else-if="column.key === 'userAccount'">
        {{ record.user?.userAccount || '—' }}
      </template>
      <template v-else-if="column.key === 'spaceRole'">
        <a-tag :color="roleColor[record.spaceRole as SpaceRole]">
          {{ roleText[record.spaceRole as SpaceRole] || record.spaceRole }}
        </a-tag>
      </template>
      <template v-else-if="column.key === 'createTime'">
        {{ formatDateTime(record.createTime) }}
      </template>
      <template v-else-if="column.key === 'action'">
        <a-space v-if="record.spaceRole !== 'admin'">
          <a-button type="link" size="small" @click="openEdit(record)">编辑角色</a-button>
          <a-button type="link" size="small" danger @click="confirmRemove(record)">移除</a-button>
        </a-space>
        <span v-else class="admin-hint">团队创建者</span>
      </template>
    </template>
    <template #emptyText>
      <a-empty description="暂无空间成员" />
    </template>
  </a-table>

  <a-modal
    v-model:open="inviteVisible"
    title="邀请用户"
    ok-text="确认邀请"
    cancel-text="取消"
    :confirm-loading="inviteLoading"
    centered
    @ok="handleInviteSubmit"
  >
    <a-form layout="vertical">
      <a-form-item
        label="用户 ID"
        required
        :validate-status="inviteError ? 'error' : ''"
        :help="inviteError"
      >
        <a-input
          v-model:value="inviteUserId"
          placeholder="请输入要邀请的用户 ID"
          allow-clear
          @input="inviteError = ''"
          @press-enter="handleInviteSubmit"
        />
      </a-form-item>
      <a-form-item label="空间角色" extra="用户将以浏览者身份加入当前团队空间，仅可查看图片。">
        <a-input value="浏览者（viewer）" disabled />
      </a-form-item>
    </a-form>
  </a-modal>

  <a-modal
    v-model:open="editVisible"
    title="编辑空间角色"
    ok-text="保存"
    cancel-text="取消"
    :confirm-loading="editLoading"
    centered
    @ok="handleEditSubmit"
  >
    <a-form v-if="editingMember" layout="vertical">
      <a-form-item label="成员">
        <a-input
          :value="editingMember.user?.userName || editingMember.user?.userAccount"
          disabled
        />
      </a-form-item>
      <a-form-item label="空间角色" extra="仅可设置为编辑者或浏览者，团队创建者保持管理员角色。">
        <a-radio-group v-model:value="editingRole">
          <a-radio value="editor">编辑者（可管理图片）</a-radio>
          <a-radio value="viewer">浏览者（仅查看图片）</a-radio>
        </a-radio-group>
      </a-form-item>
    </a-form>
  </a-modal>
</template>

<style scoped>
.member-toolbar {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 20px;
}

.member-title {
  font-size: 16px;
  font-weight: 600;
  color: #1f2d3d;
}

.member-subtitle {
  margin-top: 4px;
  font-size: 12px;
  color: #8c8c8c;
}

.member-user {
  display: flex;
  align-items: center;
  gap: 12px;
  min-width: 0;
}

.member-user-text {
  min-width: 0;
}

.member-name {
  overflow: hidden;
  font-weight: 500;
  color: #1f2d3d;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.member-id {
  overflow: hidden;
  margin-top: 2px;
  font-size: 12px;
  color: #8c8c8c;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.admin-hint {
  font-size: 12px;
  color: #8c8c8c;
}
</style>
