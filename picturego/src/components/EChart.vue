<script setup lang="ts">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as echarts from 'echarts/core'
import type { ECharts, EChartsCoreOption } from 'echarts/core'
import { BarChart, LineChart, PieChart } from 'echarts/charts'
import {
  DataZoomComponent,
  GridComponent,
  LegendComponent,
  TooltipComponent,
} from 'echarts/components'
import { CanvasRenderer } from 'echarts/renderers'

echarts.use([
  BarChart,
  LineChart,
  PieChart,
  DataZoomComponent,
  GridComponent,
  LegendComponent,
  TooltipComponent,
  CanvasRenderer,
])

const props = withDefaults(
  defineProps<{
    option: EChartsCoreOption
    loading?: boolean
    ariaLabel?: string
  }>(),
  {
    loading: false,
    ariaLabel: '数据图表',
  },
)

const chartElement = ref<HTMLDivElement | null>(null)
let chart: ECharts | null = null
let resizeObserver: ResizeObserver | null = null

function renderChart() {
  if (!chart) return
  chart.setOption(props.option, { notMerge: true })
  if (props.loading) {
    chart.showLoading('default', {
      text: '加载中',
      color: '#1677ff',
      maskColor: 'rgba(255, 255, 255, 0.75)',
    })
  } else {
    chart.hideLoading()
  }
}

onMounted(() => {
  if (!chartElement.value) return
  chart = echarts.init(chartElement.value)
  renderChart()
  resizeObserver = new ResizeObserver(() => chart?.resize())
  resizeObserver.observe(chartElement.value)
})

watch(() => props.option, renderChart, { deep: true })
watch(() => props.loading, renderChart)

onBeforeUnmount(() => {
  resizeObserver?.disconnect()
  chart?.dispose()
  chart = null
})
</script>

<template>
  <div ref="chartElement" class="echart" role="img" :aria-label="ariaLabel" />
</template>

<style scoped>
.echart {
  width: 100%;
  height: 320px;
}
</style>
