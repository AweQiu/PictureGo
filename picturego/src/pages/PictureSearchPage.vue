<script setup lang="ts">
import { ref, watch } from 'vue'
import { useRoute } from 'vue-router'
import { LinkOutlined } from '@ant-design/icons-vue'
import { message } from 'ant-design-vue'
import { getPictureVOById, searchPictureByPicture } from '../api/picture'

const route = useRoute()
const picture = ref<PictureVO | null>(null)
const results = ref<ImageSearchResult[]>([])
const pictureLoading = ref(false)
const searchLoading = ref(false)
const pictureLoadFailed = ref(false)

async function fetchPicture(id: string) {
  pictureLoading.value = true
  pictureLoadFailed.value = false
  try {
    picture.value = await getPictureVOById(id)
  } catch (error) {
    picture.value = null
    pictureLoadFailed.value = true
    message.error(error instanceof Error ? error.message : '加载原图失败')
  } finally {
    pictureLoading.value = false
  }
}

async function fetchResults(id: string) {
  searchLoading.value = true
  try {
    results.value = (await searchPictureByPicture({ pictureId: id })) ?? []
  } catch (error) {
    results.value = []
    message.error(error instanceof Error ? error.message : '以图搜图失败')
  } finally {
    searchLoading.value = false
  }
}

watch(
  () => route.params.id,
  (id) => {
    const pictureId = String(id ?? '')
    if (!pictureId) {
      picture.value = null
      results.value = []
      pictureLoadFailed.value = true
      return
    }
    fetchPicture(pictureId)
    fetchResults(pictureId)
  },
  { immediate: true },
)
</script>

<template>
  <div class="picture-search-page">
    <a-card :bordered="false" class="source-card" title="原图">
      <a-spin :spinning="pictureLoading">
        <div v-if="picture" class="source-content">
          <a-image :src="picture.url" :alt="picture.name" class="source-image" />
          <p class="source-name" :title="picture.name">{{ picture.name || '未命名图片' }}</p>
        </div>
        <a-empty v-else-if="pictureLoadFailed && !pictureLoading" description="原图加载失败" />
      </a-spin>
    </a-card>

    <a-card :bordered="false" class="results-card">
      <template #title>
        搜图结果
        <span v-if="results.length > 0" class="result-count">{{ results.length }} 张</span>
      </template>
      <a-spin :spinning="searchLoading">
        <div v-if="results.length > 0" class="result-grid">
          <a
            v-for="(result, index) in results"
            :key="result.fromUrl || result.thumbUrl || index"
            :href="result.fromUrl || undefined"
            target="_blank"
            rel="noopener noreferrer"
            class="result-item"
          >
            <div class="result-image-wrapper">
              <img
                :src="result.thumbUrl"
                :alt="`相似图片 ${index + 1}`"
                loading="lazy"
                referrerpolicy="no-referrer"
              />
            </div>
            <div class="result-source">
              查看来源
              <LinkOutlined />
            </div>
          </a>
        </div>
        <a-empty v-else-if="!searchLoading" class="empty-results" description="暂无相似图片" />
      </a-spin>
    </a-card>
  </div>
</template>

<style scoped>
.picture-search-page {
  width: 100%;
}

.source-card,
.results-card {
  border-radius: 12px;
}

.results-card {
  margin-top: 16px;
}

.source-content {
  display: flex;
  flex-direction: column;
  align-items: center;
  min-height: 200px;
}

.source-image {
  display: block;
  max-width: 100%;
}

.source-content :deep(.ant-image) {
  display: block;
  max-width: 100%;
}

.source-content :deep(.ant-image-img) {
  width: auto;
  max-width: 100%;
  max-height: 360px;
  object-fit: contain;
  border-radius: 8px;
}

.source-name {
  max-width: 100%;
  margin: 12px 0 0;
  overflow: hidden;
  color: #1f2d3d;
  font-weight: 500;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.result-count {
  margin-left: 8px;
  color: #8c8c8c;
  font-size: 13px;
  font-weight: 400;
}

.result-grid {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(200px, 1fr));
  gap: 16px;
}

.result-item {
  display: block;
  overflow: hidden;
  color: #5e6d82;
  background: #fff;
  border: 1px solid #f0f0f0;
  border-radius: 10px;
  transition:
    transform 0.2s,
    box-shadow 0.2s;
}

.result-item:hover {
  color: #1677ff;
  box-shadow: 0 6px 18px rgba(0, 0, 0, 0.1);
  transform: translateY(-2px);
}

.result-image-wrapper {
  aspect-ratio: 4 / 3;
  overflow: hidden;
  background: #f5f5f5;
}

.result-image-wrapper img {
  display: block;
  width: 100%;
  height: 100%;
  object-fit: cover;
  transition: transform 0.25s;
}

.result-item:hover img {
  transform: scale(1.03);
}

.result-source {
  display: flex;
  align-items: center;
  justify-content: space-between;
  padding: 10px 12px;
  font-size: 13px;
}

.empty-results {
  margin: 48px 0;
}

@media (max-width: 480px) {
  .result-grid {
    grid-template-columns: repeat(2, minmax(0, 1fr));
    gap: 12px;
  }
}
</style>
