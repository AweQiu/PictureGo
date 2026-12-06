<script setup lang="ts">
import { computed, h, onMounted, provide, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message, type MenuProps } from 'ant-design-vue'
import {
  DatabaseOutlined,
  PictureOutlined,
  PlusOutlined,
  TeamOutlined,
} from '@ant-design/icons-vue'
import { addSpace } from '../api/space'
import { listMyTeamSpace } from '../api/spaceUser'
import { useUserStore } from '../store/user'

type MenuItem = NonNullable<NonNullable<MenuProps['items']>[number]>

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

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

const menuItems = computed(() => {
  const teamChildren: MenuItem[] = joinedTeams.value.map((item) => ({
    key: `team:${item.spaceId}`,
    label: `${item.space.spaceName}（${spaceRoleNames[item.spaceRole]}）`,
  }))
  if (teamLoading.value) {
    teamChildren.push({ key: 'teamLoading', label: '团队加载中...', disabled: true })
  }
  if (!hasOwnTeam.value) {
    teamChildren.push({
      key: 'createTeam',
      label: teamCreating.value ? '创建中...' : '创建团队',
      icon: () => h(PlusOutlined),
      disabled: teamCreating.value || teamLoading.value,
    })
  }
  return [
    { key: 'picturePublic', label: '公共图库', icon: () => h(PictureOutlined) },
    { key: 'mySpace', label: '我的空间', icon: () => h(DatabaseOutlined) },
    {
      key: 'myTeam',
      label: '我的团队',
      icon: () => h(TeamOutlined),
      children: teamChildren,
    },
  ]
})

const selectedKeys = computed(() => {
  if (route.name === 'teamSpace') return [`team:${String(route.params.id)}`]
  return [route.name === 'mySpace' ? 'mySpace' : 'picturePublic']
})
const openKeys = ref<string[]>(route.name === 'teamSpace' ? ['myTeam'] : [])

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

provide('refreshTeamSpaces', fetchTeams)

onMounted(fetchTeams)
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
        公共图库：管理你发布到公共图库的图片；我的空间：管理私有空间内的图片；我的团队：查看已加入的团队空间。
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
  flex: 0 0 200px;
  width: 200px;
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
