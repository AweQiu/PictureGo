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
import {
  PICTURE_EDIT_ACTION_ENUM,
  PICTURE_EDIT_MESSAGE_TYPE_ENUM,
  type PictureEditAction,
  type PictureEditResponseMessage,
} from '../constants/pictureEdit'
import { useUserStore } from '../store/user'
import {
  createPictureEditWebSocket,
  parsePictureEditResponseMessage,
  sendPictureEditMessage,
} from '../utils/pictureEditSocket'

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
  collaborative?: boolean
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
const userStore = useUserStore()
const collaborationState = ref<'closed' | 'connecting' | 'connected' | 'error'>('closed')
const collaborationError = ref('')
const editingUser = ref<UserVO | null>(null)
let pictureEditSocket: WebSocket | null = null
let closingPictureEditSocket = false
let pendingEditActions: PictureEditAction[] = []

const isCurrentEditor = computed(() => {
  if (!props.collaborative) return true
  const loginUserId = userStore.loginUser?.id
  return (
    collaborationState.value === 'connected' &&
    loginUserId !== undefined &&
    editingUser.value?.id === String(loginUserId)
  )
})

const controlsDisabled = computed(
  () =>
    imageLoading.value ||
    imageLoadFailed.value ||
    props.saving ||
    generating.value ||
    (props.collaborative && !isCurrentEditor.value),
)

const collaborationStatus = computed(() => {
  if (!props.collaborative || collaborationState.value === 'closed') return null
  if (collaborationState.value === 'connecting') {
    return { type: 'info' as const, message: '正在连接协同编辑服务...' }
  }
  if (collaborationState.value === 'error') {
    return {
      type: 'error' as const,
      message: collaborationError.value || '协同编辑服务连接失败，请关闭浮窗后重试',
    }
  }
  if (isCurrentEditor.value) {
    return {
      type: 'success' as const,
      message: '你正在编辑，缩放和旋转操作会实时同步给其他成员',
    }
  }
  if (editingUser.value) {
    const editorName =
      editingUser.value.userName || editingUser.value.userAccount || '其他成员'
    return { type: 'warning' as const, message: `${editorName} 正在编辑，你当前只能观看` }
  }
  return {
    type: 'info' as const,
    message: '正在等待编辑权限，其他成员退出后会自动重新申请',
  }
})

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
  pendingEditActions = []
}

function isOwnPictureEditUser(user?: UserVO | null) {
  const loginUserId = userStore.loginUser?.id
  return loginUserId !== undefined && user?.id === String(loginUserId)
}

function applyPictureEditAction(action: PictureEditAction) {
  const cropper = cropperRef.value
  if (!cropper) return
  switch (action) {
    case PICTURE_EDIT_ACTION_ENUM.ZOOM_IN:
      cropper.changeScale(1)
      break
    case PICTURE_EDIT_ACTION_ENUM.ZOOM_OUT:
      cropper.changeScale(-1)
      break
    case PICTURE_EDIT_ACTION_ENUM.ROTATE_LEFT:
      cropper.rotateLeft()
      break
    case PICTURE_EDIT_ACTION_ENUM.ROTATE_RIGHT:
      cropper.rotateRight()
      break
  }
}

function handleLocalPictureEditAction(action: PictureEditAction) {
  if (controlsDisabled.value) return
  if (
    props.collaborative &&
    !sendPictureEditMessage(
      pictureEditSocket,
      PICTURE_EDIT_MESSAGE_TYPE_ENUM.EDIT_ACTION,
      action,
    )
  ) {
    message.error('协同编辑连接不可用，操作未执行')
    return
  }
  applyPictureEditAction(action)
}

function handleEditorWheel(event: WheelEvent) {
  if (!props.collaborative) return
  event.preventDefault()
  if (controlsDisabled.value || event.deltaY === 0) return
  handleLocalPictureEditAction(
    event.deltaY < 0 ? PICTURE_EDIT_ACTION_ENUM.ZOOM_IN : PICTURE_EDIT_ACTION_ENUM.ZOOM_OUT,
  )
}

function handlePictureEditMessage(response: PictureEditResponseMessage) {
  switch (response.type) {
    case PICTURE_EDIT_MESSAGE_TYPE_ENUM.INFO:
      if (response.message) message.info(response.message)
      break
    case PICTURE_EDIT_MESSAGE_TYPE_ENUM.ERROR:
      message.error(response.message || '协同编辑操作失败')
      break
    case PICTURE_EDIT_MESSAGE_TYPE_ENUM.ENTER_EDIT:
      editingUser.value = response.user ?? null
      break
    case PICTURE_EDIT_MESSAGE_TYPE_ENUM.EXIT_EDIT:
      editingUser.value = null
      if (!isOwnPictureEditUser(response.user) && props.open) {
        sendPictureEditMessage(pictureEditSocket, PICTURE_EDIT_MESSAGE_TYPE_ENUM.ENTER_EDIT)
      }
      break
    case PICTURE_EDIT_MESSAGE_TYPE_ENUM.EDIT_ACTION: {
      if (response.user) editingUser.value = response.user
      if (!response.editAction || isOwnPictureEditUser(response.user)) return
      if (cropperRef.value) applyPictureEditAction(response.editAction)
      else pendingEditActions.push(response.editAction)
      break
    }
  }
}

function closePictureEditWebSocket() {
  const socket = pictureEditSocket
  closingPictureEditSocket = true
  if (socket && isCurrentEditor.value) {
    sendPictureEditMessage(socket, PICTURE_EDIT_MESSAGE_TYPE_ENUM.EXIT_EDIT)
  }
  pictureEditSocket = null
  editingUser.value = null
  collaborationState.value = 'closed'
  collaborationError.value = ''
  pendingEditActions = []
  socket?.close()
}

function connectPictureEditWebSocket() {
  closePictureEditWebSocket()
  closingPictureEditSocket = false
  collaborationState.value = 'connecting'
  collaborationError.value = ''

  let socket: WebSocket
  try {
    socket = createPictureEditWebSocket(props.pictureId)
  } catch (error) {
    collaborationState.value = 'error'
    collaborationError.value = error instanceof Error ? error.message : '协同编辑连接创建失败'
    return
  }
  pictureEditSocket = socket

  socket.onopen = () => {
    if (pictureEditSocket !== socket) return
    collaborationState.value = 'connected'
    sendPictureEditMessage(socket, PICTURE_EDIT_MESSAGE_TYPE_ENUM.ENTER_EDIT)
  }
  socket.onmessage = (event) => {
    if (pictureEditSocket !== socket) return
    try {
      handlePictureEditMessage(parsePictureEditResponseMessage(event.data))
    } catch (error) {
      console.error('解析协同编辑消息失败', error)
      message.error(error instanceof Error ? error.message : '协同编辑消息解析失败')
    }
  }
  socket.onerror = () => {
    if (pictureEditSocket !== socket) return
    collaborationState.value = 'error'
    collaborationError.value = '协同编辑服务连接失败，请关闭浮窗后重试'
  }
  socket.onclose = () => {
    if (pictureEditSocket !== socket) return
    pictureEditSocket = null
    editingUser.value = null
    if (closingPictureEditSocket || !props.open) {
      collaborationState.value = 'closed'
      return
    }
    collaborationState.value = 'error'
    collaborationError.value ||= '协同编辑连接已断开，请关闭浮窗后重试'
  }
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
    return
  }
  const actions = pendingEditActions
  pendingEditActions = []
  actions.forEach(applyPictureEditAction)
}

watch(
  () => [props.open, props.collaborative, props.pictureId] as const,
  ([open, collaborative]) => {
    closePictureEditWebSocket()
    if (open && collaborative) connectPictureEditWebSocket()
  },
  { immediate: true },
)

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

onBeforeUnmount(() => {
  closePictureEditWebSocket()
  releaseImage()
})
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
    <a-alert
      v-if="collaborationStatus"
      :type="collaborationStatus.type"
      :message="collaborationStatus.message"
      show-icon
      class="collaboration-status"
    />
    <div class="editor-intro">
      {{
        collaborative && !isCurrentEditor
          ? '当前为观看模式，编辑者的缩放和旋转操作会实时同步到这里。'
          : '拖动图片调整位置，拖动裁剪框边缘调整裁剪范围。'
      }}
    </div>
    <a-spin :spinning="imageLoading" tip="图片加载中...">
      <div class="cropper-stage" @wheel="handleEditorWheel">
        <VueCropper
          v-if="open && editorImageUrl"
          ref="cropperRef"
          :key="imageUrl"
          :img="editorImageUrl"
          output-type="jpeg"
          :auto-crop="true"
          :center-box="true"
          :can-scale="!collaborative && !controlsDisabled"
          :can-move="!controlsDisabled"
          :can-move-box="!controlsDisabled"
          :fixed-box="controlsDisabled"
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
        <a-button
          :disabled="controlsDisabled"
          @click="handleLocalPictureEditAction(PICTURE_EDIT_ACTION_ENUM.ROTATE_LEFT)"
        >
          <template #icon><UndoOutlined /></template>
          向左旋转
        </a-button>
        <a-button
          :disabled="controlsDisabled"
          @click="handleLocalPictureEditAction(PICTURE_EDIT_ACTION_ENUM.ROTATE_RIGHT)"
        >
          <template #icon><RedoOutlined /></template>
          向右旋转
        </a-button>
        <a-button
          :disabled="controlsDisabled"
          @click="handleLocalPictureEditAction(PICTURE_EDIT_ACTION_ENUM.ZOOM_IN)"
        >
          <template #icon><ZoomInOutlined /></template>
          放大
        </a-button>
        <a-button
          :disabled="controlsDisabled"
          @click="handleLocalPictureEditAction(PICTURE_EDIT_ACTION_ENUM.ZOOM_OUT)"
        >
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
.collaboration-status {
  margin-bottom: 12px;
}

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
