<template>
  <template v-for="(part,i) in parts" :key="i">
    <template v-if="typeof part==='string'">{{part}}</template>
    <BusinessLink v-else :info="part"/>
  </template>
</template>
<script setup lang="ts">
import {computed} from 'vue'
import BusinessLink from './BusinessLink.vue'
import {fragments,type Names} from './business'
const props=defineProps<{text?:unknown;names?:Names}>()
const parts=computed(()=>fragments(String(props.text??''),props.names))
</script>
