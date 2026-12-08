<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { message } from 'ant-design-vue'
import { editSpace } from '../api/space'

const props = defineProps<{
  space: SpaceVO | null
}>()

const emit = defineEmits<{
  saved: [spaceName: string]
}>()

const saving = ref(false)
const form = reactive({
  spaceName: '',
})

function resetForm() {
  form.spaceName = props.space?.spaceName ?? ''
}

watch(() => [props.space?.id, props.space?.spaceName], resetForm, { immediate: true })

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
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存空间信息失败')
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <a-form layout="vertical" class="space-edit-form" @finish="handleSubmit">
    <a-form-item label="空间名称" required>
      <a-input
        v-model:value="form.spaceName"
        placeholder="请输入空间名称"
        :maxlength="30"
        show-count
        allow-clear
        :disabled="saving"
      />
    </a-form-item>
    <p class="form-hint">当前仅支持修改空间名称，空间级别与容量额度暂不支持自助调整。</p>
    <a-space class="form-actions">
      <a-button type="primary" html-type="submit" :loading="saving">保存</a-button>
      <a-button :disabled="saving" @click="resetForm">重置</a-button>
    </a-space>
  </a-form>
</template>

<style scoped>
.space-edit-form {
  max-width: 560px;
  padding-top: 4px;
}

.form-hint {
  margin: -8px 0 20px;
  font-size: 12px;
  color: #8c8c8c;
}

.form-actions {
  display: flex;
  justify-content: flex-end;
}
</style>
