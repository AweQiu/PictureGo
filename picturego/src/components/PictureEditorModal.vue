<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onErrorCaptured, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import {
  EditOutlined,
  LogoutOutlined,
  RedoOutlined,
  ReloadOutlined,
  UndoOutlined,
  ZoomInOutlined,
  ZoomOutOutlined,
} from '@ant-design/icons-vue'
import { VueCropper } from 'vue-cropper'
import 'vue-cropper/dist/index.css'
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
}>()

const cropperRef = ref<CropperInstance | null>(null)
const editorImageUrl = ref('')
const imageLoading = ref(false)
const imageLoadFailed = ref(false)
// 图片是否已加载完成（cropper 就绪），未就绪时收到的编辑动作/历史统一进入待回放队列
const imageReady = ref(false)
const generating = ref(false)
const editorError = ref('')
const userStore = useUserStore()
const collaborationState = ref<'closed' | 'connecting' | 'connected' | 'error'>('closed')
const collaborationError = ref('')
const editingUser = ref<UserVO | null>(null)
// 是否已获得协同编辑权限（由服务端广播的 ENTER_EDIT 确认）
const isEditing = ref(false)
// 是否已点击「协同编辑」并正在申请/等待编辑权限
const editRequested = ref(false)
let pictureEditSocket: WebSocket | null = null
let closingPictureEditSocket = false
let pendingEditActions: PictureEditAction[] = []
// 是否正在回放待处理动作（历史回放期间新到的实时广播也进入队列，保证按序执行）
let replaying = false
// 已应用的最新编辑序号，用于对 SYNC_EDIT 与后续广播去重
let lastEditSeq = 0

const isCurrentEditor = computed(
  () =>
    !props.collaborative ||
    (collaborationState.value === 'connected' && isEditing.value),
)

const controlsDisabled = computed(
  () =>
    imageLoading.value ||
    imageLoadFailed.value ||
    props.saving ||
    generating.value ||
    (props.collaborative && !isCurrentEditor.value),
)

// 服务端为单编辑者锁：其他成员编辑期间，旁观者无法进入协同编辑
const isOtherUserEditing = computed(
  () => !!editingUser.value && !isOwnPictureEditUser(editingUser.value),
)

const collaborationButtonDisabled = computed(
  () =>
    collaborationState.value !== 'connected' ||
    (!isEditing.value && isOtherUserEditing.value),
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
      message: '你正在协同编辑中，缩放和旋转操作会实时同步给其他成员',
    }
  }
  if (editingUser.value) {
    const editorName =
      editingUser.value.userName || editingUser.value.userAccount || '其他成员'
    return { type: 'warning' as const, message: `${editorName} 正在编辑，你当前只能观看` }
  }
  if (editRequested.value) {
    return {
      type: 'info' as const,
      message: '正在等待编辑权限，其他成员退出后会自动重新申请',
    }
  }
  return {
    type: 'info' as const,
    message: '旁观模式：正在接收其他成员的编辑操作，点击「协同编辑」参与编辑',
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
  imageReady.value = false
  pendingEditActions = []
}

function isOwnPictureEditUser(user?: UserVO | null) {
  const loginUserId = userStore.loginUser?.id
  return loginUserId !== undefined && user?.id === String(loginUserId)
}

function showOtherUserNotification(response: PictureEditResponseMessage, content: string) {
  if (!response.user || isOwnPictureEditUser(response.user)) return
  message.info({
    content,
    key: `picture-edit-${response.type}-${response.user.id}`,
  })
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
    case PICTURE_EDIT_ACTION_ENUM.RESET:
      // refresh 会异步重载图片，重载完成前收到的编辑动作进入待回放队列
      imageReady.value = false
      cropper.refresh()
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
    case PICTURE_EDIT_MESSAGE_TYPE_ENUM.ENTER_EDIT: {
      // 新编辑者接管后序号可能从头计数（保存/删除会清空历史并删除序号键），
      // 此时重置去重水位，避免后续广播被误判为重复动作而丢弃
      lastEditSeq = 0
      editingUser.value = response.user ?? null
      const isOwnUser = isOwnPictureEditUser(response.user)
      if (isOwnUser) {
        isEditing.value = true
        editRequested.value = false
      } else {
        isEditing.value = false
        const userName = response.user?.userName || response.user?.userAccount || '其他成员'
        showOtherUserNotification(response, `用户 ${userName} 正在编辑`)
      }
      break
    }
    case PICTURE_EDIT_MESSAGE_TYPE_ENUM.EXIT_EDIT: {
      editingUser.value = null
      const isOwnUser = isOwnPictureEditUser(response.user)
      if (isOwnUser) {
        isEditing.value = false
        editRequested.value = false
      } else {
        const userName = response.user?.userName || response.user?.userAccount || '其他成员'
        showOtherUserNotification(response, response.message || `用户 ${userName} 退出编辑`)
        if (editRequested.value && props.open) {
          // 已点击「协同编辑」正在排队，编辑者退出后自动重新申请
          sendPictureEditMessage(pictureEditSocket, PICTURE_EDIT_MESSAGE_TYPE_ENUM.ENTER_EDIT)
        }
      }
      break
    }
    case PICTURE_EDIT_MESSAGE_TYPE_ENUM.EDIT_ACTION: {
      // 序号去重：已应用过的动作（例如历史快照中已包含）不再重复执行
      if (typeof response.seq === 'number') {
        if (response.seq <= lastEditSeq) return
        lastEditSeq = response.seq
      }
      if (response.user) editingUser.value = response.user
      if (!response.editAction || isOwnPictureEditUser(response.user)) return
      if (imageReady.value && cropperRef.value && !replaying) {
        applyPictureEditAction(response.editAction)
      }
      else pendingEditActions.push(response.editAction)
      break
    }
    case PICTURE_EDIT_MESSAGE_TYPE_ENUM.SYNC_EDIT: {
      // 连接建立时的历史快照：先记录序号，再按执行顺序重放
      if (typeof response.seq === 'number') lastEditSeq = response.seq
      const historyActions = (response.history ?? []).map((record) => record.editAction)
      if (!historyActions.length) break
      pendingEditActions.push(...historyActions)
      if (imageReady.value) void replayPendingEditActions()
      break
    }
  }
}

// 回放间隔：模拟真实点击节奏，让 vue-cropper 的 rotate watcher（goAutoCrop）等内部状态先结算
const REPLAY_ACTION_DELAY_MS = 60

async function replayPendingEditActions() {
  if (replaying) return
  replaying = true
  try {
    // 等 vue-cropper 完成 img-load 后的首次自动裁剪框布局（goAutoCrop → nextTick moveCrop），
    // 否则第一步动作（如 ZOOM_IN）会在 cropOffsert 仍为 0 时结算，导致图片 x/y 偏移与实时不一致
    await nextTick()
    await new Promise((resolve) => window.setTimeout(resolve, REPLAY_ACTION_DELAY_MS))
    while (imageReady.value && pendingEditActions.length > 0) {
      const action = pendingEditActions.shift() as PictureEditAction
      applyPictureEditAction(action)
      if (action === PICTURE_EDIT_ACTION_ENUM.RESET) {
        // RESET 会异步重载图片，等 img-load 再次触发后继续回放剩余动作
        return
      }
      await new Promise((resolve) => window.setTimeout(resolve, REPLAY_ACTION_DELAY_MS))
      await nextTick()
    }
  } finally {
    replaying = false
  }
}

function closePictureEditWebSocket() {
  const socket = pictureEditSocket
  closingPictureEditSocket = true
  if (socket && isEditing.value) {
    sendPictureEditMessage(socket, PICTURE_EDIT_MESSAGE_TYPE_ENUM.EXIT_EDIT)
  }
  pictureEditSocket = null
  editingUser.value = null
  isEditing.value = false
  editRequested.value = false
  collaborationState.value = 'closed'
  collaborationError.value = ''
  pendingEditActions = []
  lastEditSeq = 0
  socket?.close()
}

/** 点击「协同编辑」进入编辑，点击「退出编辑」退出编辑（连接保持） */
function toggleCollaborativeEditing() {
  if (!props.collaborative) return
  if (isEditing.value) {
    if (!sendPictureEditMessage(pictureEditSocket, PICTURE_EDIT_MESSAGE_TYPE_ENUM.EXIT_EDIT)) {
      message.error('协同编辑连接不可用，无法退出编辑')
      return
    }
    isEditing.value = false
    editRequested.value = false
    editingUser.value = null
    return
  }
  if (!sendPictureEditMessage(pictureEditSocket, PICTURE_EDIT_MESSAGE_TYPE_ENUM.ENTER_EDIT)) {
    message.error('协同编辑连接不可用，无法进入协同编辑')
    return
  }
  editRequested.value = true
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
    // 打开浮窗只建立连接用于接收广播，不自动加入编辑；
    // 仅当用户已点击「协同编辑」（等待中）时，连接重建后补发一次申请
    if (editRequested.value) {
      sendPictureEditMessage(socket, PICTURE_EDIT_MESSAGE_TYPE_ENUM.ENTER_EDIT)
    }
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
    isEditing.value = false
    editRequested.value = false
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
  if (replaying) {
    imageReady.value = true
    return
  }
  const actions = pendingEditActions
  if (actions.length === 0) {
    imageReady.value = true
    return
  }
  imageReady.value = true
  // 保持队列交由回放循环逐个消费（RESET 等异步动作依赖 img-load 再次触发）
  void replayPendingEditActions()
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
    <div v-if="collaborative" class="collaboration-bar">
      <a-button
        :type="isEditing ? 'default' : 'primary'"
        :disabled="collaborationButtonDisabled"
        @click="toggleCollaborativeEditing"
      >
        <template #icon>
          <LogoutOutlined v-if="isEditing" />
          <EditOutlined v-else />
        </template>
        {{ isEditing ? '退出编辑' : '协同编辑' }}
      </a-button>
    </div>
    <div class="editor-intro">
      {{
        collaborative && !isCurrentEditor
          ? isOtherUserEditing
            ? '当前为观看模式，其他成员正在编辑，等待其退出后即可参与编辑。'
            : '当前为观看模式，点击上方「协同编辑」可参与编辑，编辑者的缩放和旋转操作会实时同步到这里。'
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
        <a-button
          :disabled="controlsDisabled"
          @click="handleLocalPictureEditAction(PICTURE_EDIT_ACTION_ENUM.RESET)"
        >
          <template #icon><ReloadOutlined /></template>
          重置
        </a-button>
      </a-space>
    </div>
  </a-modal>
</template>

<style scoped>
.collaboration-status {
  margin-bottom: 12px;
}

.collaboration-bar {
  display: flex;
  justify-content: flex-end;
  margin: -4px 0 12px;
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
