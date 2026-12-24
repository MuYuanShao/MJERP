<template>
  <a-modal :visible="visible" :title="material ? material.name + ' · 包装与条码' : '统一编码中心'"
           :width="970" :footer="null" :maskClosable="false" @cancel="close">
    <a-spin :spinning="busy">
      <template v-if="material">
        <a-alert type="info" show-icon message="每个规格分别选择采购、零售与盘点单位。辅助码可扫码识别，零售标签统一使用选中零售单位的主码。" />
        <div class="packages">
          <table>
            <thead><tr><th>规格</th><th>包装单位</th><th>基础量</th><th>主条码</th><th>辅助码（回车添加）</th><th v-for="f in flags" :key="f.key">{{ f.label }}</th><th>Code128</th></tr></thead>
            <tbody><tr v-for="p in rows" :key="p.id">
              <td>{{ p.sku || '默认规格' }}</td><td>{{ p.unit }}</td><td>{{ p.factor }}</td><td>{{ p.code }}</td>
              <td><a-select mode="tags" v-model="p.aliases" :disabled="!owner" style="width:190px" :tokenSeparators="[',','，']" /></td>
              <td v-for="f in flags" :key="f.key">
                <a-radio :checked="p[f.key]" :disabled="!owner" @change="select(p,f.key)" />
              </td>
              <td><a @click="preview(p)">包装码</a> · <a @click="preview(rows.find(r => r.sku === p.sku && r.retail))">零售码</a></td>
            </tr></tbody>
          </table>
        </div>
        <a-button type="primary" v-if="owner" :disabled="!rows.length" @click="savePackages">保存包装设置</a-button>
        <a-empty v-if="!busy && !rows.length" description="该商品暂无包装条码" />
        <section v-if="selected" class="preview">
          <p>{{ selected.sku || '默认规格' }} · {{ selected.unit }}</p>
          <svg ref="barcode"></svg>
          <div><a-button icon="printer" @click="print">打印当前条码</a-button></div>
        </section>
      </template>
      <a-tabs v-else>
        <a-tab-pane key="rules" tab="编码规则">
          <p>日期可选。按期重置时日期必须包含对应周期。单据号保留原业务类型前缀，新规则仅影响后续发码。</p>
          <table>
            <thead><tr><th>对象</th><th>前缀</th><th>日期</th><th>重置周期</th><th>流水位数</th><th>示例</th><th>操作</th></tr></thead>
            <tbody><tr v-for="r in rules" :key="r.kind">
              <td>{{ labels[r.kind] }}</td>
              <td><a-input v-model.trim="r.prefix" :maxLength="12" style="width:110px" /></td>
              <td><a-select v-model="r.dateFormat" style="width:115px">
                <a-select-option v-for="(f,key) in formats" :key="key" :value="key">{{ f }}</a-select-option>
              </a-select></td>
              <td><a-select v-model="r.period" style="width:90px">
                <a-select-option v-for="(f,key) in periods" :key="key" :value="key">{{ f }}</a-select-option>
              </a-select></td>
              <td><a-input-number v-model="r.width" :min="4" :max="15" :precision="0" /></td>
              <td>{{ example(r) }}</td><td><a @click="updateRule(r)">保存</a></td>
            </tr></tbody>
          </table>
        </a-tab-pane>
        <a-tab-pane key="assign" tab="档案赋码">
          <p>选择现有档案并输入编码，留空可自动生成。已赋码档案保留原值。门店编码在组织与仓库页面生成。</p>
          <a-radio-group v-model="kind" @change="loadObjects">
            <a-radio-button v-for="key in ['PRODUCT','SKU','DEPOT','SUPPLIER']" :key="key" :value="key">{{ labels[key] }}</a-radio-button>
          </a-radio-group>
          <a-input-search v-model="keyword" placeholder="搜索名称或编号" style="width:240px;margin:12px" />
          <a-table size="small" rowKey="id" :dataSource="filtered" :pagination="{pageSize:8}">
            <a-table-column dataIndex="id" title="ID" />
            <a-table-column dataIndex="name" title="档案" />
            <a-table-column key="code" title="编码">
              <template slot-scope="text, row">
                <span v-if="row.code">{{ row.code }}</span>
                <span v-else><a-input v-model.trim="row.manual" placeholder="留空自动生成" style="width:180px" />
                  <a @click="assign(row)"> 确认赋码</a></span>
              </template>
            </a-table-column>
          </a-table>
        </a-tab-pane>
      </a-tabs>
    </a-spin>
  </a-modal>
</template>
<script>
import JsBarcode from 'jsbarcode'
import { getAction, postAction } from '@/api/manage'
export default {
  name: 'CodeCenter',
  props: { owner: Boolean },
  data () {
    return {
      visible:false, busy:false, material:null, rows:[], selected:null, rules:[], objects:[], keyword:'', kind:'PRODUCT',
      flags:[{key:'purchase',label:'采购'},{key:'retail',label:'零售'},{key:'count',label:'盘点'}],
      labels:{PRODUCT:'商品',SKU:'商品规格',DEPOT:'仓库',SUPPLIER:'供应商',STORE:'门店',BARCODE:'内部条码',BILL:'库存单据',FINANCE:'财务单据'},
      periods:{CONTINUE:'连续',DAY:'按日',MONTH:'按月',YEAR:'按年'},
      formats:{NONE:'不附日期',DAY:'YYYYMMDD',MONTH:'YYYYMM',YEAR:'YYYY'}
    }
  },
  computed: {
    filtered () { return this.objects.filter(o => [o.id,o.name,o.code].join(' ').includes(this.keyword)) }
  },
  methods: {
    async run (fn) {
      if (this.busy) return
      this.busy = true
      try { await fn() } catch (e) { this.$message.error(e.message || '操作失败') }
      finally { this.busy = false }
    },
    dataOf (r) {
      if (r.code !== 200) throw new Error(typeof r.data === 'string' ? r.data : (r.data && r.data.message) || '请核对数据和编码权限')
      return r.data
    },
    open (record) {
      this.material = record || null
      this.rows = []
      this.rules = []
      this.objects = []
      this.selected = null
      this.visible = true
      this.run(async () => {
        if (record) this.rows = this.dataOf(await getAction('/codes/packages',{materialId:record.id}))
        else {
          this.rules = this.dataOf(await getAction('/codes/rules',{}))
          await this.fetchObjects()
        }
      })
    },
    close () { if (!this.busy) this.visible=false },
    example (r) {
      const stamp = new Date().toISOString().slice(0,10).replace(/-/g,'')
      return r.prefix + stamp.slice(0,{NONE:0,DAY:8,MONTH:6,YEAR:4}[r.dateFormat]) + '1'.padStart(Math.min(15,r.width || 4),'0')
    },
    updateRule (r) {
      this.run(async () => {
        this.dataOf(await postAction('/codes/rule',r))
        this.$message.success('已保存编码规则')
      })
    },
    async fetchObjects () {
      this.objects = this.dataOf(await getAction('/codes/objects',{kind:this.kind})).map(o => ({...o,manual:''}))
    },
    loadObjects () { this.objects=[]; this.run(this.fetchObjects) },
    assign (o) {
      this.run(async () => {
        this.dataOf(await postAction('/codes/assign',{kind:this.kind,id:o.id,code:o.manual}))
        await this.fetchObjects()
        this.$message.success('已赋码')
      })
    },
    select (row,key) {
      this.rows.filter(r => r.sku === row.sku).forEach(r => { r[key] = r.id === row.id })
    },
    savePackages () {
      this.run(async () => {
        this.dataOf(await postAction('/codes/packages',{materialId:this.material.id,rows:this.rows}))
        this.$message.success('已保存包装与条码')
      })
    },
    preview (p) {
      this.selected = p
      this.$nextTick(() => {
        try { JsBarcode(this.$refs.barcode,p.code,{format:'CODE128',height:55,width:2}) }
        catch (e) { this.selected=null; this.$message.error('此条码不适用于 Code128') }
      })
    },
    print () {
      const win = window.open('','_blank')
      if (!win) return this.$message.warning('请允许弹出打印窗口')
      win.document.title = this.material.name
      win.document.body.appendChild(this.$refs.barcode.cloneNode(true))
      win.focus()
      win.print()
    }
  }
}
</script>
<style scoped>
table { width:100%; border-collapse:collapse; }
th, td { text-align:left; padding:9px 6px; border-bottom:1px solid #e5eaf1; }
th { background:#f3f6fa; }
.packages { overflow:auto; max-height:46vh; margin:14px 0; }
.preview { text-align:center; margin:14px auto; overflow:auto; }
</style>
