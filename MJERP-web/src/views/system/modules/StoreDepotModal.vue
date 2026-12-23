<template>
  <a-modal title="门店与仓库" :visible="visible" :width="720" :footer="null"
           :maskClosable="false" @cancel="close">
    <a-spin :spinning="busy">
      <a-alert type="info" show-icon message="仅显示已授权的启用仓库。首次绑定不会转移库存或修改历史单据，请勿将核算总仓绑定到门店。" />
      <a-form layout="vertical" class="store-form" @submit.prevent="confirmBinding">
        <a-form-item label="所属门店">
          <a-select v-model="storeId" @change="depotIds = []">
            <a-select-option :value="0">新建门店</a-select-option>
            <a-select-option v-for="store in stores" :key="store.id" :value="store.id">
              {{ store.code }} · {{ store.name }}
            </a-select-option>
          </a-select>
        </a-form-item>
        <a-row v-if="!storeId" :gutter="12">
          <a-col :span="9"><a-form-item label="门店编码">
            <a-input v-model.trim="code" :maxLength="32" placeholder="例如 MD0001" />
          </a-form-item></a-col>
          <a-col :span="15"><a-form-item label="门店名称">
            <a-input v-model.trim="name" :maxLength="64" placeholder="请输入门店名称" />
          </a-form-item></a-col>
        </a-row>
        <a-form-item label="未归属仓库">
          <a-select mode="multiple" v-model="depotIds" optionFilterProp="title" placeholder="选择一个或多个仓库">
            <a-select-option v-for="d in available" :key="d.id" :value="d.id" :title="d.depotName">
              {{ d.depotName }}
            </a-select-option>
          </a-select>
        </a-form-item>
        <a-button type="primary" html-type="submit" :disabled="busy || !depotIds.length">
          {{ storeId ? '追加仓库' : '创建并绑定' }}
        </a-button>
      </a-form>
      <a-table rowKey="id" size="small" :dataSource="stores" :pagination="{ pageSize: 5 }">
        <a-table-column title="门店编码" dataIndex="code" />
        <a-table-column title="门店名称" dataIndex="name" />
        <a-table-column title="已绑定仓库" key="depots">
          <template slot-scope="text, store">
            {{ depots.filter(d => d.storeId === store.id).map(d => d.depotName).join('、') || '暂无可见仓库' }}
          </template>
        </a-table-column>
      </a-table>
    </a-spin>
  </a-modal>
</template>
<script>
import { getAction, postAction } from '@api/manage'
export default {
  name: 'StoreDepotModal',
  data () {
    return { visible: false, busy: false, storeId: 0, code: '', name: '', depotIds: [], stores: [], depots: [] }
  },
  computed: {
    available () { return this.depots.filter(d => !d.storeId) }
  },
  methods: {
    open () {
      this.visible = true
      this.storeId = 0
      this.code = this.name = ''
      this.stores = this.depots = []
      this.load()
    },
    close () { if (!this.busy) this.visible = false },
    async load () {
      this.busy = true
      this.depotIds = []
      try {
        const res = await getAction('/storeDepot/options', {})
        if (res.code !== 200) return this.$message.error(res.data || '门店加载失败')
        this.stores = res.data.stores
        this.depots = res.data.depots
      } catch (e) {
        this.$message.error('无法加载门店，请检查服务及门店数据表')
      } finally { this.busy = false }
    },
    confirmBinding () {
      if (this.busy || !this.depotIds.length) return
      if (!this.storeId && (!this.code || !this.name)) return this.$message.warning('请填写门店编码和名称')
      const store = this.stores.find(s => s.id === this.storeId)
      const names = this.available.filter(d => this.depotIds.includes(d.id)).map(d => d.depotName)
      const payload = { storeId: this.storeId || null, code: this.code, name: this.name, depotIds: this.depotIds.slice() }
      this.$confirm({
        title: '确认仓库归属',
        content: '将 ' + names.join('、') + ' 绑定至 ' + (store ? store.name : this.name) + '。此处不支持直接改绑。',
        onOk: () => this.save(payload)
      })
    },
    async save (payload) {
      this.busy = true
      try {
        const res = await postAction('/storeDepot/bind', payload)
        if (res.code !== 200) return this.$message.error(res.data || '绑定失败')
        this.storeId = res.data
        this.code = this.name = ''
        this.$message.success('门店仓库已绑定')
        await this.load()
      } catch (e) {
        this.$message.error('未确认保存结果，请重新打开核对')
      } finally { this.busy = false }
    }
  }
}
</script>
<style scoped>
.store-form { margin: 18px 0; }
</style>
