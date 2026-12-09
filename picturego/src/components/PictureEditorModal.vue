<script setup lang="ts">
import { computed, onBeforeUnmount, onErrorCaptured, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import {
  ExpandOutlined,
  RedoOutlined,
  ReloadOutlined,
  UndoOutlined,
  ZoomInOutlined,
  ZoomOutOutlined,
} from '@ant-design/icons-vue'
import { VueCropper } from 'vue-cropper'
import 'vue-cropper/dist/index.css'
import PictureOutPaintingModal from './PictureOutPaintingModal.vue'

interface CropperInstance {
  changeScale(step: number): void
  rotateLeft(): void
  rotateRight(): void
  refresh(): void
  getCropBlob(callback: (blob: Blob | null) => void): void
}

const props = defineProps<{
  open: boolean
  pictureId: number | string
  spaceId: number | string
  imageUrl: string
  imageName?: string
  saving?: boolean
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  save: [file: File]
  'out-painting-applied': []
}>()

const outPaintingVisible = ref(false)

function handleOutPaintingApplied() {
  outPaintingVisible.value = false
  emit('out-painting-applied')
}

const cropperRef = ref<CropperInstance | null>(null)
const editorImageUrl = ref('')
const imageLoading = ref(false)
const imageLoadFailed = ref(false)
const generating = ref(false)
const editorError = ref('')
const controlsDisabled = computed(
  () => imageLoading.value || imageLoadFailed.value || props.saving || generating.value,
)
let abortController: AbortController | null = null
let objectUrl = ''

function releaseImage() {
  abortController?.abort()
  abortController = null
  if (objectUrl) {
    URL.revokeObjectURL(objectUrl)
    objectUrl = ''
  }
  editorImageUrl.value = ''
}

onErrorCaptured((error) => {
  imageLoading.value = false
  imageLoadFailed.value = true
  editorError.value = error instanceof Error ? error.message : String(error)
  return false
})

watch(
  () => [props.open, props.imageUrl] as const,
  async ([open, imageUrl]) => {
    releaseImage()
    if (!open || !imageUrl) return

    imageLoading.value = true
    imageLoadFailed.value = false
    editorError.value = ''
    abortController = new AbortController()
    const signal = abortController.signal
    try {
      const response = await fetch(imageUrl, { signal })
      if (!response.ok) throw new Error(`图片请求失败（${response.status}）`)
      const blob = await response.blob()
      if (!blob.type.startsWith('image/')) throw new Error('图片格式无法识别')
      if (signal.aborted) return
      objectUrl = URL.createObjectURL(blob)
      editorImageUrl.value = objectUrl
    } catch (error) {
      if (signal.aborted) return
      imageLoadFailed.value = true
      editorError.value = '图片加载失败，请检查图片链接或跨域访问配置'
    } finally {
      if (!signal.aborted) imageLoading.value = false
    }
  },
  { immediate: true },
)

function handleImageLoad(status: unknown) {
  if (status === 'error' || status instanceof Error) {
    imageLoadFailed.value = true
    editorError.value = '图片加载失败，请检查图片链接或跨域访问配置'
  }
}

async function getEditedFile() {
  const cropper = cropperRef.value
  if (!cropper) throw new Error('图片编辑器尚未就绪')
  const blob = await new Promise<Blob>((resolve, reject) => {
    cropper.getCropBlob((result) => {
      if (result) resolve(result)
      else reject(new Error('编辑后的图片生成失败'))
    })
  })
  const sourceName = props.imageName?.trim() || 'picture'
  const baseName = sourceName.replace(/\.[^.]+$/, '')
  return new File([blob], `${baseName}-edited.jpg`, {
    type: blob.type || 'image/jpeg',
  })
}

async function handleSave() {
  if (controlsDisabled.value || !editorImageUrl.value) return
  generating.value = true
  try {
    const file = await getEditedFile()
    emit('save', file)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '编辑后的图片生成失败')
  } finally {
    generating.value = false
  }
}

function handleOpenChange(open: boolean) {
  if (!open && (props.saving || generating.value)) return
  emit('update:open', open)
}

onBeforeUnmount(releaseImage)
</script>

<template>
  <a-modal
    :open="open"
    :title="`编辑图片${imageName ? ` · ${imageName}` : ''}`"
    :width="920"
    ok-text="保存"
    cancel-text="取消"
    :confirm-loading="saving || generating"
    :ok-button-props="{ disabled: controlsDisabled || !editorImageUrl }"
    :cancel-button-props="{ disabled: saving || generating }"
    :mask-closable="!saving && !generating"
    centered
    @update:open="handleOpenChange"
    @ok="handleSave"
  >
    <div class="editor-intro">拖动图片调整位置，拖动裁剪框边缘调整裁剪范围。</div>
    <a-spin :spinning="imageLoading" tip="图片加载中...">
      <div class="cropper-stage">
        <VueCropper
          v-if="open && editorImageUrl"
          ref="cropperRef"
          :key="imageUrl"
          :img="editorImageUrl"
          output-type="jpeg"
          :auto-crop="true"
          :center-box="true"
          :can-scale="true"
          :info="true"
          :full="true"
          :max-img-size="4096"
          mode="contain"
          @img-load="handleImageLoad"
        />
        <a-result
          v-else-if="!imageLoading && !imageLoadFailed"
          status="warning"
          title="没有可编辑的图片"
          class="cropper-error"
        />
      </div>
    </a-spin>
    <a-alert
      v-if="imageLoadFailed"
      type="error"
      show-icon
      :message="editorError"
      class="load-error"
    />
    <div class="editor-toolbar">
      <a-space wrap>
        <a-button :disabled="controlsDisabled" @click="cropperRef?.rotateLeft()">
          <template #icon><UndoOutlined /></template>
          向左旋转
        </a-button>
        <a-button :disabled="controlsDisabled" @click="cropperRef?.rotateRight()">
          <template #icon><RedoOutlined /></template>
          向右旋转
        </a-button>
        <a-button :disabled="controlsDisabled" @click="cropperRef?.changeScale(1)">
          <template #icon><ZoomInOutlined /></template>
          放大
        </a-button>
        <a-button :disabled="controlsDisabled" @click="cropperRef?.changeScale(-1)">
          <template #icon><ZoomOutOutlined /></template>
          缩小
        </a-button>
        <a-button :disabled="controlsDisabled" @click="cropperRef?.refresh()">
          <template #icon><ReloadOutlined /></template>
          重置
        </a-button>
        <a-button :disabled="controlsDisabled" @click="outPaintingVisible = true">
          <template #icon><ExpandOutlined /></template>
          AI扩图
        </a-button>
      </a-space>
    </div>
  </a-modal>

  <PictureOutPaintingModal
    v-model:open="outPaintingVisible"
    :picture-id="pictureId"
    :space-id="spaceId"
    :image-url="imageUrl"
    :image-name="imageName"
    @applied="handleOutPaintingApplied"
  />
</template>

<style scoped>
.editor-intro {
  margin-bottom: 12px;
  color: #5e6d82;
  font-size: 13px;
}

.cropper-stage {
  width: 100%;
  height: min(56vh, 540px);
  min-height: 320px;
  overflow: hidden;
  background: #f0f2f5;
  border-radius: 8px;
}

.cropper-error {
  padding-top: 72px;
}

.load-error {
  margin-top: 12px;
}

.editor-toolbar {
  margin-top: 16px;
}

@media (max-width: 640px) {
  .cropper-stage {
    height: 46vh;
    min-height: 280px;
  }
}
</style>
