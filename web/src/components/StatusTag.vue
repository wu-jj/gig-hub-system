<template>
  <el-tag :type="type" size="small" effect="light">{{ label }}</el-tag>
</template>

<script setup>
import { computed } from 'vue'
import { labelOf, tagTypeOf } from '@/constants/enums'

const props = defineProps({
  map: { type: Object, required: true },
  value: { type: [String, Number], default: '' },
  fallback: { type: String, default: '-' }
})

const label = computed(() => labelOf(props.map, props.value, props.fallback))
const type = computed(() => tagTypeOf(props.map, props.value))
</script>
