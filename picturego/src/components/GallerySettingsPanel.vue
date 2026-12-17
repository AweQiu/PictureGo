<!-- 图库设置（仅管理员可见）：功能预设，暂未接入后端接口，仅作展示 -->
<script setup lang="ts">
import { computed, onMounted, reactive, ref } from 'vue'
import { message } from 'ant-design-vue'
import { SettingOutlined } from '@ant-design/icons-vue'
import { listPictureTagCategory } from '../api/picture'

// ---------- 设置项（功能预设，暂未接入后端） ----------
const gallerySettings = reactive({
  publicUploadNeedReview: true,
  privateSpaceAutoPass: true,
  allowGuestView: true,
  enableWatermark: false,
  defaultSort: 'createTime_desc',
  defaultCategory: '素材',
  maxUploadSize: '5MB',
  batchFetchLimit: '30',
  cacheExpireMinutes: '5',
  cacheMaxSize: '10000',
})

const defaultSortOptions = [
  { value: 'createTime_desc', label: '最新发布' },
  { value: 'createTime_asc', label: '最早发布' },
  { value: 'picSize_desc', label: '文件最大' },
  { value: 'picSize_asc', label: '文件最小' },
]

const maxUploadSizeOptions = ['2MB', '5MB', '10MB', '20MB'].map((item) => ({
  value: item,
  label: item,
}))

const batchFetchLimitOptions = ['10', '20', '30', '50'].map((item) => ({
  value: item,
  label: `${item} 张`,
}))

const cacheExpireOptions = ['1', '5', '15', '30', '60'].map((item) => ({
  value: item,
  label: item === '60' ? '1 小时' : `${item} 分钟`,
}))

const cacheMaxSizeOptions = ['1000', '5000', '10000', '50000'].map((item) => ({
  value: item,
  label: `${Number(item).toLocaleString()} 条`,
}))

const categoryOptions = ref<string[]>([])

const galleryCategoryOptions = computed(() => {
  const list =
    categoryOptions.value.length > 0
      ? categoryOptions.value
      : ['模板', '电商', '表情包', '素材', '海报', '二次元', '其他']
  return list.map((item) => ({ value: item, label: item }))
})

async function fetchCategoryOptions() {
  try {
    const data = await listPictureTagCategory()
    categoryOptions.value = data.categories ?? []
  } catch (error) {
    console.error('获取分类候选失败', error)
  }
}

function handleSaveGallerySettings() {
  message.info('图库设置功能暂未接入后端，当前仅作展示')
}

function handleClearCache(type: 'local' | 'all') {
  message.info(
    type === 'local'
      ? '清空本地缓存功能暂未接入后端，当前仅作展示'
      : '清空全部缓存功能暂未接入后端，当前仅作展示',
  )
}

onMounted(fetchCategoryOptions)
</script>

<template>
  <div class="gallery-settings">
    <div class="settings-top">
      <div class="settings-top-main">
        <div class="settings-title">
          <SettingOutlined />
          <span>图库设置</span>
        </div>
        <div class="settings-subtitle">管理公共图库的上传、审核与展示规则</div>
      </div>
      <a-tag color="blue">预览</a-tag>
    </div>

    <a-alert
      type="info"
      show-icon
      message="以下为预设的管理设置项，尚未接入后端接口，当前仅作展示"
      class="settings-alert"
    />

    <div class="settings-grid">
      <section class="settings-card">
        <div class="settings-card-title">上传与审核</div>
        <div class="settings-item">
          <div class="settings-item-main">
            <div class="settings-item-label">公共图库上传需审核</div>
            <div class="settings-item-desc">普通用户上传公共图片后需管理员审核通过才展示</div>
          </div>
          <a-switch v-model:checked="gallerySettings.publicUploadNeedReview" />
        </div>
        <div class="settings-item">
          <div class="settings-item-main">
            <div class="settings-item-label">私有空间图片自动过审</div>
            <div class="settings-item-desc">私有空间内的图片上传后自动通过审核</div>
          </div>
          <a-switch v-model:checked="gallerySettings.privateSpaceAutoPass" />
        </div>
        <div class="settings-item">
          <div class="settings-item-main">
            <div class="settings-item-label">允许游客访问公共图库</div>
            <div class="settings-item-desc">未登录用户可浏览和搜索公共图库图片</div>
          </div>
          <a-switch v-model:checked="gallerySettings.allowGuestView" />
        </div>
      </section>

      <section class="settings-card">
        <div class="settings-card-title">上传限制</div>
        <div class="settings-item">
          <div class="settings-item-main">
            <div class="settings-item-label">单张图片大小上限</div>
            <div class="settings-item-desc">超过上限的图片将无法上传到图库</div>
          </div>
          <a-select
            v-model:value="gallerySettings.maxUploadSize"
            class="settings-select"
            :options="maxUploadSizeOptions"
          />
        </div>
        <div class="settings-item">
          <div class="settings-item-main">
            <div class="settings-item-label">单次批量抓取数量上限</div>
            <div class="settings-item-desc">批量抓取时单次最多可抓取的图片数量</div>
          </div>
          <a-select
            v-model:value="gallerySettings.batchFetchLimit"
            class="settings-select"
            :options="batchFetchLimitOptions"
          />
        </div>
      </section>

      <section class="settings-card">
        <div class="settings-card-title">展示与偏好</div>
        <div class="settings-item">
          <div class="settings-item-main">
            <div class="settings-item-label">默认排序方式</div>
            <div class="settings-item-desc">公共图库图片列表的默认排序规则</div>
          </div>
          <a-select
            v-model:value="gallerySettings.defaultSort"
            class="settings-select"
            :options="defaultSortOptions"
          />
        </div>
        <div class="settings-item">
          <div class="settings-item-main">
            <div class="settings-item-label">默认图片分类</div>
            <div class="settings-item-desc">上传图片未选择分类时使用的默认分类</div>
          </div>
          <a-select
            v-model:value="gallerySettings.defaultCategory"
            class="settings-select"
            :options="galleryCategoryOptions"
          />
        </div>
        <div class="settings-item">
          <div class="settings-item-main">
            <div class="settings-item-label">上传时自动添加水印</div>
            <div class="settings-item-desc">为上传到公共图库的图片添加站点水印</div>
          </div>
          <a-switch v-model:checked="gallerySettings.enableWatermark" />
        </div>
      </section>

      <section class="settings-card">
        <div class="settings-card-title">缓存管理</div>
        <div class="settings-item">
          <div class="settings-item-main">
            <div class="settings-item-label">缓存过期时间</div>
            <div class="settings-item-desc">本地缓存与 Redis 缓存的过期时间，修改后对新写入的缓存生效</div>
          </div>
          <a-select
            v-model:value="gallerySettings.cacheExpireMinutes"
            class="settings-select"
            :options="cacheExpireOptions"
          />
        </div>
        <div class="settings-item">
          <div class="settings-item-main">
            <div class="settings-item-label">本地缓存最大条数</div>
            <div class="settings-item-desc">本地缓存最多保存的缓存条目数，超出后按最近最少使用淘汰</div>
          </div>
          <a-select
            v-model:value="gallerySettings.cacheMaxSize"
            class="settings-select"
            :options="cacheMaxSizeOptions"
          />
        </div>
        <div class="settings-item">
          <div class="settings-item-main">
            <div class="settings-item-label">清空缓存</div>
            <div class="settings-item-desc">手动清空图片列表缓存，清空后下次访问将重新查询数据库</div>
          </div>
          <a-space :size="8">
            <a-button size="small" @click="handleClearCache('local')">清空本地缓存</a-button>
            <a-popconfirm
              title="确定清空全部缓存吗？"
              ok-text="确定"
              cancel-text="取消"
              @confirm="handleClearCache('all')"
            >
              <a-button size="small" danger>清空全部缓存</a-button>
            </a-popconfirm>
          </a-space>
        </div>
      </section>
    </div>

    <div class="settings-actions">
      <a-button type="primary" @click="handleSaveGallerySettings">保存设置</a-button>
      <span class="settings-footnote">功能预设 · 暂未接入后端</span>
    </div>
  </div>
</template>

<style scoped>
.gallery-settings {
  padding: 4px 0;
}

.settings-top {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 12px;
  margin-bottom: 12px;
}

.settings-title {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 16px;
  font-weight: 600;
  color: rgba(0, 0, 0, 0.88);
}

.settings-subtitle {
  margin-top: 4px;
  font-size: 13px;
  color: #8c8c8c;
}

.settings-alert {
  margin-bottom: 16px;
}

.settings-grid {
  display: grid;
  grid-template-columns: repeat(auto-fit, minmax(320px, 1fr));
  gap: 16px;
}

.settings-card {
  padding: 16px;
  background: #fafafa;
  border: 1px solid #f0f0f0;
  border-radius: 10px;
}

.settings-card-title {
  margin-bottom: 4px;
  font-size: 14px;
  font-weight: 600;
  color: rgba(0, 0, 0, 0.85);
}

.settings-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  padding: 10px 0;
  border-top: 1px solid #f0f0f0;
}

.settings-card-title + .settings-item {
  border-top: none;
  margin-top: 4px;
}

.settings-item-main {
  flex: 1;
  min-width: 0;
}

.settings-item-label {
  font-size: 13px;
  color: rgba(0, 0, 0, 0.85);
}

.settings-item-desc {
  margin-top: 2px;
  font-size: 12px;
  line-height: 1.5;
  color: #8c8c8c;
}

.settings-select {
  width: 120px;
  flex-shrink: 0;
}

.settings-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-top: 16px;
}

.settings-footnote {
  font-size: 12px;
  color: #bfbfbf;
}
</style>
