<script setup lang="ts">
import { onMounted, ref } from 'vue'
import PictureUploadPanel from '../components/PictureUploadPanel.vue'
import { listSpaceVOByPage } from '../api/space'
import { PUBLIC_SPACE_ID } from '../constants/space'
import { useUserStore } from '../store/user'

const userStore = useUserStore()
const mySpace = ref<SpaceVO | null>(null)
const uploadTarget = ref<'public' | 'space'>('public')
const panelUploading = ref(false)

async function fetchMySpace() {
  const userId = userStore.loginUser?.id
  if (!userId) return
  try {
    const page = await listSpaceVOByPage({
      userId,
      spaceType: 0,
      current: 1,
      pageSize: 1,
    })
    mySpace.value = page.records?.[0] ?? null
  } catch (error) {
    console.error('获取私人空间失败', error)
  }
}

function currentSpaceId(): number | string {
  return uploadTarget.value === 'space' && mySpace.value
    ? mySpace.value.id
    : PUBLIC_SPACE_ID
}

onMounted(fetchMySpace)
</script>

<template>
  <a-card :bordered="false" title="上传图片" class="upload-card">
    <div class="target-row">
      <span class="target-label">上传位置</span>
      <a-radio-group v-model:value="uploadTarget" :disabled="panelUploading">
        <a-radio value="public">公共图库</a-radio>
        <a-radio value="space" :disabled="!mySpace">
          我的私人空间{{ mySpace ? `（${mySpace.spaceName}）` : '' }}
        </a-radio>
      </a-radio-group>
      <span v-if="!mySpace" class="target-hint">暂无私人空间，可先到「我的空间」页创建</span>
    </div>
    <PictureUploadPanel
      v-model:uploading="panelUploading"
      :space-id="currentSpaceId()"
      :allow-batch="userStore.isAdmin && currentSpaceId() === PUBLIC_SPACE_ID"
    />
  </a-card>
</template>

<style scoped>
.upload-card {
  border-radius: 12px;
}

.target-row {
  display: flex;
  align-items: center;
  gap: 12px;
  padding: 4px 0 12px;
}

.target-label {
  flex-shrink: 0;
  font-size: 14px;
  color: #1f2d3d;
}

.target-hint {
  font-size: 12px;
  color: #bfbfbf;
}
</style>
