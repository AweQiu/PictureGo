<script setup lang="ts">
import { computed, h, onMounted, provide, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Card, message, type MenuProps } from 'ant-design-vue'
import { DatabaseOutlined, PictureOutlined, PlusOutlined } from '@ant-design/icons-vue'
import { addSpace, listSpaceVOByPage } from '../api/space'
import { listMyTeamSpace } from '../api/spaceUser'
import { useUserStore } from '../store/user'

type MenuItem = NonNullable<NonNullable<MenuProps['items']>[number]>
type SpaceKind = 'private' | 'team'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const privateSpace = ref<SpaceVO | null>(null)
const teamList = ref<SpaceUserVO[]>([])
const teamLoading = ref(false)
const teamCreating = ref(false)

const spaceRoleNames: Record<SpaceUserVO['spaceRole'], string> = {
  viewer: '浏览者',
  editor: '编辑者',
  admin: '管理员',
}

const joinedTeams = computed(() =>
  teamList.value.filter((item) => item.space?.spaceType === 1),
)
const hasOwnTeam = computed(() =>
  joinedTeams.value.some(
    (item) => String(item.space.userId) === String(userStore.loginUser?.id),
  ),
)

function renderSpaceCard(name: string, kind: SpaceKind, role?: SpaceUserVO['spaceRole']) {
  const roleName = kind === 'team' && role ? spaceRoleNames[role] : ''
  return h(
    Card,
    {
      class: `space-menu-card space-menu-card--${kind}`,
      size: 'small',
      bordered: true,
    },
    {
      title: () => h('span', { class: 'space-card-name', title: name }, name),
      default: () =>
        h('div', { class: 'space-card-meta' }, [
          h(
            'span',
            { class: `space-type-tag space-type-tag--${kind}` },
            kind === 'private' ? '私人' : '团队',
          ),
          h('span', { class: 'space-card-role' }, roleName),
        ]),
    },
  )
}

const menuItems = computed(() => {
  const spaceChildren: MenuItem[] = [
    {
      key: 'mySpace',
      class: 'space-menu-entry',
      label: renderSpaceCard(privateSpace.value?.spaceName || '我的空间', 'private'),
    },
    ...joinedTeams.value.map((item) => ({
      key: `team:${item.spaceId}`,
      class: 'space-menu-entry',
      label: renderSpaceCard(item.space.spaceName || '团队空间', 'team', item.spaceRole),
    })),
  ]
  if (teamLoading.value) {
    spaceChildren.push({ key: 'teamLoading', label: '团队加载中...', disabled: true })
  }
  if (!hasOwnTeam.value) {
    spaceChildren.push({
      key: 'createTeam',
      label: teamCreating.value ? '创建中...' : '创建团队',
      icon: () => h(PlusOutlined),
      disabled: teamCreating.value || teamLoading.value,
    })
  }
  return [
    { key: 'picturePublic', label: '公共图库', icon: () => h(PictureOutlined) },
    {
      key: 'mySpaces',
      label: '我的空间',
      icon: () => h(DatabaseOutlined),
      children: spaceChildren,
    },
  ]
})

const selectedKeys = computed(() => {
  if (route.name === 'teamSpace') return [`team:${String(route.params.id)}`]
  return [route.name === 'mySpace' ? 'mySpace' : 'picturePublic']
})
const openKeys = ref<string[]>(
  route.name === 'mySpace' || route.name === 'teamSpace' ? ['mySpaces'] : [],
)

watch(
  () => route.name,
  (routeName) => {
    if (
      (routeName === 'mySpace' || routeName === 'teamSpace') &&
      !openKeys.value.includes('mySpaces')
    ) {
      openKeys.value = [...openKeys.value, 'mySpaces']
    }
  },
)

async function fetchPrivateSpace() {
  const userId = userStore.loginUser?.id
  if (!userId) {
    privateSpace.value = null
    return
  }
  try {
    const page = await listSpaceVOByPage({
      userId,
      spaceType: 0,
      current: 1,
      pageSize: 1,
    })
    privateSpace.value = page.records?.[0] ?? null
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载私人空间失败')
  }
}

async function fetchTeams() {
  teamLoading.value = true
  try {
    teamList.value = (await listMyTeamSpace()) ?? []
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载团队空间失败')
  } finally {
    teamLoading.value = false
  }
}

async function fetchSpaces() {
  await Promise.all([fetchPrivateSpace(), fetchTeams()])
}

async function createTeam() {
  if (teamCreating.value) return
  teamCreating.value = true
  try {
    await addSpace({ spaceType: 1 })
    message.success('团队空间创建成功，你已成为该团队的管理员')
    await fetchTeams()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '创建团队空间失败')
  } finally {
    teamCreating.value = false
  }
}

function handleMenuClick({ key }: { key: string }) {
  if (key === 'createTeam') {
    createTeam()
    return
  }
  if (key.startsWith('team:')) {
    router.push({ name: 'teamSpace', params: { id: key.slice(5) } })
    return
  }
  if (key === 'teamLoading') return
  if (route.name !== key) {
    router.push({ name: key })
  }
}

provide('refreshSpaces', fetchSpaces)

onMounted(fetchSpaces)
</script>

<template>
  <div class="manage-shell">
    <aside class="manage-sider">
      <div class="sider-title">图片管理</div>
      <a-menu
        mode="inline"
        class="sider-menu"
        :selected-keys="selectedKeys"
        v-model:open-keys="openKeys"
        :items="menuItems"
        @click="handleMenuClick"
      />
      <p class="sider-hint">
        公共图库：管理你发布到公共图库的图片；<br>我的空间：管理你的私人空间和已加入的团队空间。
      </p>
    </aside>
    <section class="manage-main">
      <router-view />
    </section>
  </div>
</template>

<style scoped>
.manage-shell {
  display: flex;
  align-items: flex-start;
  gap: 16px;
}

.manage-sider {
  position: sticky;
  top: 88px;
  flex: 0 0 240px;
  width: 240px;
  padding: 8px 8px 12px;
  background: #fff;
  border-radius: 12px;
}

.sider-title {
  padding: 12px 12px 8px;
  font-size: 15px;
  font-weight: 600;
  color: #1f2d3d;
}

.sider-menu {
  border-inline-end: none;
}

:deep(.ant-menu-item.space-menu-entry) {
  height: auto;
  min-height: 0;
  margin: 6px 0;
  padding: 0 !important;
  line-height: normal;
  background: transparent;
}

:deep(.ant-menu-item.space-menu-entry::after) {
  display: none;
}

:deep(.ant-menu-item.space-menu-entry:hover),
:deep(.ant-menu-item.space-menu-entry.ant-menu-item-selected) {
  background: transparent;
}

:deep(.ant-menu-item.space-menu-entry .ant-menu-title-content) {
  width: 100%;
  margin: 0;
}

:deep(.space-menu-card) {
  width: 100%;
  overflow: hidden;
  border-color: #e5e6eb;
  border-left-width: 3px;
  border-radius: 8px;
  background: #fff;
}

:deep(.space-menu-card--private) {
  border-left-color: #1677ff;
}

:deep(.space-menu-card--team) {
  border-left-color: #08979c;
}

:deep(.ant-menu-item-selected .space-menu-card--private) {
  border-color: #1677ff;
  background: #f0f7ff;
}

:deep(.ant-menu-item-selected .space-menu-card--team) {
  border-color: #08979c;
  background: #f0fffd;
}

:deep(.space-menu-card > .ant-card-head) {
  min-height: 36px;
  padding: 0 10px;
  background: transparent;
}

:deep(.space-menu-card > .ant-card-head .ant-card-head-title) {
  padding: 8px 0;
  font-size: 13px;
  line-height: 20px;
}

:deep(.space-card-name) {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

:deep(.space-menu-card > .ant-card-body) {
  padding: 8px 10px;
}

:deep(.space-card-meta) {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  min-height: 18px;
}

:deep(.space-card-role) {
  color: #595959;
  font-size: 12px;
  line-height: 18px;
}

:deep(.space-type-tag) {
  flex: none;
  padding: 0 4px;
  border-radius: 4px;
  font-size: 11px;
  line-height: 18px;
}

:deep(.space-type-tag--private) {
  color: #1677ff;
  background: #e6f4ff;
}

:deep(.space-type-tag--team) {
  color: #08979c;
  background: #e6fffb;
}

.sider-hint {
  margin: 12px 12px 0;
  font-size: 12px;
  line-height: 18px;
  color: #8c8c8c;
}

.manage-main {
  flex: 1;
  min-width: 0;
}

@media (max-width: 900px) {
  .manage-shell {
    flex-direction: column;
  }

  .manage-sider {
    position: static;
    flex: none;
    width: 100%;
  }

  .sider-hint {
    display: none;
  }
}
</style>
