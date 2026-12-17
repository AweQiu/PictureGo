<!-- 批量编辑图片弹窗：设置分类、标签与命名规则（空间图片与公共图库共用） -->
<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { editPictureByBatch, listPictureTagCategory } from '../api/picture'

interface Props {
  open: boolean
  pictures: Array<{ id?: number | string }>
  spaceId?: number | string
}

const props = withDefaults(defineProps<Props>(), {
  pictures: () => [],
})

const emit = defineEmits<{
  (e: 'update:open', value: boolean): void
  (e: 'saved'): void
}>()

const visible = computed({
  get: () => props.open,
  set: (value: boolean) => emit('update:open', value),
})

const loading = ref(false)
const categoryOptions = ref<string[]>([])
const tagOptions = ref<string[]>([])
const form = reactive({
  category: undefined as string | undefined,
  tags: [] as string[],
  nameRule: '',
})

const namePreview = computed(() => {
  const nameRule = form.nameRule.trim()
  if (!nameRule.includes('{序号}')) return ''
  return Array.from({ length: Math.min(3, props.pictures.length) }, (_, index) =>
    nameRule.replace(/\{序号\}/g, String(index + 1)),
  ).join('、')
})

async function fetchTagCategory() {
  try {
    const data = await listPictureTagCategory()
    categoryOptions.value = data.categories ?? []
    tagOptions.value = data.tags ?? []
  } catch (error) {
    console.error('获取分类标签失败', error)
  }
}

onMounted(fetchTagCategory)

watch(
  () => props.open,
  (open) => {
    if (!open) return
    Object.assign(form, {
      category: undefined,
      tags: [],
      nameRule: '',
    })
  },
)

async function handleSubmit() {
  if (props.pictures.length === 0) return
  const category = form.category?.trim()
  const tags = form.tags.map((tag) => tag.trim()).filter(Boolean)
  const nameRule = form.nameRule.trim()
  if (!category) {
    message.warning('请选择或输入图片分类')
    return
  }
  if (tags.length === 0) {
    message.warning('请选择或输入图片标签')
    return
  }
  if (nameRule && !nameRule.includes('{序号}')) {
    message.warning('命名规则需要包含 {序号}')
    return
  }
  loading.value = true
  try {
    await editPictureByBatch({
      pictureIdList: props.pictures
        .map((picture) => picture.id)
        .filter((id): id is number | string => id !== undefined),
      spaceId: props.spaceId,
      category,
      tags,
      nameRule: nameRule || undefined,
    })
    message.success(`已批量编辑当前页 ${props.pictures.length} 张图片`)
    visible.value = false
    emit('saved')
  } catch (error) {
    message.error(error instanceof Error ? error.message : '批量编辑失败')
  } finally {
    loading.value = false
  }
}
</script>

<template>
  <a-modal
    v-model:open="visible"
    title="批量编辑"
    ok-text="确定"
    cancel-text="取消"
    width="520px"
    :confirm-loading="loading"
    centered
    @ok="handleSubmit"
  >
    <a-alert
      :message="`将编辑当前页的 ${pictures.length} 张图片`"
      description="分类和标签将应用到这些图片，命名规则选填。"
      type="info"
      show-icon
      class="batch-edit-tip"
    />
    <a-form layout="vertical">
      <a-form-item label="图片分类" required>
        <a-auto-complete
          v-model:value="form.category"
          placeholder="请选择或输入分类"
          :options="categoryOptions.map((item) => ({ value: item }))"
          allow-clear
        />
      </a-form-item>
      <a-form-item label="图片标签" required>
        <a-select
          v-model:value="form.tags"
          mode="tags"
          placeholder="请选择或输入标签"
          :options="tagOptions.map((item) => ({ value: item, label: item }))"
          allow-clear
        />
      </a-form-item>
      <a-form-item label="命名规则" extra="序号从 1 开始，例如：图片{序号}">
        <a-input
          v-model:value="form.nameRule"
          placeholder="选填，例如：图片{序号}"
          allow-clear
        />
        <p v-if="namePreview" class="batch-name-preview">
          命名预览：{{ namePreview }}
        </p>
      </a-form-item>
    </a-form>
  </a-modal>
</template>

<style scoped>
.batch-edit-tip {
  margin-bottom: 20px;
}

.batch-name-preview {
  margin: 8px 0 0;
  color: #8c8c8c;
  font-size: 12px;
  line-height: 1.5;
}
</style>
