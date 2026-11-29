<script setup lang="ts">
import { computed, ref, watch } from 'vue'
import { ReloadOutlined } from '@ant-design/icons-vue'
import type { EChartsCoreOption } from 'echarts/core'
import {
  getSpaceCategoryAnalyze,
  getSpaceRankAnalyze,
  getSpaceSizeAnalyze,
  getSpaceTagAnalyze,
  getSpaceUsageAnalyze,
  getSpaceUserAnalyze,
} from '../api/spaceAnalyze'
import { formatFileSize } from '../utils/format'
import EChart from './EChart.vue'

const props = withDefaults(
  defineProps<{
    spaceId?: string
    queryPublic?: boolean
    showRank?: boolean
    active?: boolean
  }>(),
  {
    queryPublic: false,
    showRank: false,
    active: true,
  },
)

const loading = ref(false)
const userLoading = ref(false)
const rankLoading = ref(false)
const mainLoadError = ref('')
const userLoadError = ref('')
const rankLoadError = ref('')
const loadError = computed(() =>
  [mainLoadError.value, userLoadError.value, rankLoadError.value].filter(Boolean).join('；'),
)
const usage = ref<SpaceUsageAnalyzeResponse | null>(null)
const categoryData = ref<SpaceCategoryAnalyzeResponse[]>([])
const tagData = ref<SpaceTagAnalyzeResponse[]>([])
const sizeData = ref<SpaceSizeAnalyzeResponse[]>([])
const userData = ref<SpaceUserAnalyzeResponse[]>([])
const rankData = ref<Space[]>([])
const timeDimension = ref<'day' | 'week' | 'month'>('day')
const rankTopN = ref(10)

const baseQuery = computed<SpaceAnalyzeRequest>(() =>
  props.queryPublic ? { queryPublic: true } : { spaceId: props.spaceId },
)
const canQuery = computed(() => props.queryPublic || Boolean(props.spaceId))
const title = computed(() => (props.queryPublic ? '公共图库数据概览' : '空间使用概况'))
const hasCategoryData = computed(() => categoryData.value.some((item) => Number(item.count ?? 0) > 0))
const hasTagData = computed(() => tagData.value.some((item) => Number(item.count ?? 0) > 0))
const hasSizeData = computed(() => sizeData.value.some((item) => Number(item.count ?? 0) > 0))
const hasUserData = computed(() => userData.value.some((item) => Number(item.count ?? 0) > 0))

const chartTextStyle = {
  fontFamily: 'PingFang SC, Microsoft YaHei, sans-serif',
  color: '#5e6d82',
}
const chartColors = ['#1677ff', '#13c2c9', '#faad14', '#52c41a', '#fa8c16', '#eb2f96']

const usageOption = computed<EChartsCoreOption>(() => ({
  textStyle: chartTextStyle,
  tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
  grid: { left: 56, right: 32, top: 20, bottom: 24 },
  xAxis: { type: 'value', max: 100, axisLabel: { formatter: '{value}%' } },
  yAxis: { type: 'category', data: ['容量', '数量'] },
  series: [
    {
      type: 'bar',
      barWidth: 24,
      itemStyle: { color: '#1677ff', borderRadius: [0, 6, 6, 0] },
      data: [
        Number(usage.value?.sizeUsageRatio ?? 0),
        Number(usage.value?.countUsageRatio ?? 0),
      ],
      label: { show: true, position: 'right', formatter: '{c}%' },
    },
  ],
}))

const categoryOption = computed<EChartsCoreOption>(() => ({
  textStyle: chartTextStyle,
  color: chartColors,
  tooltip: { trigger: 'item', formatter: '{b}<br/>{c} 张（{d}%）' },
  legend: { type: 'scroll', bottom: 0 },
  series: [
    {
      type: 'pie',
      radius: ['38%', '65%'],
      center: ['50%', '44%'],
      itemStyle: { borderColor: '#fff', borderWidth: 2, borderRadius: 4 },
      label: { formatter: '{b}：{c}' },
      data: categoryData.value.map((item) => ({
        name: item.category || '未分类',
        value: Number(item.count ?? 0),
      })),
    },
  ],
}))

const tagOption = computed<EChartsCoreOption>(() => {
  const data = tagData.value
  return {
    textStyle: chartTextStyle,
    tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
    grid: { left: 76, right: 28, top: 16, bottom: data.length > 8 ? 58 : 32 },
    xAxis: { type: 'value', minInterval: 1 },
    yAxis: {
      type: 'category',
      inverse: true,
      data: data.map((item) => item.tag || '未设置'),
      axisLabel: { width: 68, overflow: 'truncate' },
    },
    dataZoom:
      data.length > 8
        ? [
            { type: 'inside', yAxisIndex: 0, start: 0, end: (8 / data.length) * 100 },
            { type: 'slider', yAxisIndex: 0, start: 0, end: (8 / data.length) * 100, height: 16, bottom: 8 },
          ]
        : [],
    series: [
      {
        type: 'bar',
        barMaxWidth: 22,
        itemStyle: { color: '#13c2c9', borderRadius: [0, 5, 5, 0] },
        data: data.map((item) => Number(item.count ?? 0)),
      },
    ],
  }
})

const sizeOption = computed<EChartsCoreOption>(() => ({
  textStyle: chartTextStyle,
  tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
  grid: { left: 48, right: 24, top: 24, bottom: 40 },
  xAxis: { type: 'category', data: sizeData.value.map((item) => item.sizeRange || '未知') },
  yAxis: { type: 'value', minInterval: 1 },
  series: [
    {
      type: 'bar',
      barMaxWidth: 48,
      itemStyle: { color: '#faad14', borderRadius: [6, 6, 0, 0] },
      label: { show: true, position: 'top' },
      data: sizeData.value.map((item) => Number(item.count ?? 0)),
    },
  ],
}))

const userOption = computed<EChartsCoreOption>(() => ({
  textStyle: chartTextStyle,
  tooltip: { trigger: 'axis' },
  grid: { left: 48, right: 24, top: 24, bottom: 48 },
  xAxis: {
    type: 'category',
    boundaryGap: false,
    data: userData.value.map((item) => item.period || '—'),
    axisLabel: { rotate: userData.value.length > 10 ? 35 : 0 },
  },
  yAxis: { type: 'value', minInterval: 1 },
  series: [
    {
      name: '上传图片',
      type: 'line',
      smooth: true,
      showSymbol: true,
      symbolSize: 7,
      lineStyle: { width: 3, color: '#1677ff' },
      itemStyle: { color: '#1677ff' },
      areaStyle: { color: 'rgba(22, 119, 255, 0.10)' },
      data: userData.value.map((item) => Number(item.count ?? 0)),
    },
  ],
}))

const rankOption = computed<EChartsCoreOption>(() => ({
  textStyle: chartTextStyle,
  tooltip: { trigger: 'axis', axisPointer: { type: 'shadow' } },
  grid: { left: 150, right: 56, top: 16, bottom: 36 },
  xAxis: { type: 'value', name: 'MB', minInterval: 1 },
  yAxis: {
    type: 'category',
    inverse: true,
    data: rankData.value.map((item) => item.spaceName || `空间 ${item.id}`),
    axisLabel: { width: 138, overflow: 'truncate' },
  },
  series: [
    {
      type: 'bar',
      barMaxWidth: 26,
      itemStyle: { color: '#fa8c16', borderRadius: [0, 6, 6, 0] },
      label: { show: true, position: 'right', formatter: '{c} MB' },
      data: rankData.value.map((item) => Number((Number(item.totalSize ?? 0) / 1024 / 1024).toFixed(2))),
    },
  ],
}))

function getErrorMessage(error: unknown) {
  return error instanceof Error ? error.message : '未知错误'
}

async function fetchUserAnalyze() {
  if (!canQuery.value) return
  userLoading.value = true
  userLoadError.value = ''
  try {
    userData.value = await getSpaceUserAnalyze({
      ...baseQuery.value,
      timeDimension: timeDimension.value,
    })
  } catch (error) {
    userData.value = []
    userLoadError.value = `上传趋势加载失败：${getErrorMessage(error)}`
  } finally {
    userLoading.value = false
  }
}

async function fetchRank() {
  if (!props.showRank) return
  rankLoading.value = true
  rankLoadError.value = ''
  try {
    rankData.value = await getSpaceRankAnalyze({ topN: rankTopN.value })
  } catch (error) {
    rankData.value = []
    rankLoadError.value = `空间排行加载失败：${getErrorMessage(error)}`
  } finally {
    rankLoading.value = false
  }
}

async function fetchMainData() {
  if (!canQuery.value) return
  loading.value = true
  mainLoadError.value = ''
  try {
    const [usageResult, categoryResult, tagResult, sizeResult] = await Promise.allSettled([
      getSpaceUsageAnalyze(baseQuery.value),
      getSpaceCategoryAnalyze(baseQuery.value),
      getSpaceTagAnalyze(baseQuery.value),
      getSpaceSizeAnalyze(baseQuery.value),
    ])
    const failures: string[] = []

    if (usageResult.status === 'fulfilled') {
      usage.value = usageResult.value
    } else {
      usage.value = null
      failures.push(`空间使用状态（${getErrorMessage(usageResult.reason)}）`)
    }
    if (categoryResult.status === 'fulfilled') {
      categoryData.value = categoryResult.value ?? []
    } else {
      categoryData.value = []
      failures.push(`分类统计（${getErrorMessage(categoryResult.reason)}）`)
    }
    if (tagResult.status === 'fulfilled') {
      tagData.value = tagResult.value ?? []
    } else {
      tagData.value = []
      failures.push(`标签统计（${getErrorMessage(tagResult.reason)}）`)
    }
    if (sizeResult.status === 'fulfilled') {
      sizeData.value = sizeResult.value ?? []
    } else {
      sizeData.value = []
      failures.push(`大小分布（${getErrorMessage(sizeResult.reason)}）`)
    }

    mainLoadError.value = failures.length > 0 ? `部分分析数据加载失败：${failures.join('；')}` : ''
  } finally {
    loading.value = false
  }
}

async function fetchAll() {
  if (!props.active || !canQuery.value) return
  await Promise.all([
    fetchMainData(),
    fetchUserAnalyze(),
    props.showRank ? fetchRank() : Promise.resolve(),
  ])
}

watch(
  () => [props.active, props.spaceId, props.queryPublic] as const,
  ([active]) => {
    if (active) fetchAll()
  },
  { immediate: true },
)
watch(timeDimension, () => {
  if (props.active) fetchUserAnalyze()
})
</script>

<template>
  <div class="analysis-panel">
    <div class="analysis-heading">
      <div>
        <h2>{{ title }}</h2>
        <p>{{ queryPublic ? '汇总公共图库的图片资源与上传情况' : '了解当前空间的资源分布与使用趋势' }}</p>
      </div>
      <a-button :loading="loading" @click="fetchAll">
        <template #icon><ReloadOutlined /></template>
        刷新
      </a-button>
    </div>

    <a-alert
      v-if="loadError"
      type="error"
      :message="loadError"
      show-icon
      class="analysis-error"
    >
      <template #action>
        <a-button size="small" @click="fetchAll">重试</a-button>
      </template>
    </a-alert>

    <a-spin :spinning="loading">
      <section class="usage-section">
        <div class="usage-stats" :class="{ 'is-public': queryPublic }">
          <div class="usage-stat">
            <span>已存图片</span>
            <strong>{{ Number(usage?.usedCount ?? 0) }} <small>张</small></strong>
          </div>
          <div class="usage-stat">
            <span>图片数量上限</span>
            <strong>{{ queryPublic ? '不限' : `${Number(usage?.maxCount ?? 0)} 张` }}</strong>
          </div>
          <div class="usage-stat">
            <span>已用容量</span>
            <strong>{{ formatFileSize(usage?.usedSize ?? 0) }}</strong>
          </div>
          <div class="usage-stat">
            <span>空间容量上限</span>
            <strong>{{ queryPublic ? '不限' : formatFileSize(usage?.maxSize ?? 0) }}</strong>
          </div>
        </div>
        <p v-if="queryPublic" class="public-hint">公共图库仅统计已使用的图片数量和容量，不设置存储上限。</p>
      </section>

      <div class="chart-grid">
        <section v-if="!queryPublic" class="chart-card">
          <div class="chart-heading">
            <h3>空间使用率</h3>
            <span>当前容量与数量的使用比例</span>
          </div>
          <EChart
            v-if="usage"
            :option="usageOption"
            aria-label="空间容量与数量使用率"
          />
          <a-empty v-else description="暂无空间使用数据" class="chart-empty" />
        </section>

        <section class="chart-card">
          <div class="chart-heading">
            <h3>分类图片数量</h3>
            <span>按图片分类统计</span>
          </div>
          <EChart v-if="hasCategoryData" :option="categoryOption" aria-label="分类图片数量饼图" />
          <a-empty v-else description="暂无分类数据" class="chart-empty" />
        </section>

        <section class="chart-card">
          <div class="chart-heading">
            <h3>标签图片数量</h3>
            <span>标签较多时可拖动下方滑块</span>
          </div>
          <EChart v-if="hasTagData" :option="tagOption" aria-label="标签图片数量柱状图" />
          <a-empty v-else description="暂无标签数据" class="chart-empty" />
        </section>

        <section class="chart-card">
          <div class="chart-heading">
            <h3>图片大小分布</h3>
            <span>不同文件大小范围的图片数量</span>
          </div>
          <EChart v-if="hasSizeData" :option="sizeOption" aria-label="图片大小分布柱状图" />
          <a-empty v-else description="暂无图片大小数据" class="chart-empty" />
        </section>

        <section class="chart-card">
          <div class="chart-heading">
            <div>
              <h3>最近上传</h3>
              <span>按时间周期统计上传数量</span>
            </div>
            <a-radio-group v-model:value="timeDimension" size="small" button-style="solid">
              <a-radio-button value="day">日</a-radio-button>
              <a-radio-button value="week">周</a-radio-button>
              <a-radio-button value="month">月</a-radio-button>
            </a-radio-group>
          </div>
          <EChart
            v-if="hasUserData"
            :option="userOption"
            :loading="userLoading"
            aria-label="最近上传图片数量折线图"
          />
          <a-spin v-else :spinning="userLoading">
            <a-empty description="暂无上传记录" class="chart-empty" />
          </a-spin>
        </section>

        <section v-if="showRank" class="chart-card rank-card">
          <div class="chart-heading">
            <div>
              <h3>空间存储占用排行</h3>
              <span>按空间已用存储从大到小排列，仅管理员可见</span>
            </div>
            <a-select
              v-model:value="rankTopN"
              size="small"
              class="rank-select"
              :options="[5, 10, 20].map((value) => ({ value, label: `前 ${value} 名` }))"
              @change="fetchRank"
            />
          </div>
          <EChart
            v-if="rankData.length > 0"
            :option="rankOption"
            :loading="rankLoading"
            aria-label="空间存储占用排行柱状图"
          />
          <a-spin v-else :spinning="rankLoading">
            <a-empty description="暂无空间排行数据" class="chart-empty" />
          </a-spin>
        </section>
      </div>
    </a-spin>
  </div>
</template>

<style scoped>
.analysis-panel {
  color: #1f2d3d;
}

.analysis-heading,
.chart-heading {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 16px;
}

.analysis-heading {
  margin-bottom: 20px;
}

.analysis-heading h2 {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
}

.analysis-heading p,
.chart-heading span {
  margin: 6px 0 0;
  font-size: 12px;
  color: #8c8c8c;
}

.analysis-error {
  margin-bottom: 16px;
}

.usage-section {
  padding: 20px 24px;
  background: #f7faff;
  border: 1px solid #e6f0ff;
  border-radius: 12px;
}

.usage-stats {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  gap: 16px;
}

.usage-stat {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding-left: 16px;
  border-left: 3px solid #b7d5ff;
}

.usage-stat:nth-child(2n) {
  border-left-color: #87e8de;
}

.usage-stat > span {
  font-size: 13px;
  color: #5e6d82;
}

.usage-stat strong {
  font-size: 24px;
  font-weight: 600;
  line-height: 1.3;
}

.usage-stat small {
  font-size: 13px;
  font-weight: 400;
  color: #8c8c8c;
}

.public-hint {
  margin: 18px 0 0;
  font-size: 12px;
  color: #8c8c8c;
}

.chart-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 16px;
  margin-top: 16px;
}

.chart-card {
  min-width: 0;
  padding: 20px;
  background: #fff;
  border: 1px solid #edf0f5;
  border-radius: 12px;
}

.chart-heading {
  align-items: flex-start;
  margin-bottom: 12px;
}

.chart-heading h3 {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
}

.chart-heading span {
  display: block;
}

.chart-empty {
  display: flex;
  min-height: 280px;
  margin: 0;
  flex-direction: column;
  justify-content: center;
}

.rank-card {
  grid-column: 1 / -1;
}

.rank-select {
  width: 100px;
  flex-shrink: 0;
}

@media (max-width: 900px) {
  .usage-stats {
    grid-template-columns: repeat(2, minmax(0, 1fr));
  }

  .chart-grid {
    grid-template-columns: 1fr;
  }

  .rank-card {
    grid-column: auto;
  }
}

@media (max-width: 520px) {
  .analysis-heading,
  .chart-heading {
    align-items: flex-start;
    flex-direction: column;
  }

  .usage-section,
  .chart-card {
    padding: 16px;
  }

  .usage-stats {
    grid-template-columns: 1fr;
  }
}
</style>
