<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { editSpace } from '../api/space'

const props = defineProps<{
  open: boolean
  space: SpaceVO | null
}>()

const emit = defineEmits<{
  'update:open': [value: boolean]
  saved: [spaceName: string]
}>()

const saving = ref(false)
const form = reactive({
  spaceName: '',
})

watch(
  () => props.open,
  (open) => {
    if (open) {
      form.spaceName = props.space?.spaceName ?? ''
    }
  },
  { immediate: true },
)

async function handleSubmit() {
  const spaceId = props.space?.id
  if (!spaceId || saving.value) return
  const spaceName = form.spaceName.trim()
  if (!spaceName) {
    message.warning('空间名称不能为空')
    return
  }
  if (spaceName.length > 30) {
    message.warning('空间名称不能超过 30 个字符')
    return
  }
  saving.value = true
  try {
    await editSpace({ id: spaceId, spaceName })
    message.success('空间名称已更新')
    emit('saved', spaceName)
    emit('update:open', false)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存空间信息失败')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <a-modal
    :open="open"
    title="编辑空间信息"
    ok-text="保存"
    cancel-text="取消"
    width="480px"
    :confirm-loading="saving"
    :mask-closable="!saving"
    centered
    @ok="handleSubmit"
    @cancel="emit('update:open', false)"
  >
    <a-form layout="vertical">
      <a-form-item label="空间名称" required>
        <a-input
          v-model:value="form.spaceName"
          placeholder="请输入空间名称"
          :maxlength="30"
          show-count
          allow-clear
          :disabled="saving"
          @press-enter="handleSubmit"
        />
      </a-form-item>
      <p class="form-hint">当前仅支持修改空间名称，空间级别与容量额度暂不支持自助调整。</p>
    </a-form>
  </a-modal>
</template>

<style scoped>
.form-hint {
  margin: 0;
  font-size: 12px;
  color: #8c8c8c;
}
</style>
