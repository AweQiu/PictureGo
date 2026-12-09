<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { CloudUploadOutlined } from '@ant-design/icons-vue'
import {
  editPicture,
  listPictureTagCategory,
  updatePicture,
} from '../api/picture'
import PictureReuploadModal from './PictureReuploadModal.vue'

type PictureEditTarget = {
  id: string
  spaceId: number | string
  url: string
  thumbnailUrl?: string
  name?: string
  introduction?: string
  category?: string
  tags?: string[] | string
}

const props = withDefaults(
  defineProps<{
    open: boolean
    picture: PictureEditTarget | null
    admin?: boolean
    nameRequired?: boolean
    introductionMaxlength?: number
  }>(),
  {
    admin: false,
    nameRequired: true,
    introductionMaxlength: 200,
  },
)

const emit = defineEmits<{
  'update:open': [value: boolean]
  saved: []
}>()

const saving = ref(false)
const categoryOptions = ref<string[]>([])
const tagOptions = ref<string[]>([])
const form = reactive({
  name: '',
  introduction: '',
  category: undefined as string | undefined,
  tags: [] as string[],
})

const reuploadModalRef = ref<InstanceType<typeof PictureReuploadModal> | null>(null)
const reuploadVisible = ref(false)
const reuploading = ref(false)
const stagedPreviewUrl = ref('')
const hasStaged = computed(() => !!stagedPreviewUrl.value)

function parseTags(tags: string[] | string | undefined) {
  if (Array.isArray(tags)) return [...tags]
  if (!tags) return []
  try {
    const parsed: unknown = JSON.parse(tags)
    return Array.isArray(parsed)
      ? parsed.filter((tag): tag is string => typeof tag === 'string')
      : []
  } catch {
    return []
  }
}

function resetForm() {
  Object.assign(form, {
    name: props.picture?.name ?? '',
    introduction: props.picture?.introduction ?? '',
    category: props.picture?.category || undefined,
    tags: parseTags(props.picture?.tags),
  })
  stagedPreviewUrl.value = ''
  reuploadVisible.value = false
  reuploadModalRef.value?.clear()
}

async function fetchTagCategory() {
  try {
    const data = await listPictureTagCategory()
    categoryOptions.value = data.categories ?? []
    tagOptions.value = data.tags ?? []
  } catch (error) {
    console.error('获取分类标签失败', error)
  }
}

async function handleSubmit() {
  const target = props.picture
  if (!target || saving.value) return
  const name = form.name.trim()
  if (props.nameRequired && !name) {
    message.warning('图片名称不能为空')
    return
  }
  saving.value = true
  try {
    if (hasStaged.value && !(await reuploadModalRef.value?.apply())) return
    const introduction = form.introduction.trim()
    const payload: PictureEditRequest = {
      id: target.id,
      name: name || undefined,
      introduction: props.admin ? introduction || undefined : introduction,
      category: form.category?.trim() || undefined,
      tags: form.tags.map((tag) => tag.trim()).filter(Boolean),
    }
    if (props.admin) {
      await updatePicture(payload)
    } else {
      await editPicture(payload)
    }
    message.success('图片信息已更新')
    emit('update:open', false)
    emit('saved')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存失败')
  } finally {
    saving.value = false
  }
}

watch(
  () => props.open,
  (open) => {
    if (open) {
      resetForm()
      fetchTagCategory()
    } else {
      reuploadVisible.value = false
      reuploadModalRef.value?.clear()
    }
  },
)
watch(
  () => props.picture?.id,
  () => {
    if (props.open) resetForm()
  },
)
</script>

<template>
  <a-modal
    :open="open"
    title="编辑图片"
    ok-text="保存"
    cancel-text="取消"
    width="880px"
    :confirm-loading="saving"
    :mask-closable="!saving"
    centered
    @ok="handleSubmit"
    @cancel="emit('update:open', false)"
  >
    <div v-if="picture" class="edit-body">
      <div class="edit-preview">
        <a-image
          :src="stagedPreviewUrl || picture.thumbnailUrl || picture.url"
          :preview="{ src: stagedPreviewUrl || picture.url }"
          :alt="picture.name"
        />
        <p v-if="hasStaged" class="preview-hint staged-hint">
          新图片将在保存后替换当前图片
          <a-button
            type="link"
            size="small"
            class="preview-action"
            :disabled="saving || reuploading"
            @click="reuploadModalRef?.clear()"
          >
            撤销
          </a-button>
        </p>
        <p v-else class="preview-hint">点击图片查看大图</p>
        <p class="preview-hint">
          <a-button
            type="link"
            size="small"
            class="preview-action"
            :disabled="saving"
            @click="reuploadVisible = true"
          >
            <CloudUploadOutlined />
            重新上传
          </a-button>
        </p>
      </div>
      <a-form layout="vertical" class="edit-form-area">
        <a-form-item label="图片名称" :required="nameRequired">
          <a-input
            v-model:value="form.name"
            :placeholder="nameRequired ? '请输入图片名称' : '选填，留空则保持默认名称'"
            :maxlength="100"
            allow-clear
          />
        </a-form-item>
        <a-form-item label="图片分类">
          <a-auto-complete
            v-model:value="form.category"
            placeholder="选填，可选择或输入分类"
            :options="categoryOptions.map((item) => ({ value: item }))"
            allow-clear
          />
        </a-form-item>
        <a-form-item label="图片简介">
          <a-textarea
            v-model:value="form.introduction"
            :placeholder="`选填，最多 ${introductionMaxlength} 字`"
            :rows="3"
            :maxlength="introductionMaxlength"
            show-count
          />
        </a-form-item>
        <a-form-item label="图片标签">
          <a-select
            v-model:value="form.tags"
            mode="tags"
            placeholder="选填，可选择或输入标签"
            :options="tagOptions.map((item) => ({ value: item, label: item }))"
            allow-clear
          />
        </a-form-item>
      </a-form>
    </div>
  </a-modal>

  <PictureReuploadModal
    ref="reuploadModalRef"
    v-model:open="reuploadVisible"
    v-model:preview-url="stagedPreviewUrl"
    v-model:uploading="reuploading"
    :picture-id="picture?.id ?? ''"
    :space-id="picture?.spaceId ?? ''"
    :disabled="saving"
  />
</template>

<style scoped>
.edit-body {
  display: flex;
  gap: 20px;
  align-items: flex-start;
}

.edit-preview {
  flex: 0 0 360px;
  min-width: 0;
}

.edit-preview :deep(.ant-image) {
  display: block;
  width: 100%;
  height: 360px;
  overflow: hidden;
  background: #f2f4f7;
  border-radius: 8px;
}

.edit-preview :deep(.ant-image-img) {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: contain;
}

.preview-hint {
  margin: 6px 0 0;
  font-size: 12px;
  color: #bfbfbf;
  text-align: center;
}

.staged-hint {
  color: #fa8c16;
}

.preview-action {
  height: auto;
  padding: 0;
  font-size: 12px;
}

.edit-form-area {
  flex: 1;
  min-width: 0;
}

@media (max-width: 768px) {
  .edit-body {
    flex-direction: column;
  }

  .edit-preview {
    flex: none;
    width: 100%;
  }
}
</style>
