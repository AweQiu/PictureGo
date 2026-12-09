<script setup lang="ts">
import { onBeforeUnmount, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { CloudUploadOutlined } from '@ant-design/icons-vue'
import { uploadPicture, uploadPictureByUrl } from '../api/picture'

const props = withDefaults(
  defineProps<{
    open: boolean
    pictureId: string
    spaceId: number | string
    disabled?: boolean
  }>(),
  { disabled: false },
)

const emit = defineEmits<{
  'update:open': [value: boolean]
  'update:previewUrl': [value: string]
  'update:uploading': [value: boolean]
  applied: []
}>()

const activeTab = ref<'file' | 'url'>('file')
const stagedFile = ref<File | null>(null)
const stagedFileUrl = ref('')
const stagedUrl = ref('')
const urlInput = ref('')
const urlChecking = ref(false)
const applying = ref(false)
let urlCheckToken = 0
let urlCheckTimer: ReturnType<typeof setTimeout> | null = null

function cancelUrlCheck() {
  urlCheckToken += 1
  urlChecking.value = false
  if (urlCheckTimer) {
    clearTimeout(urlCheckTimer)
    urlCheckTimer = null
  }
}

function clearStaged() {
  cancelUrlCheck()
  if (stagedFileUrl.value) {
    URL.revokeObjectURL(stagedFileUrl.value)
  }
  stagedFile.value = null
  stagedFileUrl.value = ''
  stagedUrl.value = ''
  urlInput.value = ''
  emit('update:previewUrl', '')
}

function handleStageFile(file: File) {
  if (!file.type.startsWith('image/')) {
    message.error('只能上传图片文件')
    return false
  }
  if (file.size > 5 * 1024 * 1024) {
    message.error('图片大小不能超过 5MB')
    return false
  }
  clearStaged()
  stagedFile.value = file
  stagedFileUrl.value = URL.createObjectURL(file)
  emit('update:previewUrl', stagedFileUrl.value)
  emit('update:open', false)
  message.success('新图片已暂存，确认操作后生效')
  return false
}

function handleStageUrl() {
  const url = urlInput.value.trim()
  if (!url) {
    message.warning('请输入图片链接')
    return
  }
  if (!/^https?:\/\//i.test(url)) {
    message.warning('请输入 http:// 或 https:// 开头的图片链接')
    return
  }
  cancelUrlCheck()
  const token = urlCheckToken
  urlChecking.value = true
  const image = new Image()
  image.referrerPolicy = 'no-referrer'
  image.onload = () => {
    if (token !== urlCheckToken) return
    cancelUrlCheck()
    clearStaged()
    urlInput.value = url
    stagedUrl.value = url
    emit('update:previewUrl', url)
    emit('update:open', false)
    message.success('图片链接已暂存，确认操作后生效')
  }
  image.onerror = () => {
    if (token !== urlCheckToken) return
    cancelUrlCheck()
    message.error('图片加载失败，请检查链接是否有效或图片是否允许外链访问')
  }
  urlCheckTimer = setTimeout(() => {
    if (token !== urlCheckToken) return
    cancelUrlCheck()
    message.error('图片加载超时，请检查链接后重试')
  }, 15000)
  image.src = url
}

async function apply() {
  const file = stagedFile.value
  const url = stagedUrl.value
  if ((!file && !url) || applying.value) return false
  applying.value = true
  emit('update:uploading', true)
  try {
    if (file) {
      await uploadPicture(file, { id: props.pictureId, spaceId: props.spaceId })
    } else {
      await uploadPictureByUrl({ id: props.pictureId, url, spaceId: props.spaceId })
    }
    clearStaged()
    emit('update:open', false)
    emit('applied')
    return true
  } catch (error) {
    message.error(error instanceof Error ? error.message : '重新上传失败')
    return false
  } finally {
    applying.value = false
    emit('update:uploading', false)
  }
}

watch(
  () => props.pictureId,
  () => clearStaged(),
)
watch(
  () => props.open,
  (open) => {
    if (!open) cancelUrlCheck()
  },
)
onBeforeUnmount(clearStaged)

defineExpose({ apply, clear: clearStaged })
</script>

<template>
  <a-modal
    :open="open"
    title="重新上传"
    :footer="null"
    width="520px"
    centered
    @cancel="emit('update:open', false)"
  >
    <a-tabs v-model:active-key="activeTab">
      <a-tab-pane key="file" tab="文件上传">
        <a-upload-dragger
          accept="image/*"
          :show-upload-list="false"
          :before-upload="handleStageFile"
          :disabled="disabled || applying"
        >
          <p class="reupload-icon"><CloudUploadOutlined /></p>
          <p class="reupload-text">点击或拖拽图片到此处暂存</p>
          <p class="reupload-hint">支持 jpg / png / webp 等图片格式，大小不超过 5MB</p>
        </a-upload-dragger>
      </a-tab-pane>
      <a-tab-pane key="url" tab="URL 上传">
        <div class="reupload-url">
          <a-input
            v-model:value="urlInput"
            placeholder="请输入 http:// 或 https:// 开头的图片链接"
            :disabled="disabled || urlChecking || applying"
            @press-enter="handleStageUrl"
          />
          <a-button
            type="primary"
            :loading="urlChecking"
            :disabled="disabled || applying"
            @click="handleStageUrl"
          >
            暂存图片
          </a-button>
        </div>
        <p class="reupload-hint">加载成功后仅暂存新图片，确认操作后才会上传。</p>
      </a-tab-pane>
    </a-tabs>
  </a-modal>
</template>

<style scoped>
.reupload-url {
  display: flex;
  gap: 12px;
  margin-top: 16px;
}

.reupload-icon {
  margin-bottom: 8px;
  font-size: 38px;
  color: #1677ff;
}

.reupload-text {
  margin: 0;
  font-size: 14px;
  color: #1f2d3d;
}

.reupload-hint {
  margin: 6px 0 0;
  font-size: 12px;
  color: #8c8c8c;
}
</style>
