<script setup lang="ts">
import { computed, onBeforeUnmount, reactive, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { CheckOutlined, ExpandOutlined } from '@ant-design/icons-vue'
import {
  createPictureOutPaintingTask,
  getPictureOutPaintingTask,
  uploadPictureByUrl,
} from '../api/picture'

const props = defineProps<{
  open: boolean
  pictureId: number | string
  spaceId: number | string
  imageUrl: string
  imageName?: string
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  applied: []
}>()

const POLL_INTERVAL = 3000
const TASK_TIMEOUT = 5 * 60 * 1000

const scaleForm = reactive({
  xScale: 1.5,
  yScale: 1.5,
})
const advancedActiveKeys = ref<string[]>([])
const taskStatus = ref('IDLE')
const taskId = ref('')
const resultImageUrl = ref('')
const errorMessage = ref('')
const creating = ref(false)
const applying = ref(false)
let pollTimer: ReturnType<typeof setTimeout> | null = null
let taskGeneration = 0
let deadline = 0

const taskPending = computed(() => ['PENDING', 'RUNNING'].includes(taskStatus.value))
const working = computed(() => creating.value || taskPending.value)
const statusText = computed(() => {
  if (creating.value) return '正在创建任务'
  const statusMap: Record<string, string> = {
    IDLE: '尚未开始',
    PENDING: '等待处理',
    RUNNING: '扩图进行中',
    SUCCEEDED: '扩图完成',
    FAILED: '扩图失败',
    CANCELED: '任务已取消',
  }
  return statusMap[taskStatus.value] ?? '扩图进行中'
})
const statusColor = computed(() => {
  if (taskStatus.value === 'SUCCEEDED') return 'success'
  if (['FAILED', 'CANCELED'].includes(taskStatus.value)) return 'error'
  if (working.value) return 'processing'
  return 'default'
})

function clearPollTimer() {
  if (pollTimer) {
    clearTimeout(pollTimer)
    pollTimer = null
  }
}

function cancelTask() {
  taskGeneration += 1
  clearPollTimer()
  taskId.value = ''
  creating.value = false
}

function resetTask() {
  cancelTask()
  scaleForm.xScale = 1.5
  scaleForm.yScale = 1.5
  advancedActiveKeys.value = []
  taskStatus.value = 'IDLE'
  resultImageUrl.value = ''
  errorMessage.value = ''
  applying.value = false
}

function validateScale() {
  for (const [label, value] of [
    ['横向缩放', scaleForm.xScale],
    ['纵向缩放', scaleForm.yScale],
  ] as const) {
    if (!Number.isFinite(value) || value < 1 || value > 2) {
      message.warning(`${label}倍数需在 1.0 到 2.0 之间`)
      return false
    }
  }
  return true
}

function handleTaskOutput(output: PictureOutPaintingTaskOutput | undefined, generation: number) {
  if (generation !== taskGeneration) return true
  const status = output?.taskStatus?.toUpperCase() || 'RUNNING'
  taskStatus.value = status
  if (status === 'SUCCEEDED') {
    if (!output?.outputImageUrl) {
      taskStatus.value = 'FAILED'
      errorMessage.value = '扩图任务已完成，但未返回结果图片地址'
    } else {
      resultImageUrl.value = output.outputImageUrl
    }
    return true
  }
  if (status === 'FAILED' || status === 'CANCELED') {
    errorMessage.value = output?.message || output?.code || 'AI 扩图任务未能完成'
    return true
  }
  return false
}

function schedulePoll(id: string, generation: number) {
  clearPollTimer()
  pollTimer = setTimeout(() => pollTask(id, generation), POLL_INTERVAL)
}

async function pollTask(id: string, generation: number) {
  if (generation !== taskGeneration) return
  try {
    const response = await getPictureOutPaintingTask(id)
    if (generation !== taskGeneration) return
    if (handleTaskOutput(response.output, generation)) return
    if (Date.now() >= deadline) {
      taskStatus.value = 'FAILED'
      errorMessage.value = '扩图任务等待超时，请稍后重新尝试'
      return
    }
    schedulePoll(id, generation)
  } catch (error) {
    if (generation !== taskGeneration) return
    taskStatus.value = 'FAILED'
    errorMessage.value = error instanceof Error ? error.message : '查询扩图任务失败'
  }
}

async function handleCreateTask() {
  if (working.value || applying.value || !validateScale()) return
  cancelTask()
  resultImageUrl.value = ''
  errorMessage.value = ''
  taskStatus.value = 'PENDING'
  creating.value = true
  deadline = Date.now() + TASK_TIMEOUT
  const generation = taskGeneration
  try {
    const response = await createPictureOutPaintingTask({
      pictureId: props.pictureId,
      parameters: {
        xScale: scaleForm.xScale,
        yScale: scaleForm.yScale,
      },
    })
    if (generation !== taskGeneration) return
    const id = response.output?.taskId
    if (!id) throw new Error(response.message || '未获取到扩图任务 ID')
    taskId.value = id
    creating.value = false
    if (!handleTaskOutput(response.output, generation)) {
      schedulePoll(id, generation)
    }
  } catch (error) {
    if (generation !== taskGeneration) return
    creating.value = false
    taskStatus.value = 'FAILED'
    errorMessage.value = error instanceof Error ? error.message : '创建扩图任务失败'
  }
}

async function handleApplyResult() {
  if (!resultImageUrl.value || applying.value || working.value) return
  applying.value = true
  try {
    await uploadPictureByUrl({
      id: props.pictureId,
      spaceId: props.spaceId,
      url: resultImageUrl.value,
    })
    message.success('扩图结果已应用，原图片已替换')
    emit('update:open', false)
    emit('applied')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '应用扩图结果失败')
  } finally {
    applying.value = false
  }
}

function handleOpenChange(open: boolean) {
  if (!open && applying.value) return
  if (!open) cancelTask()
  emit('update:open', open)
}

watch(
  () => [props.open, props.pictureId, props.imageUrl] as const,
  ([open]) => {
    if (open) resetTask()
    else cancelTask()
  },
  { immediate: true },
)

onBeforeUnmount(cancelTask)
</script>

<template>
  <a-modal
    :open="open"
    :title="`AI 扩图${imageName ? ` · ${imageName}` : ''}`"
    :width="1080"
    :mask-closable="!applying"
    :keyboard="!applying"
    centered
    @update:open="handleOpenChange"
  >
    <div class="out-painting-intro">
      基于当前已保存的图片进行扩图，不包含尚未保存的裁剪修改。
    </div>

    <div class="comparison-layout">
      <section class="comparison-panel original-panel">
        <div class="panel-heading">
          <h4>扩图前</h4>
          <a-tag>原图</a-tag>
        </div>
        <div class="image-stage">
          <a-image :src="imageUrl" :alt="imageName || '原始图片'" class="comparison-image" />
        </div>
      </section>

      <section class="comparison-panel result-panel">
        <div class="panel-heading">
          <h4>扩图后</h4>
          <a-tag :color="statusColor">{{ statusText }}</a-tag>
        </div>
        <div class="image-stage">
          <a-image
            v-if="resultImageUrl"
            :src="resultImageUrl"
            alt="AI 扩图结果"
            class="comparison-image"
          />
          <div v-else-if="working" class="task-placeholder">
            <a-spin size="large" />
            <p>{{ creating ? '正在创建扩图任务...' : 'AI 正在生成扩图结果，请稍候...' }}</p>
          </div>
          <a-result
            v-else-if="taskStatus === 'FAILED' || taskStatus === 'CANCELED'"
            status="error"
            title="本次扩图未完成"
            :sub-title="errorMessage"
          />
          <a-empty v-else description="扩图结果将在这里展示" />
        </div>
      </section>
    </div>

    <a-collapse v-model:active-key="advancedActiveKeys" ghost class="advanced-options">
      <a-collapse-panel key="advanced" header="高级选项（默认横向、纵向各扩大 1.5 倍）">
        <a-form layout="inline">
          <a-form-item label="横向缩放">
            <a-input-number
              v-model:value="scaleForm.xScale"
              :min="1"
              :max="2"
              :step="0.1"
              :precision="1"
              :disabled="working || applying"
              addon-after="倍"
            />
          </a-form-item>
          <a-form-item label="纵向缩放">
            <a-input-number
              v-model:value="scaleForm.yScale"
              :min="1"
              :max="2"
              :step="0.1"
              :precision="1"
              :disabled="working || applying"
              addon-after="倍"
            />
          </a-form-item>
        </a-form>
        <div class="scale-hint">缩放倍数范围为 1.0～2.0。</div>
      </a-collapse-panel>
    </a-collapse>

    <template #footer>
      <a-button :disabled="applying" @click="handleOpenChange(false)">关闭</a-button>
      <a-button
        type="primary"
        :loading="creating"
        :disabled="taskPending || applying || !pictureId"
        @click="handleCreateTask"
      >
        <template #icon><ExpandOutlined /></template>
        {{ taskStatus === 'IDLE' ? '开始扩图' : '重新扩图' }}
      </a-button>
      <a-button
        type="primary"
        :loading="applying"
        :disabled="!resultImageUrl || working"
        @click="handleApplyResult"
      >
        <template #icon><CheckOutlined /></template>
        应用结果
      </a-button>
    </template>
  </a-modal>
</template>

<style scoped>
.out-painting-intro {
  margin-bottom: 16px;
  color: #5e6d82;
  font-size: 13px;
}

.comparison-layout {
  display: grid;
  grid-template-columns: 5fr 7fr;
  gap: 16px;
  align-items: stretch;
}

.comparison-panel {
  min-width: 0;
  overflow: hidden;
  border: 1px solid #d9d9d9;
  border-radius: 8px;
}

.result-panel {
  border-color: #91caff;
}

.panel-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  min-height: 48px;
  padding: 8px 14px;
  border-bottom: 1px solid #f0f0f0;
}

.panel-heading h4 {
  margin: 0;
  color: #1f2d3d;
  font-size: 15px;
}

.image-stage {
  display: flex;
  align-items: center;
  justify-content: center;
  width: 100%;
  height: min(48vh, 440px);
  min-height: 300px;
  padding: 12px;
  overflow: hidden;
  background: #f7f8fa;
}

.comparison-image {
  display: block;
  max-width: 100%;
  max-height: 100%;
}

.image-stage :deep(.ant-image) {
  display: flex;
  align-items: center;
  justify-content: center;
  max-width: 100%;
  max-height: 100%;
}

.image-stage :deep(.ant-image-img) {
  width: auto;
  height: auto;
  max-width: 100%;
  max-height: calc(min(48vh, 440px) - 24px);
  object-fit: contain;
}

.task-placeholder {
  color: #5e6d82;
  text-align: center;
}

.task-placeholder p {
  margin: 18px 0 0;
  font-size: 13px;
}

.advanced-options {
  margin-top: 16px;
  border-top: 1px solid #f0f0f0;
}

.scale-hint {
  padding: 0 12px 8px;
  color: #8c8c8c;
  font-size: 12px;
}

@media (max-width: 760px) {
  .comparison-layout {
    grid-template-columns: 1fr;
  }

  .image-stage {
    height: 320px;
    min-height: 240px;
  }

  .image-stage :deep(.ant-image-img) {
    max-height: 296px;
  }
}
</style>
