<template>
  <div style="margin: 12px 12px 0">
    <a-spin v-if="loading" />
    <a-alert v-else-if="error" :message="error" type="warning" show-icon />
    <index-chart v-else-if="!active || (active.kind === 'ALL' && active.creators === 'ALL')" />
    <a-card v-else title="当前岗位与数据范围">
      <h2>{{ active.name }} · {{ active.scopeName }}</h2>
      <p>单据范围 · {{ labels[active.creators] }}。切换岗位后，页面将重新加载对应数据。</p>
      <a-tag v-for="d in depots" :key="d.id" color="blue">{{ d.depotName }}</a-tag>
      <a-empty v-if="!depots.length" description="暂无启用的授权仓库" />
    </a-card>
  </div>
</template>
<script>
import IndexChart from './IndexChart'
import { getAction } from '@/api/manage'
export default {
  name: 'Analysis',
  components: { IndexChart },
  data () {
    return { active: null, depots: [], loading: true, error: '',
      labels: { SELF:'本人', DEPARTMENT:'本人所在部门', ALL:'岗位范围内全部' } }
  },
  async created () {
    try {
      const res = await getAction('/jobAccess/mine', {})
      if (res.code !== 200) throw new Error()
      const policy = res.data
      if (!policy.revision) return
      const id = sessionStorage.getItem('mjerp.job.' + policy.userId)
      this.active = policy.jobs.find(j => String(j.id) === id) || policy.jobs[0]
      if (!this.active) {
        this.error = '当前账号的岗位已撤销，请联系租户管理员。'
        return
      }
      const available = await getAction('/depot/findDepotByCurrentUser', {})
      if (available.code === 200) this.depots = available.data
    } catch (e) {
      this.error = '当前岗位无可用仓库或权限已变更，请刷新核对。'
    } finally { this.loading = false }
  }
}
</script>
