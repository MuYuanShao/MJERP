<template>
  <a-modal title="组织层级与仓库归属" :visible="visible" :width="920" :footer="null"
           :maskClosable="false" @cancel="close">
    <a-spin :spinning="busy">
      <a-alert v-if="!ready" type="info" message="正在读取组织数据。如未加载成功，请核对迁移脚本后重新打开。" />
      <a-row v-else :gutter="24">
        <a-col :md="9" :xs="24">
          <h3>当前组织层级</h3>
          <div class="hierarchy">
            <a-tree :key="revision" :treeData="tree" :selectable="false" defaultExpandAll />
          </div>
          <p class="note">仅列出有权查看且已启用的实物仓库。未归属 {{ available.length }} 个。</p>
        </a-col>
        <a-col :md="15" :xs="24">
          <a-tabs :activeKey="mode" @change="switchMode">
            <a-tab-pane key="bind" tab="门店与仓库" />
            <a-tab-pane key="region" tab="新增区域" />
            <a-tab-pane key="move" tab="调整层级" />
            <a-tab-pane key="physical" tab="总部实物仓" />
            <a-tab-pane key="accounting" tab="核算总仓" />
            <a-tab-pane key="ledger" tab="内部往来" />
          </a-tabs>
          <a-alert :message="tips[mode]" type="info" show-icon />
          <div v-if="mode === 'ledger'" class="ledger">
            <a-spin :spinning="ledgerBusy">
              <a-row :gutter="16" class="ledger-summary">
                <a-col :span="12"><a-statistic title="总部内部应收" :value="Number(ledgerSummary.hqReceivable || 0)" :precision="2" /></a-col>
                <a-col :span="12"><a-statistic title="门店内部应付" :value="Number(ledgerSummary.storePayable || 0)" :precision="2" /></a-col>
              </a-row>
              <a-table size="small" :pagination="false" :dataSource="ledgerByStore" :columns="ledgerColumns"
                       rowKey="storeId" :locale="{ emptyText: '暂无内部往来分录' }" />
            </a-spin>
          </div>
          <a-form v-else layout="vertical" @submit.prevent="confirm">
            <a-form-item v-if="mode === 'bind' || mode === 'move'" label="门店">
              <a-select v-model="storeId" placeholder="请选择门店" @change="selectStore">
                <a-select-option v-if="mode === 'bind'" :value="0">新建门店</a-select-option>
                <a-select-option v-for="s in stores" :key="s.id" :value="s.id">{{ s.code }} · {{ s.name }}</a-select-option>
              </a-select>
            </a-form-item>
            <a-form-item v-if="mode === 'move' || (mode === 'bind' && !storeId)" label="上级组织">
              <a-select v-model="regionId">
                <a-select-option :value="0">总部直属</a-select-option>
                <a-select-option v-for="r in regions" :key="r.id" :value="r.id">{{ r.code }} · {{ r.name }}</a-select-option>
              </a-select>
            </a-form-item>
            <a-form-item v-if="profile" label="编码">
              <a-input v-model.trim="code" :maxLength="32" placeholder="同一企业内唯一">
                <a slot="addonAfter" v-if="mode === 'bind'" @click="storeCode">自动编码</a>
              </a-input>
            </a-form-item>
            <a-form-item v-if="profile || (mode === 'accounting' && !accounting.length)" label="名称">
              <a-input v-model.trim="name" :maxLength="profile ? 64 : 20" />
            </a-form-item>
            <a-form-item v-if="mode === 'physical' || mode === 'bind'" label="未归属实物仓库">
              <a-select mode="multiple" v-model="depotIds" optionFilterProp="title" placeholder="选择一个或多个仓库">
                <a-select-option v-for="d in available" :key="d.id" :value="d.id" :title="d.depotName">
                  {{ d.depotName }}
                </a-select-option>
              </a-select>
            </a-form-item>
            <p v-if="mode === 'accounting' && accounting.length">已设置核算总仓 · {{ accounting[0].name }}</p>
            <a-button v-else type="primary" html-type="submit" :disabled="busy || !valid">{{ action }}</a-button>
          </a-form>
        </a-col>
      </a-row>
    </a-spin>
  </a-modal>
</template>
<script>
import { getAction, postAction } from '@api/manage'
export default {
  name: 'StoreDepotModal',
  data () {
    return {
      visible: false, busy: false, ready: false, revision: 0, mode: 'bind', storeId: 0, regionId: 0,
      code: '', name: '', depotIds: [], stores: [], depots: [], regions: [], accounting: [],
      ledgerBusy: false, ledgerSummary: {}, ledgerByStore: [],
      ledgerColumns: [
        { title: '门店', dataIndex: 'storeName' },
        { title: '总部内部应收', dataIndex: 'hqReceivable', customRender: (t) => Number(t || 0).toFixed(2) },
        { title: '门店内部应付', dataIndex: 'storePayable', customRender: (t) => Number(t || 0).toFixed(2) },
        { title: '方向核对', key: 'balanced', customRender: (t, row) => (row.receivableBalanced && row.payableBalanced) ? '镜像平衡' : '待核对' }
      ],
      tips: {
        bind: '新门店可直属总部或归入区域。绑定实物仓后不能直接改绑，不转移库存。',
        region: '区域仅管理门店，未设区域时门店可由总部直接管理。',
        move: '调整门店上级组织，不改变仓库、库存和原始单据。',
        physical: '总部实物仓用于真实收发货，不能同时绑定门店。',
        accounting: '每个企业单独新建一个核算总仓，预留给系统过账，不参与手工收发货。',
        ledger: '门店直收采购生效后，总部按原成本向门店调出，分别登记总部内部应收与门店内部应付。'
      }
    }
  },
  computed: {
    available () { return this.depots.filter(d => d.purpose === 'UNASSIGNED') },
    profile () { return this.mode === 'region' || (this.mode === 'bind' && !this.storeId) },
    action () {
      return { bind: this.storeId ? '追加仓库' : '创建并绑定', region: '新增区域', move: '调整层级',
        physical: '指定总部实物仓', accounting: '创建核算总仓' }[this.mode]
    },
    valid () {
      if (this.profile && (!this.code || !this.name)) return false
      if (this.mode === 'accounting') return this.name && !this.accounting.length
      if (this.mode === 'move') return !!this.storeId
      return this.mode === 'region' || this.depotIds.length > 0
    },
    tree () {
      const warehouse = d => ({ key: 'd' + d.id, title: d.depotName })
      const stores = id => this.stores.filter(s => (s.regionId || 0) === id).map(s => ({
        key: 's' + s.id, title: '门店 · ' + s.name + ' (' + s.code + ')',
        children: this.depots.filter(d => d.storeId === s.id).map(warehouse)
      }))
      return [{ key: 'hq', title: '总部', children: [
        ...this.accounting.map(d => ({ key: 'a' + d.id, title: '核算总仓 · ' + d.name })),
        { key: 'physical', title: '总部实物仓', children: this.depots.filter(d => d.purpose === 'HQ_PHYSICAL').map(warehouse) },
        ...this.regions.map(r => ({ key: 'r' + r.id, title: '区域 · ' + r.name + ' (' + r.code + ')', children: stores(r.id) })),
        ...stores(0)
      ] }]
    }
  },
  methods: {
    async storeCode () {
      const result = await postAction('/codes/allocate', {kind:'STORE',count:1})
      if (result.code === 200) this.code = result.data[0]
      else this.$message.error('门店编码生成失败，请检查规则')
    },
    open () { this.visible = true; this.switchMode('bind'); this.load() },
    close () { if (!this.busy) this.visible = false },
    switchMode (mode) {
      this.mode = mode
      this.storeId = mode === 'move' ? undefined : 0
      this.regionId = 0
      this.code = this.name = ''
      this.depotIds = []
      if (mode === 'ledger') this.loadLedger()
    },
    async loadLedger () {
      this.ledgerBusy = true
      try {
        const res = await getAction('/storePurchase/internal', {})
        if (res && res.code === 200 && res.data) {
          this.ledgerSummary = res.data.summary || {}
          this.ledgerByStore = res.data.byStore || []
        } else {
          this.$message.error('无法加载内部往来')
        }
      } catch (e) {
        this.$message.error('无法加载内部往来，请检查迁移与服务状态')
      } finally {
        this.ledgerBusy = false
      }
    },
    selectStore (id) {
      const store = this.stores.find(s => s.id === id)
      this.regionId = (store && store.regionId) || 0
      this.depotIds = []
    },
    async load () {
      this.busy = true
      this.ready = false
      try {
        const res = await getAction('/storeDepot/options', {})
        if (res.code !== 200) return this.$message.error('无法加载组织数据')
        const { stores, depots, regions, accounting } = res.data
        Object.assign(this, { stores, depots, regions, accounting, ready: true })
        this.revision++
      } catch (e) {
        this.$message.error('无法加载组织数据，请检查服务及迁移状态')
      } finally { this.busy = false }
    },
    confirm () {
      if (this.busy || !this.valid) return
      const store = this.stores.find(s => s.id === this.storeId)
      const region = this.regions.find(r => r.id === this.regionId)
      const labels = this.available.filter(d => this.depotIds.includes(d.id)).map(d => d.depotName)
      const path = ['总部', region && region.name, store ? store.name : this.name, ...labels].filter(Boolean)
      const payload = { storeId: this.storeId || null, regionId: this.regionId || null,
        code: this.code, name: this.name, depotIds: this.depotIds.slice() }
      const mode = this.mode
      this.$confirm({ title: this.action, content: path.join(' / '), onOk: () => this.save(mode, payload) })
    },
    async save (mode, payload) {
      this.busy = true
      try {
        const res = await postAction('/storeDepot/' + mode, payload)
        if (res.code !== 200) return this.$message.error(typeof res.data === 'string' ? res.data : '保存失败，请重新核对')
        this.$message.success('已保存组织与仓库设置')
        this.$emit('ok')
        this.switchMode(mode)
        await this.load()
      } catch (e) {
        this.$message.error('未确认保存结果，请重新打开核对')
      } finally { this.busy = false }
    }
  }
}
</script>
<style scoped>
form { margin: 16px 0; }
.hierarchy { max-height: 430px; overflow: auto; }
.note { margin-top: 12px; color: #596779; }
.ledger-summary { margin: 16px 0; }
.ledger { margin-top: 12px; }
</style>
