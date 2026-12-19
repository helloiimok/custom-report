<template>
  <el-sub-menu v-if="item.visible && item.menuType === 'DIR'" :index="`dir-${item.id}`">
    <template #title>
      <el-icon><component :is="icon" /></el-icon>
      <span>{{ item.title }}</span>
    </template>
    <MenuNode v-for="child in item.children" :key="child.id" :item="child" />
  </el-sub-menu>
  <el-menu-item v-else-if="item.visible" :index="item.path || ''" :disabled="!item.accessible">
    <el-icon><component :is="icon" /></el-icon>
    <span>{{ item.title }}</span>
  </el-menu-item>
</template>

<script setup lang="ts">
import * as Icons from '@element-plus/icons-vue'
import { computed } from 'vue'
import type { MenuNode as MenuItem } from '@/api/menu'

defineOptions({ name: 'CommunityMenuNode' })
const props = defineProps<{ item: MenuItem }>()
const icon = computed(() => (Icons as Record<string, unknown>)[props.item.icon] || Icons.Menu)
</script>
