<template><span v-if="false" /></template>

<script setup lang="ts">
defineProps<{
  modelValue: boolean
  reportId?: number
  presetParams?: Record<string, any>
}>()
defineEmits<{ (event: 'update:modelValue', value: boolean): void; (event: 'saved'): void }>()
</script>
