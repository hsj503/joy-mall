<template>
  <image
    class="joy-icon"
    :src="src"
    mode="aspectFit"
    :style="{ width: dimension, height: dimension }"
    aria-hidden="true"
  />
</template>

<script lang="ts">
const strokes: Record<string, string> = {
  home: 'M3 10 12 2.8 21 10v9q0 2-2 2h-4v-7H9v7H5q-2 0-2-2Z',
  grid: 'M5 3H8Q10 3 10 5V8Q10 10 8 10H5Q3 10 3 8V5Q3 3 5 3ZM16 3H19Q21 3 21 5V8Q21 10 19 10H16Q14 10 14 8V5Q14 3 16 3ZM5 14H8Q10 14 10 16V19Q10 21 8 21H5Q3 21 3 19V16Q3 14 5 14ZM16 14H19Q21 14 21 16V19Q21 21 19 21H16Q14 21 14 19V16Q14 14 16 14Z',
  cart: 'M2 3.5h2.8L7.4 15q.2 1 1.6 1h9q1.4 0 1.8-1.4L22 7H6M10 20a1 1 0 1 1-2 0 1 1 0 1 1 2 0m9 0a1 1 0 1 1-2 0 1 1 0 1 1 2 0',
  user: 'M16.4 7.3a4.4 4.4 0 1 1-8.8 0 4.4 4.4 0 1 1 8.8 0ZM4 21q.5-6.5 8-6.5t8 6.5',
  search: 'M18 10.6a7.4 7.4 0 1 1-14.8 0 7.4 7.4 0 1 1 14.8 0Zm-2 5.3 5 5.1',
  'arrow-right': 'M3.5 12h17m-7-7 7 7-7 7',
  'chevron-right': 'm9 5 7 7-7 7',
  back: 'm15 5-7 7 7 7',
  close: 'm5.5 5.5 13 13m0-13-13 13',
  plus: 'M4.5 12h15M12 4.5v15',
  minus: 'M4.5 12h15',
  heart: 'M12 21S2.4 15 2.4 8.6C2.4 3 9 1.6 12 6c3-4.4 9.6-3 9.6 2.6C21.6 15 12 21 12 21Z',
  bag: 'M4.5 7h15L21 19q0 2-2 2H5q-2 0-2-2ZM8 10V6a4 4 0 0 1 8 0v4',
  check: 'm4 12 5 5L20 6',
  trash: 'M3 6h18M9 6V3h6v3M5 6l1 13q0 2 2 2h8q2 0 2-2l1-13M10 10v7m4-7v7',
  location: 'M12 22s8-7.2 8-12a8 8 0 0 0-16 0c0 4.8 8 12 8 12Zm3-12a3 3 0 1 1-6 0 3 3 0 1 1 6 0Z',
  shield: 'M12 2 4 5v6q0 7 8 11 8-4 8-11V5ZM8.5 12l2.3 2.3 5-5',
  bolt: 'M14.3 2 4 13.5h7L9.8 22 20 10.5h-7Z',
  sparkle: 'M10 3q1.2 8.8 8.5 10Q11.2 14 10 22 8.7 14 1.5 13 8.7 11.8 10 3Zm9-1v6m-3-3h6',
  box: 'M3 7 12 2l9 5v10l-9 5-9-5ZM3 7l9 5 9-5m-9 5v10M7.5 4.5l9 5',
  credit: 'M5 4.5h14q2 0 2 2v11q0 2-2 2H5q-2 0-2-2v-11q0-2 2-2ZM3 9h18M7 15h3',
  refresh: 'M20.5 10A8.5 8.5 0 1 0 19 17M21 4v6h-6',
  settings:
    'm10 2-1 2.1-2 .9-2.2-.5L2.6 8l1.5 2v4l-1.5 2 2.2 3.5L7 19l2 .9L10 22h4l1-2.1 2-.9 2.2.5 2.2-3.5-1.5-2v-4l1.5-2-2.2-3.5L17 5l-2-.9L14 2ZM15.5 12a3.5 3.5 0 1 1-7 0 3.5 3.5 0 1 1 7 0',
  message: 'M12 3C3 3-.8 11.7 5.2 17L4 21l5-1.6C23 22 26 3 12 3ZM8 11h.1m3.8 0h.1m3.8 0h.1',
  bell: 'M3.5 17h17l-2-3V9a6.5 6.5 0 0 0-13 0v5ZM10 20q2 2 4 0',
  truck:
    'M3 17V5h12v12H9m6-9h4l3 5v4h-1M9 18a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0Zm11.5 0a2.5 2.5 0 1 1-5 0 2.5 2.5 0 0 1 5 0Z',
  coupon: 'M3 5h18v4a3 3 0 0 0 0 6v4H3v-4a3 3 0 0 0 0-6ZM15 5v2m0 4v2m0 4v2',
  clock: 'M21.5 12a9.5 9.5 0 1 1-19 0 9.5 9.5 0 1 1 19 0ZM12 6v6l4 2',
  logout: 'M10 3H4v18h6m-1-9h12m-5-5 5 5-5 5',
  edit: 'M4 15 16.5 2.5l5 5L9 20l-6 1ZM14 5l5 5M13 21h8',
  lock: 'M6 10h12q2 0 2 2v7q0 2-2 2H6q-2 0-2-2v-7q0-2 2-2ZM7 10V7a5 5 0 0 1 10 0v3m-5 4v3',
  star: 'm12 2 3.2 6.5 7 1-5.1 5 1.2 7-6.3-3.3-6.3 3.3 1.2-7-5.1-5 7-1Z',
  eye: 'M2 12q10-16 20 0-10 16-20 0Zm13.3 0a3.3 3.3 0 1 1-6.6 0 3.3 3.3 0 0 1 6.6 0Z',
  phone: 'M7.5 2.5h9q2 0 2 2v15q0 2-2 2h-9q-2 0-2-2v-15q0-2 2-2Zm3.5 16h2',
  filter:
    'M3 6h4m5 0h9M3 17h9m5 0h4M12 6a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0Zm5 11a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0Z',
  sort: 'M7 21V3L3 7m14-4v18l4-4',
  send: 'm3 11 18-8-7 18-3-7Zm8 3L21 3',
  down: 'm5 9 7 7 7-7',
  scan: 'M3 8V3h5m8 0h5v5M3 16v5h5m8 0h5v-5M3 12h18',
}
</script>
<script setup lang="ts">
import { computed } from 'vue'
const props = withDefaults(
  defineProps<{ name: string; size?: number | string; color?: string; filled?: boolean }>(),
  {
    size: 20,
    color: '#181a27',
    filled: false,
  },
)
const dimension = computed(() =>
  Number.isFinite(Number(props.size)) ? props.size + 'px' : String(props.size),
)
const src = computed(() => {
  const color = props.color === 'currentColor' ? '#181a27' : props.color
  const svg = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><path fill="${
    props.filled ? color : 'none'
  }" stroke="${color}" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" d="${
    strokes[props.name] || strokes.bag
  }"/></svg>`
  return 'data:image/svg+xml;charset=utf-8,' + encodeURIComponent(svg)
})
</script>
<style scoped>
.joy-icon {
  display: inline-block;
  vertical-align: middle;
  flex: none;
}
</style>
