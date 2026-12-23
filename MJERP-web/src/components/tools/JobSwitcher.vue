<template>
  <a-select v-if="jobs.length" aria-label="当前岗位" style="width:185px;vertical-align:middle" :value="current" @change="choose">
    <a-select-option v-for="j in jobs" :key="j.id" :value="j.id">{{ j.name }} · {{ j.scopeName }}</a-select-option>
  </a-select>
</template>
<script>
import { getAction } from '@/api/manage'
import { USER_ID } from '@/store/mutation-types'
import Vue from 'vue'
export default {
  name: 'JobSwitcher',
  data () { return { jobs: [], current: undefined } },
  async mounted () {
    const res = await getAction('/jobAccess/mine', {})
    if (res.code !== 200) return
    this.jobs = res.data.jobs
    const old = sessionStorage.getItem(this.key())
    const active = this.jobs.find(j => String(j.id) === old)
    if (old && !active) {
      sessionStorage.removeItem(this.key())
      window.location.reload()
      return
    }
    if (this.jobs.length) {
      this.current = (active || this.jobs[0]).id
      sessionStorage.setItem(this.key(), this.current)
    }
  },
  methods: {
    key () { return 'mjerp.job.' + Vue.ls.get(USER_ID) },
    choose (id) {
      this.$confirm({ title: '切换岗位将刷新工作区', content: '请先保存当前编辑的单据。', onOk: () => {
        sessionStorage.setItem(this.key(), id)
        window.location.reload()
      }})
    }
  }
}
</script>
