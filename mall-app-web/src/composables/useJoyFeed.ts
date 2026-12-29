import { ref, shallowRef } from 'vue'
import { onPullDownRefresh, onReachBottom } from '@dcloudio/uni-app'
import type { PageParam } from '@/types/common'

type Page<T> = { list: T[]; total?: number }

/** 为数组接口和 CommonPage 统一分页，换筛选条件时丢弃旧请求的结果。 */
export function useJoyFeed<T>(request: (page: PageParam) => Promise<Page<T>>, pageSize = 12) {
  const items = shallowRef<T[]>([])
  const total = ref<number>()
  const status = ref<'loading' | 'more' | 'done' | 'error'>('more')
  let nextPage = 1
  let generation = 0

  async function load() {
    if (status.value === 'loading' || status.value === 'done') return
    const current = generation
    status.value = 'loading'
    try {
      const result = await request({ pageNum: nextPage, pageSize })
      if (generation !== current) return
      items.value = items.value.concat(result.list)
      total.value = result.total
      nextPage++
      const end =
        result.list.length < pageSize ||
        (result.total !== undefined && items.value.length >= result.total)
      status.value = end ? 'done' : 'more'
    } catch {
      if (generation === current) status.value = 'error'
    } finally {
      if (generation === current) uni.stopPullDownRefresh()
    }
  }

  function reset() {
    generation++
    nextPage = 1
    items.value = []
    total.value = undefined
    status.value = 'more'
    return load()
  }

  onPullDownRefresh(() => {
    void reset()
  })
  onReachBottom(() => {
    if (status.value === 'more') void load()
  })

  return { items, total, status, load, reset }
}
