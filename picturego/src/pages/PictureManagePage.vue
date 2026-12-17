<!-- 全站图片管理（仅管理员），由 PicturePublicPage 的「全站图片」标签页内嵌使用 -->
<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { Modal, message } from 'ant-design-vue'
import {
  AuditOutlined,
  DeleteOutlined,
  DownOutlined,
  EditOutlined,
  FileSearchOutlined,
  ReloadOutlined,
  SearchOutlined,
} from '@ant-design/icons-vue'
import type { TablePaginationConfig } from 'ant-design-vue'
import {
  deletePicture,
  listPictureByPage,
  listPictureTagCategory,
  reviewPicture,
} from '../api/picture'
import { getUserVOById } from '../api/user'
import PictureBatchEditModal from '../components/PictureBatchEditModal.vue'
import PictureEditModal from '../components/PictureEditModal.vue'
import { PUBLIC_SPACE_ID } from '../constants/space'
import {
  PIC_REVIEW_STATUS,
  PIC_REVIEW_STATUS_COLOR,
  PIC_REVIEW_STATUS_OPTIONS,
  PIC_REVIEW_STATUS_TEXT,
} from '../constants/enums'
import { formatDateTime, formatFileSize } from '../utils/format'

const router = useRouter()

// ---------- 查询与分页 ----------
const queryForm = reactive({
  searchText: '',
  category: undefined as string | undefined,
  tags: [] as string[],
  reviewStatus: undefined as number | undefined,
  userId: undefined as number | undefined,
})

const pictureList = ref<Picture[]>([])
const loading = ref(false)
const total = ref(0)
const pagination = reactive({
  current: 1,
  pageSize: 10,
})

/** 分类 / 标签候选值 */
const categoryOptions = ref<string[]>([])
const tagOptions = ref<string[]>([])

async function fetchTagCategory() {
  try {
    const data = await listPictureTagCategory()
    categoryOptions.value = data.categories ?? []
    tagOptions.value = data.tags ?? []
  } catch (error) {
    console.error('获取分类标签失败', error)
  }
}

/** 审核人 ID -> 展示名（后端 Picture 只返回 reviewerId，这里按需查出用户名） */
const reviewerNames = reactive<Record<string, string>>({})

async function resolveReviewerNames(records: Picture[]) {
  const ids = Array.from(
    new Set(records.map((record) => record.reviewerId).filter(Boolean)),
  )
  await Promise.all(
    ids.map(async (id) => {
      if (id in reviewerNames) return
      try {
        const user = await getUserVOById(id)
        reviewerNames[id] = user.userName || user.userAccount || id
      } catch {
        reviewerNames[id] = ''
      }
    }),
  )
}

async function fetchData() {
  loading.value = true
  try {
    const page = await listPictureByPage({
      current: pagination.current,
      pageSize: pagination.pageSize,
      spaceId: PUBLIC_SPACE_ID,
      searchText: queryForm.searchText || undefined,
      category: queryForm.category || undefined,
      tags: queryForm.tags.length > 0 ? queryForm.tags : undefined,
      reviewStatus: queryForm.reviewStatus,
      userId: queryForm.userId,
    })
    const records = page.records ?? []
    pictureList.value = records
    total.value = Number(page.total ?? 0)
    selectedRowKeys.value = []
    selectedRows.value = []
    await resolveReviewerNames(records)
  } catch (error) {
    message.error(error instanceof Error ? error.message : '查询图片失败')
  } finally {
    loading.value = false
  }
}

function handleSearch() {
  pagination.current = 1
  fetchData()
}

function handleReset() {
  queryForm.searchText = ''
  queryForm.category = undefined
  queryForm.tags = []
  queryForm.reviewStatus = undefined
  queryForm.userId = undefined
  handleSearch()
}

function handleTableChange(pager: TablePaginationConfig) {
  pagination.current = pager.current ?? 1
  pagination.pageSize = pager.pageSize ?? 10
  fetchData()
}

onMounted(() => {
  fetchData()
  fetchTagCategory()
})

// ---------- 工具 ----------
function parseTags(tags: string | string[]): string[] {
  if (Array.isArray(tags)) return tags
  try {
    const parsed = JSON.parse(tags)
    return Array.isArray(parsed) ? parsed : []
  } catch {
    return []
  }
}

// ---------- 表格 ----------
const columns = [
  { title: 'ID', dataIndex: 'id', key: 'id', width: 130, ellipsis: true },
  { title: '图片', dataIndex: 'url', key: 'url', width: 90 },
  { title: '名称', dataIndex: 'name', key: 'name', width: 150, ellipsis: true },
  {
    title: '简介',
    dataIndex: 'introduction',
    key: 'introduction',
    width: 170,
    ellipsis: true,
  },
  { title: '分类', dataIndex: 'category', key: 'category', width: 90, ellipsis: true },
  { title: '标签', dataIndex: 'tags', key: 'tags', width: 130 },
  { title: '图片信息', key: 'picInfo', width: 120 },
  { title: '用户ID', dataIndex: 'userId', key: 'userId', width: 120, ellipsis: true },
  { title: '审核结果', key: 'review', width: 220 },
  { title: '创建时间', dataIndex: 'createTime', key: 'createTime', width: 170 },
  { title: '编辑时间', dataIndex: 'updateTime', key: 'updateTime', width: 170 },
  { title: '操作', key: 'action', width: 300, fixed: 'right' as const },
]

// ---------- 编辑信息及重新上传 ----------
const editVisible = ref(false)
const editingPicture = ref<Picture | null>(null)

// ---------- 批量编辑（仅分类、标签、重命名） ----------
const batchEditVisible = ref(false)
const batchDeleting = ref(false)
const selectedRowKeys = ref<(number | string)[]>([])
const selectedRows = ref<Picture[]>([])
const rowSelection = computed(() => ({
  selectedRowKeys: selectedRowKeys.value,
  onChange: (keys: (number | string)[], rows: Picture[]) => {
    selectedRowKeys.value = keys
    selectedRows.value = rows
  },
}))

function openBatchEdit() {
  if (selectedRows.value.length === 0) {
    message.warning('请先勾选当前页要编辑的图片')
    return
  }
  batchEditVisible.value = true
}

function handleBatchEditSaved() {
  fetchData()
}

function handleBatchMenuClick({ key }: { key: string | number }) {
  if (selectedRows.value.length === 0 || batchDeleting.value) return
  if (key === 'edit') {
    openBatchEdit()
  } else if (key === 'delete') {
    handleBatchDelete()
  }
}

/** 批量删除：前端分批调用单张删除接口（限制并发，部分失败不影响其它图片） */
const BATCH_DELETE_CONCURRENCY = 5

async function handleBatchDelete() {
  if (selectedRows.value.length === 0) return
  const ids = selectedRows.value
    .map((picture) => picture.id)
    .filter((id): id is string => id !== undefined && id !== '')
  if (ids.length === 0) return
  const deleteAllCurrentPage =
    ids.length === pictureList.value.length && pagination.current > 1
  Modal.confirm({
    title: '批量删除',
    content: `确定删除选中的 ${ids.length} 张图片吗？删除后不可恢复`,
    okText: '删除',
    okType: 'danger',
    cancelText: '取消',
    centered: true,
    onOk: async () => {
      batchDeleting.value = true
      try {
        const results: PromiseSettledResult<boolean>[] = []
        for (let i = 0; i < ids.length; i += BATCH_DELETE_CONCURRENCY) {
          const chunk = ids.slice(i, i + BATCH_DELETE_CONCURRENCY)
          results.push(
            ...(await Promise.allSettled(chunk.map((id) => deletePicture({ id })))),
          )
        }
        const successCount = results.filter((result) => result.status === 'fulfilled').length
        const failCount = ids.length - successCount
        if (failCount === 0) {
          message.success(`已删除 ${successCount} 张图片`)
        } else {
          message.warning(`成功删除 ${successCount} 张，失败 ${failCount} 张，可刷新后重试`)
        }
        if (failCount === 0 && deleteAllCurrentPage) {
          pagination.current -= 1
        }
        fetchData()
      } finally {
        batchDeleting.value = false
      }
    },
  })
}

function openEdit(record: Picture) {
  editingPicture.value = record
  editVisible.value = true
}

// ---------- 审核 ----------
const reviewVisible = ref(false)
const reviewLoading = ref(false)
/** 打开弹窗时的原始审核状态，用于判断是否真的修改了审核结果 */
const reviewOriginStatus = ref<number>(PIC_REVIEW_STATUS.REVIEWING)
const reviewForm = reactive({
  id: '' as string,
  name: '',
  reviewStatus: PIC_REVIEW_STATUS.PASS as number,
  reviewMessage: '',
})

const reviewTitle = computed(() =>
  reviewOriginStatus.value === PIC_REVIEW_STATUS.REVIEWING
    ? `审核图片「${reviewForm.name}」`
    : `重新审核图片「${reviewForm.name}」`,
)

function openReview(record: Picture) {
  reviewOriginStatus.value = record.reviewStatus
  Object.assign(reviewForm, {
    id: record.id,
    name: record.name,
    // 已审核的图片允许重新审核，表单回显当前审核结果
    reviewStatus:
      record.reviewStatus === PIC_REVIEW_STATUS.REVIEWING
        ? PIC_REVIEW_STATUS.PASS
        : record.reviewStatus,
    // 只在拒绝时回显审核意见，避免把「自动过审」当成拒绝理由提交
    reviewMessage:
      record.reviewStatus === PIC_REVIEW_STATUS.REJECT ? record.reviewMessage ?? '' : '',
  })
  reviewVisible.value = true
}

const reviewNeedMessage = computed(
  () => reviewForm.reviewStatus === PIC_REVIEW_STATUS.REJECT,
)

async function handleReviewSubmit() {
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
      id: reviewForm.id,
      reviewStatus: reviewForm.reviewStatus,
      // 提交空字符串以清空上一次的审核意见，避免通过后仍显示旧的拒绝理由
      reviewMessage: reviewForm.reviewMessage.trim(),
    })
    message.success('审核完成')
    reviewVisible.value = false
    fetchData()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '审核失败')
  } finally {
    reviewLoading.value = false
  }
}

// ---------- 删除 ----------
async function handleDelete(record: Picture) {
  try {
    await deletePicture({ id: record.id })
    message.success(`已删除图片「${record.name}」`)
    if (pictureList.value.length === 1 && pagination.current > 1) {
      pagination.current -= 1
    }
    fetchData()
  } catch (error) {
    message.error(error instanceof Error ? error.message : '删除失败')
  }
}

</script>

<template>
  <div class="picture-manage">
    <div class="toolbar">
      <a-input
        v-model:value="queryForm.searchText"
        class="toolbar-keyword"
        placeholder="搜索图片名称 / 简介"
        allow-clear
        @press-enter="handleSearch"
      >
        <template #prefix>
          <SearchOutlined />
        </template>
      </a-input>
      <a-select
        v-model:value="queryForm.category"
        class="toolbar-select"
        placeholder="按分类筛选"
        allow-clear
        :options="categoryOptions.map((item) => ({ value: item, label: item }))"
      />
      <a-select
        v-model:value="queryForm.tags"
        class="toolbar-tags"
        placeholder="按标签筛选"
        mode="multiple"
        allow-clear
        :max-tag-count="1"
        :options="tagOptions.map((item) => ({ value: item, label: item }))"
      />
      <a-select
        v-model:value="queryForm.reviewStatus"
        class="toolbar-select"
        placeholder="按审核状态筛选"
        allow-clear
        :options="PIC_REVIEW_STATUS_OPTIONS"
      />
      <a-input-number
        v-model:value="queryForm.userId"
        class="toolbar-user-id"
        placeholder="用户ID"
        :min="1"
        :controls="false"
      />
      <a-button type="primary" @click="handleSearch">搜索</a-button>
      <a-button @click="handleReset">重置</a-button>
      <a-button class="toolbar-refresh" @click="fetchData">
        <template #icon><ReloadOutlined /></template>
        刷新
      </a-button>
      <a-dropdown :disabled="selectedRows.length === 0 || batchDeleting">
        <a-button
          :disabled="selectedRows.length === 0 || batchDeleting"
          :loading="batchDeleting"
        >
          批量操作{{ selectedRows.length > 0 ? `（${selectedRows.length}）` : '' }}
          <DownOutlined />
        </a-button>
        <template #overlay>
          <a-menu @click="handleBatchMenuClick">
            <a-menu-item key="edit">编辑</a-menu-item>
            <a-menu-item key="delete" danger>删除</a-menu-item>
          </a-menu>
        </template>
      </a-dropdown>
    </div>

    <a-table
      :columns="columns"
      :data-source="pictureList"
      :loading="loading"
      :row-selection="rowSelection"
      :pagination="{
        current: pagination.current,
        pageSize: pagination.pageSize,
        total,
        showSizeChanger: true,
        pageSizeOptions: ['10', '20', '50'],
        showTotal: (count: number) => `共 ${count} 条`,
      }"
      :scroll="{ x: 1950 }"
      row-key="id"
      @change="handleTableChange"
    >
      <template #bodyCell="{ column, record }">
        <template v-if="column.key === 'url'">
          <img
            :src="record.thumbnailUrl || record.url"
            :alt="record.name"
            loading="lazy"
            style="width: 72px; height: 50px; object-fit: cover; border-radius: 4px"
          />
        </template>
        <template v-else-if="column.key === 'category'">
          <span>{{ record.category || '—' }}</span>
        </template>
        <template v-else-if="column.key === 'tags'">
          <template v-if="parseTags(record.tags).length > 0">
            <a-tag v-for="tag in parseTags(record.tags)" :key="tag">{{ tag }}</a-tag>
          </template>
          <span v-else>—</span>
        </template>
        <template v-else-if="column.key === 'picInfo'">
          <div class="pic-info">
            <div>{{ record.picWidth }} × {{ record.picHeight }}</div>
            <div class="pic-info-sub">
              {{ formatFileSize(record.picSize) }} / {{ record.picFormat || '—' }}
            </div>
          </div>
        </template>
        <template v-else-if="column.key === 'review'">
          <a-tag :color="PIC_REVIEW_STATUS_COLOR[record.reviewStatus] ?? 'default'">
            {{ PIC_REVIEW_STATUS_TEXT[record.reviewStatus] ?? record.reviewStatus }}
          </a-tag>
          <div v-if="record.reviewerId" class="review-meta">
            审核人：{{ reviewerNames[record.reviewerId] || record.reviewerId }}
          </div>
          <div v-if="record.reviewTime" class="review-meta">
            审核时间：{{ formatDateTime(record.reviewTime) }}
          </div>
          <div
            v-if="record.reviewMessage"
            class="review-message"
            :class="{ 'is-reject': record.reviewStatus === PIC_REVIEW_STATUS.REJECT }"
            :title="record.reviewMessage"
          >
            {{ record.reviewMessage }}
          </div>
        </template>
        <template v-else-if="column.key === 'createTime'">
          <span>{{ formatDateTime(record.createTime) }}</span>
        </template>
        <template v-else-if="column.key === 'updateTime'">
          <span>{{ formatDateTime(record.updateTime) }}</span>
        </template>
        <template v-else-if="column.key === 'action'">
          <a-space :size="0">
            <a-button
              type="link"
              size="small"
              @click="router.push({ name: 'pictureDetail', params: { id: record.id } })"
            >
              <template #icon><FileSearchOutlined /></template>
              详情
            </a-button>
            <a-button type="link" size="small" @click="openReview(record)">
              <template #icon><AuditOutlined /></template>
              审核
            </a-button>
            <a-button type="link" size="small" @click="openEdit(record)">
              <template #icon><EditOutlined /></template>
              编辑
            </a-button>
            <a-popconfirm
              title="确定删除该图片吗？"
              ok-text="确定"
              cancel-text="取消"
              @confirm="handleDelete(record)"
            >
              <a-button type="link" size="small" danger>
                <template #icon><DeleteOutlined /></template>
                删除
              </a-button>
            </a-popconfirm>
          </a-space>
        </template>
      </template>
    </a-table>
  </div>

  <PictureEditModal
    v-model:open="editVisible"
    :picture="editingPicture"
    admin
    @saved="fetchData"
  />

  <PictureBatchEditModal
    v-model:open="batchEditVisible"
    :pictures="selectedRows"
    :space-id="PUBLIC_SPACE_ID"
    @saved="handleBatchEditSaved"
  />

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

</template>

<style scoped>
.toolbar {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin-bottom: 16px;
}

.toolbar-keyword {
  width: 220px;
}

.toolbar-select {
  width: 150px;
}

.toolbar-tags {
  width: 200px;
}

.toolbar-user-id {
  width: 110px;
}

.toolbar-refresh {
  margin-left: auto;
}

.pic-info {
  font-size: 13px;
  line-height: 1.6;
}

.pic-info-sub {
  color: #8c8c8c;
}

.review-meta {
  margin-top: 4px;
  font-size: 12px;
  line-height: 18px;
  color: #8c8c8c;
  white-space: nowrap;
}

.review-message {
  margin-top: 4px;
  font-size: 12px;
  color: #8c8c8c;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.review-message.is-reject {
  color: #cf1322;
}

</style>
