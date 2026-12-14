<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { message } from 'ant-design-vue'
import {
  ArrowLeftOutlined,
  AuditOutlined,
  DeleteOutlined,
  DownloadOutlined,
  EditOutlined,
  ExpandOutlined,
} from '@ant-design/icons-vue'
import {
  deletePicture,
  getPictureById,
  getPictureVOById,
  reviewPicture,
  uploadPicture,
} from '../api/picture'
import { getSpaceVOById } from '../api/space'
import PictureEditModal from '../components/PictureEditModal.vue'
import PictureEditorModal from '../components/PictureEditorModal.vue'
import PictureOutPaintingModal from '../components/PictureOutPaintingModal.vue'
import UserAvatar from '../components/UserAvatar.vue'
import { PIC_REVIEW_STATUS } from '../constants/enums'
import { isPublicSpaceId } from '../constants/space'
import { useUserStore } from '../store/user'
import { formatDateTime, formatFileSize } from '../utils/format'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()

const pictureId = String(route.params.id ?? '')
const picture = ref<PictureVO | null>(null)
const pictureSpace = ref<SpaceVO | null>(null)
const loading = ref(false)
const loadFailed = ref(false)

function handleBack() {
  if (window.history.state.back) {
    router.back()
    return
  }
  router.push({ name: 'home' })
}

const canManage = computed(() => userStore.isAdmin)

function canOperatePicture(permission: 'picture:edit' | 'picture:delete') {
  const target = picture.value
  if (!target) return false
  if (isPublicSpaceId(target.spaceId)) {
    return canManage.value || target.userId === userStore.loginUser?.id
  }
  if (pictureSpace.value?.spaceType === 1) {
    return (pictureSpace.value.permissionList ?? []).includes(permission)
  }
  if (target.spaceId && !pictureSpace.value) return false
  return canManage.value || target.userId === userStore.loginUser?.id
}

const canEditPicture = computed(() => canOperatePicture('picture:edit'))
const canDeletePicture = computed(() => canOperatePicture('picture:delete'))

async function fetchDetail() {
  loading.value = true
  loadFailed.value = false
  pictureSpace.value = null
  try {
    const detail = await getPictureVOById(pictureId)
    picture.value = detail
    if (detail.spaceId && !isPublicSpaceId(detail.spaceId)) {
      try {
        pictureSpace.value = await getSpaceVOById(detail.spaceId)
      } catch (error) {
        message.error(error instanceof Error ? error.message : '加载空间权限失败')
      }
    }
  } catch (error) {
    loadFailed.value = true
    message.error(error instanceof Error ? error.message : '加载图片详情失败')
  } finally {
    loading.value = false
  }
}

// ---------- 下载 ----------
const downloading = ref(false)

async function handleDownload() {
  const target = picture.value
  if (!target) return
  downloading.value = true
  try {
    const response = await fetch(target.url)
    if (!response.ok) throw new Error('下载失败')
    const blob = await response.blob()
    const ext = target.picFormat ? `.${target.picFormat.toLowerCase()}` : ''
    const link = document.createElement('a')
    link.href = URL.createObjectURL(blob)
    link.download = `${target.name || 'picture'}${ext}`
    document.body.appendChild(link)
    link.click()
    link.remove()
    URL.revokeObjectURL(link.href)
    message.success('开始下载')
  } catch {
    // 图片源跨域等原因无法直接下载时，退化为新窗口打开原图
    window.open(target.url, '_blank')
    message.info('已在新窗口打开原图，可右键另存为')
  } finally {
    downloading.value = false
  }
}

// ---------- 图片在线编辑 ----------
const imageEditorVisible = ref(false)
const imageEditorSaving = ref(false)

async function handleEditorSave(file: File) {
  const target = picture.value
  if (!target) return
  if (file.size > 5 * 1024 * 1024) {
    message.error('编辑后的图片大小不能超过 5MB')
    return
  }
  imageEditorSaving.value = true
  try {
    await uploadPicture(file, { id: target.id, spaceId: target.spaceId })
    message.success('图片已保存并重新上传')
    imageEditorVisible.value = false
    await fetchDetail()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '保存图片失败')
  } finally {
    imageEditorSaving.value = false
  }
}

// ---------- AI 扩图 ----------
const outPaintingVisible = ref(false)

async function handleOutPaintingApplied() {
  outPaintingVisible.value = false
  await fetchDetail()
}

// ---------- 编辑信息及重新上传 ----------
const editVisible = ref(false)

// ---------- 删除 ----------
const deleteLoading = ref(false)

async function handleDelete() {
  const target = picture.value
  if (!target) return
  deleteLoading.value = true
  try {
    await deletePicture({ id: target.id })
    message.success(`已删除图片「${target.name}」`)
    router.back()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '删除失败')
  } finally {
    deleteLoading.value = false
  }
}

// ---------- 审核（管理员） ----------
const reviewVisible = ref(false)
const reviewLoading = ref(false)
/** 打开弹窗时的原始审核状态，用于判断是否真的修改了审核结果 */
const reviewOriginStatus = ref<number>(PIC_REVIEW_STATUS.REVIEWING)
const reviewForm = reactive({
  reviewStatus: PIC_REVIEW_STATUS.PASS as number,
  reviewMessage: '',
})

const reviewNeedMessage = computed(
  () => reviewForm.reviewStatus === PIC_REVIEW_STATUS.REJECT,
)

const reviewTitle = computed(() =>
  reviewOriginStatus.value === PIC_REVIEW_STATUS.REVIEWING
    ? `审核图片「${picture.value?.name ?? ''}」`
    : `重新审核图片「${picture.value?.name ?? ''}」`,
)

/** 详情页用的是 PictureVO，不含审核字段，打开弹窗时从管理员接口取当前审核状态 */
async function openReview() {
  const target = picture.value
  if (!target) return
  try {
    const detail = await getPictureById(target.id)
    reviewOriginStatus.value = detail.reviewStatus
    reviewForm.reviewStatus =
      detail.reviewStatus === PIC_REVIEW_STATUS.REVIEWING
        ? PIC_REVIEW_STATUS.PASS
        : detail.reviewStatus
    // 只在拒绝时回显审核意见，避免把「自动过审」当成拒绝理由提交
    reviewForm.reviewMessage =
      detail.reviewStatus === PIC_REVIEW_STATUS.REJECT ? detail.reviewMessage ?? '' : ''
    reviewVisible.value = true
  } catch (error) {
    message.error(error instanceof Error ? error.message : '获取审核状态失败')
  }
}

async function handleReviewSubmit() {
  const target = picture.value
  if (!target) return
  if (
    reviewOriginStatus.value !== PIC_REVIEW_STATUS.REVIEWING &&
    reviewForm.reviewStatus === reviewOriginStatus.value
  ) {
    message.warning('审核状态未改变，请选择不同的审核结果')
    return
  }
  if (reviewNeedMessage.value && !reviewForm.reviewMessage.trim()) {
    message.warning('拒绝时请填写审核意见')
    return
  }
  reviewLoading.value = true
  try {
    await reviewPicture({
      id: target.id,
      reviewStatus: reviewForm.reviewStatus,
      reviewMessage: reviewForm.reviewMessage.trim(),
    })
    message.success('审核完成')
    reviewVisible.value = false
  } catch (error) {
    message.error(error instanceof Error ? error.message : '审核失败')
  } finally {
    reviewLoading.value = false
  }
}

onMounted(() => {
  fetchDetail()
})
</script>

<template>
  <a-button type="text" class="back-button" aria-label="返回上一页" @click="handleBack">
    <template #icon><ArrowLeftOutlined /></template>
    返回
  </a-button>

  <a-spin :spinning="loading">
    <div v-if="picture" class="detail-page">
      <section class="preview-card">
        <h3 class="card-title">图片预览</h3>
        <div class="preview-body">
          <a-image :src="picture.url" :alt="picture.name" class="preview-image" />
        </div>
      </section>

      <section class="info-card">
        <h3 class="card-title">图片信息</h3>
        <ul class="info-list">
          <li class="info-item">
            <span class="info-label">作者</span>
            <span class="info-value author">
              <UserAvatar :src="picture.userVO?.userAvatar" :size="24" />
              <span>{{ picture.userVO?.userName || picture.userVO?.userAccount || '—' }}</span>
            </span>
          </li>
          <li class="info-item">
            <span class="info-label">名称</span>
            <span class="info-value">{{ picture.name || '—' }}</span>
          </li>
          <li class="info-item">
            <span class="info-label">简介</span>
            <span class="info-value">{{ picture.introduction || '—' }}</span>
          </li>
          <li class="info-item">
            <span class="info-label">分类</span>
            <span class="info-value">{{ picture.category || '—' }}</span>
          </li>
          <li class="info-item">
            <span class="info-label">标签</span>
            <span class="info-value">
              <template v-if="picture.tags?.length">
                <a-tag v-for="tag in picture.tags" :key="tag">{{ tag }}</a-tag>
              </template>
              <template v-else>—</template>
            </span>
          </li>
          <li class="info-item">
            <span class="info-label">格式</span>
            <span class="info-value">{{ picture.picFormat || '—' }}</span>
          </li>
          <li class="info-item">
            <span class="info-label">宽度</span>
            <span class="info-value">{{ picture.picWidth || '—' }}</span>
          </li>
          <li class="info-item">
            <span class="info-label">高度</span>
            <span class="info-value">{{ picture.picHeight || '—' }}</span>
          </li>
          <li class="info-item">
            <span class="info-label">宽高比</span>
            <span class="info-value">{{ picture.picScale || '—' }}</span>
          </li>
          <li class="info-item">
            <span class="info-label">大小</span>
            <span class="info-value">{{ formatFileSize(picture.picSize) }}</span>
          </li>
          <li class="info-item">
            <span class="info-label">创建时间</span>
            <span class="info-value">{{ formatDateTime(picture.createTime) }}</span>
          </li>
        </ul>

        <div class="action-row">
          <a-button
            type="primary"
            :loading="downloading"
            @click="handleDownload"
          >
            <template #icon><DownloadOutlined /></template>
            免费下载
          </a-button>
          <a-button v-if="canManage" @click="openReview">
            <template #icon><AuditOutlined /></template>
            审核
          </a-button>
          <template v-if="canEditPicture">
            <a-button @click="editVisible = true">
              <template #icon><EditOutlined /></template>
              编辑信息
            </a-button>
            <a-button @click="imageEditorVisible = true">
              <template #icon><EditOutlined /></template>
              编辑图片
            </a-button>
            <a-button @click="outPaintingVisible = true">
              <template #icon><ExpandOutlined /></template>
              AI 扩图
            </a-button>
          </template>
          <a-popconfirm
            v-if="canDeletePicture"
            title="确定删除该图片吗？"
            ok-text="确定"
            cancel-text="取消"
            @confirm="handleDelete"
          >
            <a-button danger :loading="deleteLoading">
              <template #icon><DeleteOutlined /></template>
              删除
            </a-button>
          </a-popconfirm>
        </div>
      </section>
    </div>
    <a-result
      v-else-if="loadFailed && !loading"
      status="404"
      title="图片不存在或加载失败"
    >
      <template #extra>
        <a-button type="primary" @click="router.push({ name: 'home' })">返回首页</a-button>
      </template>
    </a-result>
  </a-spin>

  <a-modal
    v-model:open="reviewVisible"
    :title="reviewTitle"
    ok-text="提交"
    cancel-text="取消"
    :confirm-loading="reviewLoading"
    centered
    @ok="handleReviewSubmit"
  >
    <a-form layout="vertical">
      <a-form-item label="审核结果" required>
        <a-radio-group v-model:value="reviewForm.reviewStatus">
          <a-radio :value="PIC_REVIEW_STATUS.PASS">通过</a-radio>
          <a-radio :value="PIC_REVIEW_STATUS.REJECT">拒绝</a-radio>
        </a-radio-group>
      </a-form-item>
      <a-form-item label="审核意见" :required="reviewNeedMessage">
        <a-textarea
          v-model:value="reviewForm.reviewMessage"
          :placeholder="reviewNeedMessage ? '请填写拒绝原因' : '选填'"
          :rows="3"
          :maxlength="200"
          show-count
        />
      </a-form-item>
    </a-form>
  </a-modal>

  <PictureEditModal
    v-model:open="editVisible"
    :picture="picture"
    :admin="canManage"
    @saved="fetchDetail"
  />

  <PictureEditorModal
    v-if="picture"
    v-model:open="imageEditorVisible"
    :picture-id="picture.id"
    :space-id="picture.spaceId"
    :image-url="picture.url"
    :image-name="picture.name"
    :saving="imageEditorSaving"
    :collaborative="pictureSpace?.spaceType === 1"
    @save="handleEditorSave"
  />

  <PictureOutPaintingModal
    v-if="picture"
    v-model:open="outPaintingVisible"
    :picture-id="picture.id"
    :space-id="picture.spaceId"
    :image-url="picture.url"
    :image-name="picture.name"
    @applied="handleOutPaintingApplied"
  />
</template>

<style scoped>
.back-button {
  margin-bottom: 16px;
  padding-inline: 0;
}

.detail-page {
  display: flex;
  gap: 20px;
  align-items: flex-start;
}

.preview-card,
.info-card {
  padding: 20px 24px;
  background: #fff;
  border-radius: 12px;
  box-shadow: 0 2px 8px rgba(0, 0, 0, 0.04);
}

.preview-card {
  flex: 0 0 60%;
  min-width: 0;
}

.info-card {
  flex: 1;
  min-width: 360px;
}

.card-title {
  margin: 0 0 16px;
  font-size: 16px;
  font-weight: 600;
  color: #1f2d3d;
}

.preview-body {
  display: flex;
  justify-content: center;
  align-items: center;
  min-height: 200px;
  background: #f7f8fa;
  border-radius: 8px;
  overflow: hidden;
}

.preview-image {
  display: block;
}

.preview-body :deep(.ant-image) {
  display: block;
  max-width: 100%;
}

.preview-body :deep(img) {
  display: block;
  width: auto;
  height: auto;
  max-width: 100%;
  max-height: 62vh;
  object-fit: contain;
}

.info-list {
  display: flex;
  flex-direction: column;
  gap: 12px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.info-item {
  display: flex;
  gap: 12px;
  font-size: 14px;
  line-height: 24px;
}

.info-label {
  flex-shrink: 0;
  width: 70px;
  color: #5e6d82;
  white-space: nowrap;
}

.info-label::after {
  content: '：';
}

.info-value {
  flex: 1;
  min-width: 0;
  color: #1f2d3d;
  word-break: break-all;
}

.info-value.author {
  display: flex;
  align-items: center;
  gap: 8px;
}

.action-row {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-top: 24px;
}

@media (max-width: 900px) {
  .detail-page {
    flex-direction: column;
  }

  .preview-card {
    flex: 0 0 auto;
    width: 100%;
  }

  .info-card {
    width: 100%;
  }
}
</style>
