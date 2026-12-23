<template>
  <a-modal title="岗位与数据权限" :visible="visible" :width="890" okText="保存授权" :confirmLoading="busy"
           :okButtonProps="{ props: {disabled: !ready} }" :maskClosable="false" @cancel="close" @ok="save">
    <a-spin :spinning="busy">
      <strong>{{ username }}</strong>　{{ revision ? '授权版本 ' + revision : '当前沿用原角色及仓库授权' }}
      <a-alert style="margin:12px 0" type="info" show-icon
        message="保存后按当前岗位独立判断操作和数据范围，原角色仍控制菜单及价格屏蔽。移除全部岗位将停止业务访问。" />
      <a-empty v-if="!jobs.length && ready" description="尚未分配岗位" />
      <section v-for="(job,i) in jobs" :key="i" class="job">
        <a-row :gutter="10">
          <a-col :span="7">
            <label>岗位名称</label>
            <a-auto-complete v-model="job.name" :dataSource="names" placeholder="选择或自定义" @select="v => preset(job,v)" />
          </a-col>
          <a-col :span="5">
            <label>组织范围</label>
            <a-select v-model="job.kind" @change="v => resetScope(job,v)">
              <a-select-option v-for="k in kinds" :key="k.id" :value="k.id">{{ k.name }}</a-select-option>
            </a-select>
          </a-col>
          <a-col :span="7">
            <label>指定组织或仓库</label>
            <a-select v-model="job.scopeId" showSearch optionFilterProp="title" :disabled="job.kind === 'ALL'">
              <a-select-option v-for="s in targets[job.kind]" :key="s.id" :value="s.id" :title="s.name">{{ s.name }}</a-select-option>
            </a-select>
          </a-col>
          <a-col :span="5">
            <label>单据制单人</label>
            <a-select v-model="job.creators" @change="v => limit(job,job.kind,v)">
              <a-select-option value="ALL">范围内全部</a-select-option>
              <a-select-option value="DEPARTMENT">本人所在部门</a-select-option>
              <a-select-option value="SELF">仅本人</a-select-option>
            </a-select>
          </a-col>
        </a-row>
        <div class="rights">
          <a-checkbox-group v-model="job.rights" :options="actions(job)" />
          <a-button type="link" @click="jobs.splice(i,1)">移除</a-button>
        </div>
        <template v-if="job.rights.includes('WRITE') || job.rights.includes('APPROVE')">
          <label>额外调入仓（仅作调拨目的地，不授予库存查看权）</label>
          <a-select mode="multiple" optionFilterProp="title" v-model="job.destinations" placeholder="可选">
            <a-select-option v-for="s in destinations" :key="s.id" :value="s.id" :title="s.name">{{ s.name }}</a-select-option>
          </a-select>
        </template>
      </section>
      <a-button v-if="ready" icon="plus" @click="add">添加岗位</a-button>
      <p class="hint">财务、付款与系统管理仅限全企业且不限制制单人的岗位。付款须同时勾选财务查询。岗位变更后请重新选择岗位。</p>
    </a-spin>
  </a-modal>
</template>
<script>
import { getAction, postAction } from '@/api/manage'
const presets = {
  系统管理员: ['ADMIN'], 总经理: ['APPROVE','EXPORT','FINANCE'], 区域经理: ['APPROVE','EXPORT'],
  采购负责人: ['APPROVE','EXPORT'], 采购员: ['WRITE'], 商品管理员: ['WRITE'],
  总部仓库负责人: ['APPROVE','EXPORT'], 门店负责人: ['WRITE','APPROVE','EXPORT'],
  门店操作员: ['WRITE'], 仓库管理员: ['WRITE'], 财务主管: ['APPROVE','FINANCE','EXPORT'],
  财务会计: ['FINANCE','EXPORT'], 出纳: ['FINANCE','PAY'], 审计人员: ['EXPORT']
}
export default {
  name: 'JobAccessModal',
  data () {
    return {
      visible: false, ready: false, busy: false, userId: null, username: '', revision: 0, jobs: [],
      names: Object.keys(presets), targets: {}, destinations: [],
      kinds: [{id:'STORE',name:'门店'}, {id:'DEPOT',name:'仓库'}, {id:'REGION',name:'区域'}, {id:'ALL',name:'全企业'}]
    }
  },
  methods: {
    async open (record) {
      if (this.busy) return
      this.userId = record.id
      this.username = record.username
      this.visible = this.busy = true
      this.jobs = []
      this.ready = false
      this.revision = 0
      try {
        const [p, o] = await Promise.all([getAction('/jobAccess/policy',{userId:record.id}), getAction('/jobAccess/choices',{})])
        if (p.code !== 200 || o.code !== 200) throw new Error()
        this.jobs = p.data.jobs
        this.revision = p.data.revision
        this.targets = { ALL:[{id:0,name:'本企业'}], REGION:o.data.regions, STORE:o.data.stores, DEPOT:o.data.depots }
        this.destinations = o.data.depots.filter(d => d.storeId)
        this.ready = true
      } catch (e) { this.$message.error('加载失败，请核对租户权限及迁移状态') }
      finally { this.busy = false }
    },
    close () { if (!this.busy) this.visible = false },
    add () { this.jobs.push({name:'',kind:'STORE',scopeId:undefined,creators:'ALL',rights:['VIEW'],destinations:[]}) },
    actions (j) {
      const global = j.kind === 'ALL' && j.creators === 'ALL'
      const audit = j.name.trim() === '审计人员'
      const flags = {VIEW:'查看',WRITE:'库存制单',APPROVE:'审核',EXPORT:'导出',FINANCE:'财务查询',PAY:'付款登记',ADMIN:'系统管理'}
      return Object.keys(flags).map(value => ({value,label:flags[value],disabled:value==='VIEW' ||
        (audit && !['EXPORT','FINANCE'].includes(value)) || (!global && ['ADMIN','FINANCE','PAY'].includes(value))}))
    },
    limit (j,kind,creators) {
      if (kind !== 'ALL' || creators !== 'ALL') j.rights = j.rights.filter(r => !['ADMIN','FINANCE','PAY'].includes(r))
    },
    resetScope (j,v) { j.scopeId = v==='ALL' ? 0 : undefined; this.limit(j,v,j.creators) },
    preset (j,name) {
      j.rights = ['VIEW', ...(presets[name] || [])]
      if (j.rights.some(r => ['ADMIN','FINANCE'].includes(r))) {
        j.kind = 'ALL'
        j.scopeId = 0
        j.creators = 'ALL'
      }
    },
    save () {
      if (!this.ready || this.busy) return
      const jobs = this.jobs.map(j => ({...j, destinations:j.rights.some(r=>['WRITE','APPROVE'].includes(r)) ? j.destinations : []}))
      if (jobs.some(j => !j.name.trim() || j.name.length>64 || !this.targets[j.kind].some(s=>s.id===j.scopeId) ||
        (j.rights.includes('PAY') && !j.rights.includes('FINANCE')) ||
        this.actions(j).some(a=>a.value!=='VIEW' && a.disabled && j.rights.includes(a.value)))) {
        return this.$message.warning('请检查岗位名称、组织范围和操作权限')
      }
      this.$confirm({ title:jobs.length ? '确认保存岗位授权？' : '确认撤销该用户全部业务权限？',
        content:this.username + ' · 保存后旧岗位立即失效', onOk:async () => {
          this.busy = true
          try {
            const r = await postAction('/jobAccess/save',{userId:this.userId,revision:this.revision,jobs})
            if (r.code !== 200) return this.$message.error(typeof r.data==='string' ? r.data : '保存失败，请检查授权范围')
            this.$message.success('已更新岗位及数据权限')
            this.visible = false
          } finally { this.busy = false }
        }})
    }
  }
}
</script>
<style scoped>
.job { border: 1px solid #d9e2ea; background: #f8fafc; border-radius: 5px; padding: 14px; margin-bottom: 12px; }
.job label { display:block; margin-bottom:5px; color:#405570; }
.job .ant-select { width:100%; }
.rights { display:flex; justify-content:space-between; align-items:center; margin:8px 0; }
.hint { margin:10px 0 0; color:#617084; }
</style>
