<script setup lang="ts">
import { computed, inject, onMounted, reactive, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { Modal, message } from 'ant-design-vue'
import { DeleteOutlined, DownOutlined, EditOutlined, SearchOutlined } from '@ant-design/icons-vue'
import {
  deletePicture,
  editPictureByBatch,
  listPictureTagCategory,
  listPictureVOByPage,
} from '../api/picture'
import PictureEditModal from '../components/PictureEditModal.vue'
import PictureUploadPanel from '../components/PictureUploadPanel.vue'
import SpaceAnalyzePanel from '../components/SpaceAnalyzePanel.vue'
import SpaceEditPanel from '../components/SpaceEditPanel.vue'
import TeamMemberPanel from '../components/TeamMemberPanel.vue'
import { addSpace, getSpaceVOById, listSpaceLevel, listSpaceVOByPage } from '../api/space'
import { useUserStore } from '../store/user'
import { formatFileSize } from '../utils/format'

const route = useRoute()
const router = useRouter()
const userStore = useUserStore()
const refreshSpaces = inject<() => Promise<void>>('refreshSpaces')

// ---------- 空间信息 ----------
const space = ref<SpaceVO | null>(null)
const spaceLoading = ref(false)
const activeTab = ref('pictures')
const levelList = ref<SpaceLevel[]>([])
const isTeamSpace = computed(() => route.name === 'teamSpace')
const canManageMembers = computed(
  () =>
    isTeamSpace.value &&
    (space.value?.permissionList ?? []).includes('spaceUser:manage'),
)
const canUploadPictures = computed(
  () =>
    !isTeamSpace.value ||
    (space.value?.permissionList ?? []).includes('picture:upload'),
)
const canEditPictures = computed(
  () =>
    !isTeamSpace.value ||
    (space.value?.permissionList ?? []).includes('picture:edit'),
)
const canDeletePictures = computed(
  () =>
    !isTeamSpace.value ||
    (space.value?.permissionList ?? []).includes('picture:delete'),
)

const levelText = computed(() => {
  if (!space.value) return ''
  return levelList.value.find((level) => level.value === space.value?.spaceLevel)?.text ?? ''
})

const sizePercent = computed(() => {
  if (!space.value?.maxSize) return 0
  return Math.min(100, Math.round((space.value.totalSize / space.value.maxSize) * 100))
})

const countPercent = computed(() => {
  if (!space.value?.maxCount) return 0
  return Math.min(100, Math.round((space.value.totalCount / space.value.maxCount) * 100))
})

let privateSpaceCreation: Promise<SpaceVO> | null = null

function createPrivateSpace() {
  if (!privateSpaceCreation) {
    privateSpaceCreation = addSpace({ spaceType: 0, spaceLevel: 0 })
      .then((spaceId) => getSpaceVOById(spaceId))
      .finally(() => {
        privateSpaceCreation = null
      })
  }
  return privateSpaceCreation
}

async function fetchMySpace() {
  const userId = userStore.loginUser?.id
  if (!userId) return
  spaceLoading.value = true
  space.value = null
  try {
    if (isTeamSpace.value) {
      const spaceId = route.params.id
      if (typeof spaceId !== 'string') return
      const teamSpace = await getSpaceVOById(spaceId)
      if (teamSpace.spaceType !== 1) {
        throw new Error('目标空间不是团队空间')
      }
      space.value = teamSpace
      return
    }
    const page = await listSpaceVOByPage({
      userId,
      spaceType: 0,
      current: 1,
      pageSize: 1,
    })
    const own = page.records?.[0]
    if (own) {
      // 通过 /space/get/vo 获取空间完整信息
      space.value = await getSpaceVOById(own.id)
      return
    }
    space.value = await createPrivateSpace()
    message.success('私人空间已自动创建')
    void refreshSpaces?.()
  } catch (error) {
    message.error(
      error instanceof Error
        ? error.message
        : isTeamSpace.value
          ? '获取团队空间失败'
          : '获取私人空间失败',
    )
  } finally {
    spaceLoading.value = false
  }
}

async function fetchLevels() {
  try {
    levelList.value = (await listSpaceLevel()) ?? []
  } catch (error) {
    console.error('获取空间级别失败', error)
  }
}

// ---------- 空间内图片 ----------
const pictureList = ref<PictureVO[]>([])
const listLoading = ref(false)
const total = ref(0)
const pagination = reactive({ current: 1, pageSize: 12 })
const filtersVisible = ref(false)
const queryForm = reactive({
  searchText: '',
  category: undefined as string | undefined,
  tags: [] as string[],
  editTimeRange: [] as string[],
  picWidth: undefined as number | undefined,
  picHeight: undefined as number | undefined,
  picFormat: '',
})

function toIsoDateTime(value?: string) {
  if (!value) return undefined
  const date = new Date(value.replace(' ', 'T'))
  return Number.isNaN(date.getTime()) ? undefined : date.toISOString()
}

async function fetchPictures() {
  if (!space.value) return
  listLoading.value = true
  try {
    const page = await listPictureVOByPage({
      current: pagination.current,
      pageSize: pagination.pageSize,
      spaceId: space.value.id,
      searchText: queryForm.searchText.trim() || undefined,
      category: queryForm.category?.trim() || undefined,
      tags: queryForm.tags.length > 0 ? queryForm.tags : undefined,
      startEditTime: toIsoDateTime(queryForm.editTimeRange[0]),
      endEditTime: toIsoDateTime(queryForm.editTimeRange[1]),
      picWidth: queryForm.picWidth,
      picHeight: queryForm.picHeight,
      picFormat: queryForm.picFormat.trim() || undefined,
    })
    pictureList.value = page.records ?? []
    total.value = Number(page.total ?? 0)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '加载图片失败')
  } finally {
    listLoading.value = false
  }
}

function handleSearch() {
  pagination.current = 1
  fetchPictures()
}

function handleReset() {
  Object.assign(queryForm, {
    searchText: '',
    category: undefined,
    tags: [],
    editTimeRange: [],
    picWidth: undefined,
    picHeight: undefined,
    picFormat: '',
  })
  handleSearch()
}

function handlePageChange(page: number, pageSize: number) {
  pagination.current = page
  pagination.pageSize = pageSize
  fetchPictures()
}

function openDetail(picture: PictureVO) {
  router.push({ name: 'pictureDetail', params: { id: picture.id } })
}

function openPictureSearch(picture: PictureVO) {
  router.push({ name: 'pictureSearch', params: { id: picture.id } })
}

// ---------- 编辑信息及重新上传 ----------
const categoryOptions = ref<string[]>([])
const tagOptions = ref<string[]>([])
const editVisible = ref(false)
const editingPicture = ref<PictureVO | null>(null)

async function fetchTagCategory() {
  try {
    const data = await listPictureTagCategory()
    categoryOptions.value = data.categories ?? []
    tagOptions.value = data.tags ?? []
  } catch (error) {
    console.error('获取分类标签失败', error)
  }
}

function openEdit(picture: PictureVO) {
  editingPicture.value = picture
  editVisible.value = true
}

function handleEditSaved() {
  fetchPictures()
  fetchMySpace()
}

function handleUploaded() {
  pagination.current = 1
  fetchPictures()
  fetchMySpace()
}

function handleSpaceSaved(spaceName: string) {
  if (space.value) {
    space.value = { ...space.value, spaceName }
  }
  void refreshSpaces?.()
}

// ---------- 批量编辑 ----------
const batchEditVisible = ref(false)
const batchEditLoading = ref(false)
const batchEditForm = reactive({
  category: undefined as string | undefined,
  tags: [] as string[],
  nameRule: '',
})

const batchNamePreview = computed(() => {
  const nameRule = batchEditForm.nameRule.trim()
  if (!nameRule.includes('{序号}')) return ''
  return Array.from({ length: Math.min(3, pictureList.value.length) }, (_, index) =>
    nameRule.replace(/\{序号\}/g, String(index + 1)),
  ).join('、')
})

function openBatchEdit() {
  if (pictureList.value.length === 0) {
    message.warning('当前页暂无可编辑图片')
    return
  }
  Object.assign(batchEditForm, {
    category: undefined,
    tags: [],
    nameRule: '',
  })
  batchEditVisible.value = true
}

async function handleBatchEditSubmit() {
  if (!space.value || pictureList.value.length === 0) return
  const category = batchEditForm.category?.trim()
  const tags = batchEditForm.tags.map((tag) => tag.trim()).filter(Boolean)
  const nameRule = batchEditForm.nameRule.trim()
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
  batchEditLoading.value = true
  try {
    await editPictureByBatch({
      pictureIdList: pictureList.value.map((picture) => picture.id),
      spaceId: space.value.id,
      category,
      tags,
      nameRule: nameRule || undefined,
    })
    message.success(`已批量编辑当前页 ${pictureList.value.length} 张图片`)
    batchEditVisible.value = false
    fetchPictures()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '批量编辑失败')
  } finally {
    batchEditLoading.value = false
  }
}

// ---------- 删除图片 ----------
function confirmDelete(picture: PictureVO) {
  Modal.confirm({
    title: '删除图片',
    content: `确定删除图片「${picture.name}」吗？`,
    okText: '确定',
    cancelText: '取消',
    onOk: async () => {
      try {
        await deletePicture({ id: picture.id })
        message.success('图片已删除')
        if (pictureList.value.length === 1 && pagination.current > 1) {
          pagination.current -= 1
        }
        fetchPictures()
        fetchMySpace()
      } catch (error) {
        message.error(error instanceof Error ? error.message : '删除失败')
      }
    },
  })
}

async function initializeSpace() {
  activeTab.value = 'pictures'
  await fetchMySpace()
  fetchPictures()
}

watch(() => route.fullPath, initializeSpace)

onMounted(() => {
  fetchLevels()
  fetchTagCategory()
  initializeSpace()
})
</script>

<template>
  <a-spin :spinning="spaceLoading">
    <a-card v-if="space" :bordered="false" class="space-card">
      <div class="space-header">
        <div class="space-title">
          <span class="space-name">{{ space.spaceName || '我的空间' }}</span>
          <a-tag v-if="levelText" color="blue">{{ levelText }}</a-tag>
          <a-tag v-if="isTeamSpace" color="cyan">团队空间</a-tag>
        </div>
      </div>
      <div class="space-usage">
        <div class="usage-item">
          <span class="usage-label">容量</span>
          <a-progress :percent="sizePercent" size="small" class="usage-bar" />
          <span class="usage-text">
            {{ formatFileSize(space.totalSize) }} / {{ formatFileSize(space.maxSize) }}
          </span>
        </div>
        <div class="usage-item">
          <span class="usage-label">数量</span>
          <a-progress :percent="countPercent" size="small" class="usage-bar" />
          <span class="usage-text">{{ space.totalCount }} / {{ space.maxCount }} 张</span>
        </div>
      </div>
      <a-tabs v-model:activeKey="activeTab" class="space-tabs">
        <a-tab-pane key="pictures" tab="图片列表" />
        <a-tab-pane v-if="canUploadPictures" key="upload" tab="上传图片" />
        <a-tab-pane key="detail" tab="空间详情" />
        <a-tab-pane v-if="!isTeamSpace || canManageMembers" key="edit" tab="编辑空间" />
        <a-tab-pane v-if="canManageMembers" key="members" tab="成员管理" />
      </a-tabs>
    </a-card>

    <a-card v-if="space" :bordered="false" class="picture-card">
      <template v-if="activeTab === 'pictures'">
        <a-form layout="vertical" class="query-form">
          <div class="query-primary-row">
            <a-form-item label="名称 / 简介" class="query-name">
              <a-input
                v-model:value="queryForm.searchText"
                placeholder="输入名称或简介关键词"
                allow-clear
                @press-enter="handleSearch"
              >
                <template #prefix>
                  <SearchOutlined />
                </template>
              </a-input>
            </a-form-item>
            <div class="query-primary-actions">
              <a-button type="primary" @click="handleSearch">搜索</a-button>
              <a-button
                v-if="canEditPictures"
                :disabled="pictureList.length === 0"
                @click="openBatchEdit"
              >
                批量编辑
              </a-button>
            </div>
          </div>
        <div class="filter-toggle-row">
          <a-button
            class="filter-toggle"
            :aria-expanded="filtersVisible"
            @click="filtersVisible = !filtersVisible"
          >
            筛选
            <DownOutlined class="filter-toggle-icon" :class="{ 'is-open': filtersVisible }" />
          </a-button>
        </div>
        <div v-if="filtersVisible" class="query-grid">
          <a-form-item label="分类">
            <a-select
              v-model:value="queryForm.category"
              placeholder="选择分类"
              show-search
              option-filter-prop="label"
              :options="categoryOptions.map((item) => ({ value: item, label: item }))"
              allow-clear
            />
          </a-form-item>
          <a-form-item label="标签">
            <a-select
              v-model:value="queryForm.tags"
              mode="multiple"
              placeholder="选择标签"
              :options="tagOptions.map((item) => ({ value: item, label: item }))"
              :max-tag-count="2"
              allow-clear
            />
          </a-form-item>
          <a-form-item label="最后编辑时间" class="query-time">
            <a-range-picker
              v-model:value="queryForm.editTimeRange"
              :show-time="{ format: 'HH:mm:ss' }"
              format="YYYY-MM-DD HH:mm:ss"
              value-format="YYYY-MM-DD HH:mm:ss"
              :placeholder="['开始时间', '结束时间']"
              class="query-range"
            />
          </a-form-item>
          <a-form-item label="宽度（px）">
            <a-input-number
              v-model:value="queryForm.picWidth"
              :min="1"
              :precision="0"
              placeholder="精确宽度"
              class="query-number"
            />
          </a-form-item>
          <a-form-item label="高度（px）">
            <a-input-number
              v-model:value="queryForm.picHeight"
              :min="1"
              :precision="0"
              placeholder="精确高度"
              class="query-number"
            />
          </a-form-item>
          <a-form-item label="格式">
            <a-input
              v-model:value="queryForm.picFormat"
              placeholder="例如 webp、jpg、png"
              allow-clear
              @press-enter="handleSearch"
            />
          </a-form-item>
          <div class="query-actions">
            <a-button @click="handleReset">重置</a-button>
          </div>
        </div>
      </a-form>

      <a-spin :spinning="listLoading">
        <div v-if="pictureList.length > 0" class="gallery-grid">
          <div v-for="picture in pictureList" :key="picture.id" class="gallery-card">
            <div
              class="gallery-cover"
              role="button"
              tabindex="0"
              @click="openDetail(picture)"
              @keydown.enter="openDetail(picture)"
            >
              <img :src="picture.thumbnailUrl || picture.url" :alt="picture.name" loading="lazy" />
              <div class="gallery-overlay">
                <span class="gallery-name" :title="picture.name">{{ picture.name }}</span>
                <div v-if="picture.tags?.length" class="gallery-tags">
                  <span v-for="tag in picture.tags" :key="tag" class="tag-chip">{{ tag }}</span>
                </div>
              </div>
            </div>
            <div class="gallery-actions">
              <a-button
                type="text"
                size="small"
                class="action-btn"
                @click.stop="openPictureSearch(picture)"
              >
                <template #icon><SearchOutlined /></template>
                搜图
              </a-button>
              <a-button
                v-if="canEditPictures"
                type="text"
                size="small"
                class="action-btn"
                @click.stop="openEdit(picture)"
              >
                <template #icon><EditOutlined /></template>
                编辑
              </a-button>
              <a-button
                v-if="canDeletePictures"
                type="text"
                size="small"
                danger
                class="action-btn"
                @click.stop="confirmDelete(picture)"
              >
                <template #icon><DeleteOutlined /></template>
                删除
              </a-button>
            </div>
          </div>
        </div>
        <a-empty v-else-if="!listLoading" class="picture-empty" description="空间内暂无图片" />
      </a-spin>

        <div v-if="total > 0" class="list-pagination">
          <a-pagination
            :current="pagination.current"
            :page-size="pagination.pageSize"
            :total="total"
            show-quick-jumper
            @change="handlePageChange"
          />
        </div>
      </template>
      <PictureUploadPanel
        v-else-if="activeTab === 'upload'"
        :key="space.id"
        :space-id="space.id"
        @uploaded="handleUploaded"
      />
      <SpaceAnalyzePanel
        v-else-if="activeTab === 'detail'"
        :space-id="space.id"
        :active="activeTab === 'detail'"
      />
      <SpaceEditPanel
        v-else-if="activeTab === 'edit'"
        :space="space"
        @saved="handleSpaceSaved"
      />
      <TeamMemberPanel
        v-else-if="activeTab === 'members'"
        :key="space.id"
        :space-id="space.id"
      />
    </a-card>

    <a-card v-else-if="!spaceLoading" :bordered="false" class="space-card">
      <a-empty
        :description="isTeamSpace ? '团队空间不存在或你无权访问' : '私人空间暂时无法使用，请刷新重试'"
      />
    </a-card>
  </a-spin>

  <a-modal
    v-model:open="batchEditVisible"
    title="批量编辑"
    ok-text="确定"
    cancel-text="取消"
    width="520px"
    :confirm-loading="batchEditLoading"
    centered
    @ok="handleBatchEditSubmit"
  >
    <a-alert
      :message="`将编辑当前页的 ${pictureList.length} 张图片`"
      description="分类和标签将应用到这些图片，命名规则选填。"
      type="info"
      show-icon
      class="batch-edit-tip"
    />
    <a-form layout="vertical">
      <a-form-item label="图片分类" required>
        <a-auto-complete
          v-model:value="batchEditForm.category"
          placeholder="请选择或输入分类"
          :options="categoryOptions.map((item) => ({ value: item }))"
          allow-clear
        />
      </a-form-item>
      <a-form-item label="图片标签" required>
        <a-select
          v-model:value="batchEditForm.tags"
          mode="tags"
          placeholder="请选择或输入标签"
          :options="tagOptions.map((item) => ({ value: item, label: item }))"
          allow-clear
        />
      </a-form-item>
      <a-form-item label="命名规则" extra="序号从 1 开始，例如：图片{序号}">
        <a-input
          v-model:value="batchEditForm.nameRule"
          placeholder="选填，例如：图片{序号}"
          allow-clear
        />
        <p v-if="batchNamePreview" class="batch-name-preview">
          命名预览：{{ batchNamePreview }}
        </p>
      </a-form-item>
    </a-form>
  </a-modal>

  <PictureEditModal
    v-model:open="editVisible"
    :picture="editingPicture"
    :name-required="false"
    :introduction-maxlength="800"
    @saved="handleEditSaved"
  />

</template>

<style scoped>
.space-card,
.picture-card {
  border-radius: 12px;
}

.picture-card {
  margin-top: 16px;
}

.space-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.space-title {
  display: flex;
  align-items: center;
  gap: 10px;
  min-width: 0;
}

.space-name {
  overflow: hidden;
  font-size: 18px;
  font-weight: 600;
  color: #1f2d3d;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.space-usage {
  display: flex;
  flex-wrap: wrap;
  gap: 12px 48px;
  margin-top: 16px;
}

.usage-item {
  display: flex;
  flex: 1;
  align-items: center;
  gap: 10px;
  min-width: 260px;
}

.usage-label {
  flex-shrink: 0;
  font-size: 13px;
  color: #5e6d82;
}

.usage-bar {
  flex: 1;
  margin: 0;
}

.usage-text {
  flex-shrink: 0;
  font-size: 12px;
  color: #8c8c8c;
  white-space: nowrap;
}

.space-tabs {
  margin-top: 16px;
}

.space-tabs :deep(.ant-tabs-nav) {
  margin-bottom: 0;
}

.query-form {
  margin-bottom: 16px;
}

.query-primary-row {
  display: grid;
  grid-template-columns: minmax(0, 1fr) auto;
  gap: 16px;
}

.query-primary-row .query-name {
  margin-bottom: 0;
}

.query-primary-actions {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
  padding-top: 30px;
}

.filter-toggle-row {
  display: flex;
  margin: 12px 0 16px;
}

.filter-toggle {
  display: inline-flex;
  align-items: center;
  gap: 6px;
}

.filter-toggle-icon {
  font-size: 12px;
  transition: transform 0.2s;
}

.filter-toggle-icon.is-open {
  transform: rotate(180deg);
}

.query-grid {
  display: grid;
  grid-template-columns: repeat(4, minmax(160px, 1fr));
  gap: 0 16px;
}

.query-time {
  grid-column: span 2;
}

.query-range,
.query-number {
  width: 100%;
}

.query-actions {
  display: flex;
  align-items: flex-start;
  justify-content: flex-end;
  gap: 8px;
  padding-top: 30px;
  margin-bottom: 24px;
}

.gallery-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(240px, 1fr));
  gap: 20px;
}

/* 与首页一致的图片卡片 */
.gallery-card {
  position: relative;
  overflow: hidden;
  border-radius: 14px;
  background: #fff;
  box-shadow: 0 2px 10px rgba(0, 0, 0, 0.05);
  transition:
    transform 0.2s,
    box-shadow 0.2s;
}

.gallery-card:hover {
  transform: translateY(-3px);
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.1);
}

.gallery-card:focus-within {
  box-shadow: 0 8px 24px rgba(0, 0, 0, 0.1);
}

.gallery-cover {
  position: relative;
  aspect-ratio: 3 / 4;
  background: #f2f4f7;
  cursor: pointer;
}

.gallery-cover img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.35s ease;
}

.gallery-card:hover .gallery-cover img {
  transform: scale(1.04);
}

.gallery-overlay {
  position: absolute;
  right: 0;
  bottom: 0;
  left: 0;
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 32px 10px 10px;
  background: linear-gradient(180deg, rgba(0, 0, 0, 0) 0%, rgba(0, 0, 0, 0.55) 100%);
  pointer-events: none;
  transition: padding-bottom 0.25s ease;
}

/* 悬停时为底部上浮的操作按钮让出空间，避免遮挡名称/标签 */
.gallery-card:hover .gallery-overlay,
.gallery-card:focus-within .gallery-overlay {
  padding-bottom: 52px;
}

.gallery-name {
  overflow: hidden;
  font-size: 13px;
  line-height: 1.3;
  color: #fff;
  text-overflow: ellipsis;
  white-space: nowrap;
  opacity: 0;
  transition: opacity 0.2s;
}

.gallery-card:hover .gallery-name,
.gallery-card:focus-within .gallery-name {
  opacity: 1;
}

.gallery-tags {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
}

.tag-chip {
  padding: 0 7px;
  font-size: 11px;
  line-height: 18px;
  color: #fff;
  background: rgba(255, 255, 255, 0.24);
  border-radius: 999px;
  backdrop-filter: blur(4px);
}

/* 编辑/删除：默认沉到卡片底部之外，鼠标移入时从底部上浮，移出下沉隐藏 */
.gallery-actions {
  position: absolute;
  right: 0;
  bottom: 0;
  left: 0;
  display: flex;
  justify-content: flex-end;
  gap: 2px;
  padding: 6px 8px;
  background: linear-gradient(180deg, rgba(0, 0, 0, 0) 0%, rgba(0, 0, 0, 0.72) 55%);
  opacity: 0;
  transform: translateY(100%);
  transition:
    transform 0.25s ease,
    opacity 0.2s ease;
}

.gallery-card:hover .gallery-actions,
.gallery-card:focus-within .gallery-actions {
  opacity: 1;
  transform: translateY(0);
}

.gallery-actions .action-btn {
  color: #fff;
}

.gallery-actions .action-btn:hover {
  color: #fff;
  background: rgba(255, 255, 255, 0.18);
}

.gallery-actions .action-btn.ant-btn-dangerous {
  color: #ffa39e;
}

.gallery-actions .action-btn.ant-btn-dangerous:hover {
  color: #ffccc7;
  background: rgba(255, 77, 79, 0.3);
}

/* 触屏设备没有 hover，直接展示操作按钮和名称 */
@media (hover: none) {
  .gallery-overlay {
    padding-bottom: 52px;
  }

  .gallery-name,
  .gallery-actions {
    opacity: 1;
  }

  .gallery-actions {
    transform: translateY(0);
  }
}

.picture-empty {
  margin: 60px 0;
}

.list-pagination {
  display: flex;
  justify-content: center;
  margin-top: 20px;
}

.batch-edit-tip {
  margin-bottom: 20px;
}

.batch-name-preview {
  margin: 8px 0 0;
  color: #8c8c8c;
  font-size: 12px;
  line-height: 1.5;
}

@media (max-width: 768px) {
  .query-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }
}

@media (max-width: 480px) {
  .query-primary-row,
  .query-grid {
    grid-template-columns: 1fr;
  }

  .query-primary-row {
    gap: 0;
  }

  .query-primary-actions {
    justify-content: flex-end;
    padding-top: 0;
    margin-top: 12px;
  }

  .query-time {
    grid-column: span 1;
  }

  .query-actions {
    padding-top: 0;
  }
}
</style>
