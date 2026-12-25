<template>
  <div class="store-price-page">
    <a-tabs v-model="tab">
      <a-tab-pane key="price" tab="门店零售价">
        <a-alert type="info" show-icon message="总部零售价来自商品档案。门店价按门店+商品+SKU+零售单位+生效时间取最新有效值；未设置门店价或恢复总部定价时使用总部零售价。同一门店下所有仓库共用门店价。" />
        <div class="toolbar">
          <span>门店：</span>
          <a-select v-model="storeId" style="width:220px" placeholder="请选择门店" @change="loadPrices">
            <a-select-option v-for="s in stores" :key="s.id" :value="s.id">{{ s.code }} {{ s.name }}</a-select-option>
          </a-select>
          <a-input-search v-model.trim="keyword" placeholder="商品名称/条码/规格" style="width:260px" @search="loadPrices" allow-clear />
          <a-button icon="reload" @click="loadPrices">查询</a-button>
        </div>
        <a-table size="small" rowKey="extendId" :loading="busy" :dataSource="prices" :pagination="{pageSize:10}" :scroll="{x:1180}">
          <a-table-column title="商品 / 规格" key="material">
            <template slot-scope="text, row">
              <div>{{ row.materialName }}</div>
              <small class="muted">规格：{{ row.sku || '默认规格' }}</small>
            </template>
          </a-table-column>
          <a-table-column title="规格型号" key="model">
            <template slot-scope="text, row">{{ row.standard }} {{ row.model }}</template>
          </a-table-column>
          <a-table-column dataIndex="retailUnit" title="零售单位" />
          <a-table-column dataIndex="barCode" title="零售条码" />
          <a-table-column title="总部零售价" key="hqPrice">
            <template slot-scope="text, row">{{ money(row.hqPrice) }}</template>
          </a-table-column>
          <a-table-column title="门店零售价 / 生效价" key="storePrice">
            <template slot-scope="text, row">
              <span>{{ money(row.storePrice) }}</span>
              <a-tag v-if="row.priceSource" :color="row.priceSource === 'STORE' ? 'blue' : 'default'" style="margin-left:6px">
                {{ row.priceSource === 'STORE' ? '门店价' : '总部价' }}
              </a-tag>
              <div><small class="muted">生效价：{{ money(row.effectivePrice) }} {{ row.effectiveTime || '' }}</small></div>
            </template>
          </a-table-column>
          <a-table-column title="操作" key="action" :width="170" fixed="right">
            <template slot-scope="text, row">
              <a @click="openPrice(row)">设价</a>
              <a-divider type="vertical" />
              <a-popconfirm title="恢复为总部定价？" @confirm="resetPrice(row)" :disabled="row.storePrice === null || row.storePrice === undefined">
                <a :class="{disabled: row.storePrice === null || row.storePrice === undefined}">恢复总部价</a>
              </a-popconfirm>
            </template>
          </a-table-column>
        </a-table>
      </a-tab-pane>

      <a-tab-pane key="label" tab="商品标签打印">
        <a-alert type="info" show-icon message="支持采购入库单（含门店直收采购）与调拨出库单。默认按实收基础数量÷零售单位换算比例向上取整生成张数，可逐行或批量修改；打印不改变库存。缺条码、售价或换算关系的明细会逐行提示。" />
        <div class="toolbar">
          <span>单据：</span>
          <a-input-search v-model.trim="billNo" placeholder="采购入库/调拨出库单号或ID" style="width:280px" @search="loadLabelPreview" allow-clear />
          <span>标签模板：</span>
          <a-select v-model="templateCode" style="width:220px" @change="onTemplateChange">
            <a-select-option v-for="t in templates" :key="t.code" :value="t.code">{{ t.name }}（{{ t.widthMm }}×{{ t.heightMm }}mm）</a-select-option>
          </a-select>
          <a-button @click="templateModal = true">模板管理</a-button>
        </div>

        <template v-if="preview && preview.bill">
          <a-descriptions size="small" :column="3" bordered style="margin:12px 0">
            <a-descriptions-item label="单据编号">{{ preview.bill.number }}</a-descriptions-item>
            <a-descriptions-item label="类型">{{ preview.bill.type }} / {{ preview.bill.subType }}</a-descriptions-item>
            <a-descriptions-item label="审核状态">{{ preview.bill.status === '1' ? '已审核' : (preview.bill.status === '0' ? '未审核' : preview.bill.status) }}</a-descriptions-item>
          </a-descriptions>
          <div class="toolbar">
            <a-button @click="restoreDefaults">恢复默认张数</a-button>
            <a-input-number v-model="batchCount" :min="0" :precision="0" style="width:130px" placeholder="统一张数" />
            <a-button @click="applyBatchCount">批量设置张数</a-button>
            <a-button @click="refreshPreview">刷新预览</a-button>
            <a-button type="primary" icon="printer" :loading="printing" @click="doPrint(false)">打印 / 补打</a-button>
            <a-button icon="history" @click="openHistory">打印历史</a-button>
          </div>
          <a-table size="small" rowKey="itemId" :dataSource="preview.rows" :pagination="false" :scroll="{x:1350}">
            <a-table-column title="商品 / 规格" key="material">
              <template slot-scope="text, row">
                <div>{{ row.materialName }}</div>
                <small class="muted">规格：{{ row.sku || '默认规格' }} {{ row.specText }}</small>
              </template>
            </a-table-column>
            <a-table-column dataIndex="storeName" title="收货门店" />
            <a-table-column dataIndex="retailUnit" title="零售单位" />
            <a-table-column dataIndex="barCode" title="零售条码" />
            <a-table-column title="实收基础量" key="basicQty">
              <template slot-scope="text, row">{{ row.basicQty }} <small class="muted" v-if="row.factor">（÷{{ row.factor }}）</small></template>
            </a-table-column>
            <a-table-column dataIndex="defaultCount" title="默认张数" />
            <a-table-column title="零售价 / 来源" key="price">
              <template slot-scope="text, row">
                <span>{{ money(row.price) }}</span>
                <a-tag v-if="row.priceSource" :color="row.priceSource === 'STORE' ? 'blue' : 'default'" style="margin-left:4px">
                  {{ row.priceSource === 'STORE' ? '门店价' : '总部价' }}
                </a-tag>
                <div><small class="muted" v-if="row.effectiveTime">生效：{{ row.effectiveTime }}</small></div>
              </template>
            </a-table-column>
            <a-table-column title="提示" key="issues">
              <template slot-scope="text, row">
                <a-tag color="red" v-for="issue in row.issues" :key="issue">{{ issue }}</a-tag>
                <a-tag color="orange" v-if="row.count !== row.defaultCount && row.count > 0">张数与默认不一致</a-tag>
              </template>
            </a-table-column>
            <a-table-column title="打印张数" key="count" :width="140" fixed="right">
              <template slot-scope="text, row">
                <a-input-number v-model="row.count" :min="0" :precision="0" style="width:110px" @change="buildPreview" />
              </template>
            </a-table-column>
          </a-table>
          <div class="preview-title">标签预览（最多显示前18张，实际打印按打印张数输出）</div>
          <div class="label-preview" v-html="previewHtml"></div>
        </template>
        <a-empty v-else description="输入单据编号或ID并查询，查看可打印商品标签与零售价" />
      </a-tab-pane>
    </a-tabs>

    <a-modal v-model="priceModal" title="设置门店零售价" :confirmLoading="busy" @ok="savePrice" okText="保存">
      <p><b>{{ priceForm.materialName }}</b>（{{ priceForm.sku || '默认规格' }} / {{ priceForm.retailUnit }}）</p>
      <p class="muted">总部零售价：{{ money(priceForm.hqPrice) }}</p>
      <a-form layout="vertical">
        <a-form-item label="门店零售价">
          <a-input-number v-model="priceForm.price" :min="0" :precision="6" style="width:220px" />
        </a-form-item>
        <a-form-item label="生效时间（留空立即生效，格式 yyyy-MM-dd HH:mm:ss，可设未来时间）">
          <a-input v-model.trim="priceForm.effectiveTime" placeholder="yyyy-MM-dd HH:mm:ss" style="width:260px" />
        </a-form-item>
      </a-form>
    </a-modal>

    <a-modal v-model="templateModal" title="标签模板管理" width="900px" :footer="null">
      <a-table size="small" rowKey="code" :dataSource="templates" :pagination="false">
        <a-table-column dataIndex="code" title="模板编码" />
        <a-table-column dataIndex="name" title="模板名称" />
        <a-table-column title="尺寸(mm)" key="size">
          <template slot-scope="text, row">{{ row.widthMm }} × {{ row.heightMm }}</template>
        </a-table-column>
        <a-table-column dataIndex="barcodeType" title="条码类型" />
        <a-table-column title="字段" key="fields">
          <template slot-scope="text, row">{{ row.fields }}</template>
        </a-table-column>
        <a-table-column dataIndex="version" title="版本" />
        <a-table-column title="操作" key="action">
          <template slot-scope="text, row"><a @click="editTemplate(row)">编辑</a></template>
        </a-table-column>
      </a-table>
      <a-divider orientation="left">新建 / 编辑模板（保存后版本号+1并发布）</a-divider>
      <a-form layout="inline">
        <a-form-item label="编码"><a-input v-model.trim="tplForm.code" style="width:140px" :disabled="tplEditMode" /></a-form-item>
        <a-form-item label="名称"><a-input v-model.trim="tplForm.name" style="width:200px" /></a-form-item>
        <a-form-item label="宽mm"><a-input-number v-model="tplForm.widthMm" :min="10" :max="200" /></a-form-item>
        <a-form-item label="高mm"><a-input-number v-model="tplForm.heightMm" :min="10" :max="200" /></a-form-item>
        <a-form-item label="条码">
          <a-select v-model="tplForm.barcodeType" style="width:130px">
            <a-select-option value="CODE128">CODE128</a-select-option>
            <a-select-option value="EAN13">EAN13</a-select-option>
          </a-select>
        </a-form-item>
        <a-form-item label="字段">
          <a-checkbox-group v-model="tplForm.fields" :options="fieldOptions" />
        </a-form-item>
        <a-form-item>
          <a-button type="primary" :loading="busy" @click="saveTemplate">保存模板</a-button>
          <a-button @click="newTemplate">新建</a-button>
        </a-form-item>
      </a-form>
    </a-modal>

    <a-modal v-model="historyModal" title="标签打印 / 补打历史" width="1000px" :footer="null">
      <a-table size="small" rowKey="id" :loading="busy" :dataSource="historyRows" :pagination="{pageSize:10}" :scroll="{x:1100}">
        <a-table-column dataIndex="id" title="ID" />
        <a-table-column dataIndex="materialName" title="商品" />
        <a-table-column dataIndex="sku" title="规格" />
        <a-table-column dataIndex="storeName" title="门店" />
        <a-table-column dataIndex="retailUnit" title="零售单位" />
        <a-table-column dataIndex="barcode" title="条码" />
        <a-table-column dataIndex="quantity" title="实收基础量" />
        <a-table-column dataIndex="labelCount" title="打印张数" />
        <a-table-column title="零售价" key="price"><template slot-scope="text, row">{{ money(row.price) }} / {{ row.priceSource === 'STORE' ? '门店价' : '总部价' }}</template></a-table-column>
        <a-table-column title="模板" key="tpl"><template slot-scope="text, row">{{ row.templateCode }} v{{ row.templateVersion }}</template></a-table-column>
        <a-table-column dataIndex="operatorName" title="操作人" />
        <a-table-column dataIndex="printedAt" title="打印时间" />
      </a-table>
    </a-modal>
  </div>
</template>

<script>
import JsBarcode from 'jsbarcode'
import { getAction, postAction } from '@/api/manage'

export default {
  name: 'StorePriceList',
  data () {
    return {
      tab: 'price',
      busy: false,
      printing: false,
      stores: [],
      storeId: null,
      keyword: '',
      prices: [],
      priceModal: false,
      priceForm: {},
      billNo: '',
      templateCode: '',
      templates: [],
      preview: null,
      previewHtml: '',
      batchCount: 1,
      templateModal: false,
      tplEditMode: false,
      tplForm: { code: '', name: '', widthMm: 30, heightMm: 20, barcodeType: 'CODE128', fields: ['name', 'spec', 'unit', 'barcode', 'price', 'store'] },
      fieldOptions: [
        { label: '商品名称', value: 'name' },
        { label: '规格', value: 'spec' },
        { label: '单位', value: 'unit' },
        { label: '条码', value: 'barcode' },
        { label: '零售价', value: 'price' },
        { label: '门店名称', value: 'store' }
      ],
      historyModal: false,
      historyRows: []
    }
  },
  mounted () {
    this.init()
  },
  methods: {
    async run (fn) {
      if (this.busy) return
      this.busy = true
      try { await fn() } catch (e) { this.$message.error(e.message || '操作失败') } finally { this.busy = false }
    },
    dataOf (r) {
      if (!r || r.code !== 200) throw new Error(typeof (r && r.data) === 'string' ? r.data : ((r && r.data && r.data.message) || '操作失败'))
      return r.data
    },
    money (v) {
      if (v === null || v === undefined || v === '') return '-'
      const n = Number(v)
      return isNaN(n) ? v : '¥' + n.toFixed(2)
    },
    init () {
      this.run(async () => {
        this.stores = this.dataOf(await getAction('/storePrice/stores', {}))
        if (this.stores.length && !this.storeId) this.storeId = this.stores[0].id
        this.templates = this.dataOf(await getAction('/storePrice/templates', {}))
        if (this.templates.length) this.templateCode = this.templates[0].code
        if (this.storeId) await this.fetchPrices()
      })
    },
    loadPrices () {
      if (!this.storeId) return this.$message.warning('请选择门店')
      this.run(this.fetchPrices)
    },
    async fetchPrices () {
      this.prices = this.dataOf(await getAction('/storePrice/list', { storeId: this.storeId, keyword: this.keyword }))
    },
    openPrice (row) {
      this.priceForm = {
        storeId: this.storeId, materialId: row.materialId, sku: row.sku, retailUnit: row.retailUnit,
        materialName: row.materialName, hqPrice: row.hqPrice, price: row.storePrice !== null && row.storePrice !== undefined ? row.storePrice : row.hqPrice,
        effectiveTime: ''
      }
      this.priceModal = true
    },
    savePrice () {
      this.run(async () => {
        const p = this.priceForm
        if (p.price === null || p.price === undefined || p.price === '') throw new Error('请输入门店零售价')
        this.dataOf(await postAction('/storePrice/save', {
          storeId: p.storeId, materialId: p.materialId, sku: p.sku, retailUnit: p.retailUnit, price: p.price, effectiveTime: p.effectiveTime
        }))
        this.priceModal = false
        this.$message.success('门店零售价已保存')
        await this.fetchPrices()
      })
    },
    resetPrice (row) {
      this.run(async () => {
        this.dataOf(await postAction('/storePrice/reset', {
          storeId: this.storeId, materialId: row.materialId, sku: row.sku, retailUnit: row.retailUnit
        }))
        this.$message.success('已恢复总部定价')
        await this.fetchPrices()
      })
    },
    loadLabelPreview () {
      if (!this.billNo) return this.$message.warning('请输入单据编号或ID')
      this.run(async () => {
        await this.fetchTemplateList()
        const params = { templateCode: this.templateCode }
        if (/^\d+$/.test(this.billNo)) params.billId = this.billNo
        else params.number = this.billNo
        const data = this.dataOf(await getAction('/storePrice/label/preview', params))
        this.preview = data
        this.templates = data.templates || this.templates
        this.templateCode = data.template ? data.template.code : this.templateCode
        this.buildPreview()
      })
    },
    async fetchTemplateList () {
      this.templates = this.dataOf(await getAction('/storePrice/templates', {}))
      if (!this.templateCode && this.templates.length) this.templateCode = this.templates[0].code
    },
    currentTemplate () {
      return this.templates.find(t => t.code === this.templateCode) || (this.preview && this.preview.template)
    },
    refreshPreview () {
      if (!this.billNo) return
      this.run(async () => {
        const params = { templateCode: this.templateCode }
        if (/^\d+$/.test(this.billNo)) params.billId = this.billNo
        else params.number = this.billNo
        const oldCounts = {}
        ;(this.preview ? this.preview.rows : []).forEach(r => { oldCounts[r.itemId] = r.count })
        const data = this.dataOf(await getAction('/storePrice/label/preview', params))
        data.rows.forEach(r => { if (oldCounts[r.itemId] !== undefined) r.count = oldCounts[r.itemId] })
        this.preview = data
        this.buildPreview()
      })
    },
    onTemplateChange () {
      if (this.preview) this.buildPreview()
    },
    restoreDefaults () {
      if (!this.preview) return
      this.preview.rows.forEach(r => { r.count = r.defaultCount })
      this.buildPreview()
    },
    applyBatchCount () {
      if (!this.preview) return
      this.preview.rows.forEach(r => { r.count = this.batchCount })
      this.buildPreview()
    },
    moneyPlain (v) {
      if (v === null || v === undefined || v === '') return ''
      const n = Number(v)
      return isNaN(n) ? String(v) : n.toFixed(2)
    },
    escapeHtml (s) {
      return String(s === null || s === undefined ? '' : s).replace(/&/g, '&amp;').replace(/</g, '&lt;').replace(/>/g, '&gt;').replace(/"/g, '&quot;')
    },
    barcodeSvg (code, type) {
      const svg = document.createElementNS('http://www.w3.org/2000/svg', 'svg')
      try {
        JsBarcode(svg, String(code || ''), { format: type || 'CODE128', width: 1.3, height: 32, displayValue: false, margin: 0 })
        return svg.outerHTML
      } catch (e) {
        try {
          JsBarcode(svg, String(code || ''), { format: 'CODE128', width: 1.3, height: 32, displayValue: false, margin: 0 })
          return svg.outerHTML
        } catch (e2) { return '' }
      }
    },
    labelHtml (label, tpl) {
      const w = Number(tpl.widthMm || 30)
      const h = Number(tpl.heightMm || 20)
      const fields = String(tpl.fields || 'name,spec,unit,barcode,price,store').split(',').map(s => s.trim())
      const small = Math.max(2.0, Math.min(3.0, h / 9))
      const big = Math.max(2.6, Math.min(4.0, h / 6.5))
      const style = 'display:inline-flex;flex-direction:column;justify-content:space-between;width:' + w + 'mm;height:' + h + 'mm;box-sizing:border-box;padding:0.8mm 1.2mm;border:1px solid #ddd;overflow:hidden;margin:1mm;background:#fff;color:#000;line-height:1.15;font-family:Arial,"Microsoft YaHei",sans-serif;font-size:' + small + 'mm;page-break-inside:avoid;'
      let body = ''
      if (fields.includes('name')) body += '<div style="font-weight:bold;font-size:' + big + 'mm;white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">' + this.escapeHtml(label.materialName) + '</div>'
      if (fields.includes('spec')) {
        const spec = [label.sku, label.specText].filter(x => x).join(' ')
        if (spec) body += '<div style="white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">' + this.escapeHtml(spec) + '</div>'
      }
      const meta = []
      if (fields.includes('unit') && label.retailUnit) meta.push('单位:' + label.retailUnit)
      if (fields.includes('price') && label.price !== null && label.price !== undefined) meta.push('零售价:¥' + this.moneyPlain(label.price))
      if (meta.length) body += '<div style="font-weight:bold;white-space:nowrap;">' + this.escapeHtml(meta.join(' ')) + '</div>'
      if (fields.includes('barcode')) {
        body += '<div style="text-align:center;line-height:0;flex:1;min-height:0;">' + this.barcodeSvg(label.barCode, tpl.barcodeType) + '<div style="font-size:' + small + 'mm;line-height:1.1;letter-spacing:0.3px;">' + this.escapeHtml(label.barCode) + '</div></div>'
      }
      if (fields.includes('store') && label.storeName) body += '<div style="white-space:nowrap;overflow:hidden;text-overflow:ellipsis;">' + this.escapeHtml(label.storeName) + '</div>'
      return '<div style="' + style + '">' + body + '</div>'
    },
    buildPreview () {
      if (!this.preview) { this.previewHtml = ''; return }
      const tpl = this.currentTemplate() || this.preview.template
      let html = ''
      let shown = 0
      for (const r of this.preview.rows) {
        const n = Math.max(0, parseInt(r.count || 0, 10))
        if (!n) continue
        const label = { materialName: r.materialName, sku: r.sku, specText: r.specText, retailUnit: r.retailUnit, barCode: r.barCode, price: r.price, storeName: r.storeName }
        for (let i = 0; i < n && shown < 18; i++, shown++) html += this.labelHtml(label, tpl)
      }
      this.previewHtml = html || '<div class="muted">没有打印张数大于0的明细</div>'
    },
    async doPrint () {
      if (!this.preview) return
      this.printing = true
      try {
        const payload = {
          billId: this.preview.bill.id, templateCode: this.templateCode,
          rows: this.preview.rows.map(r => ({ itemId: r.itemId, count: parseInt(r.count || 0, 10) }))
        }
        const data = this.dataOf(await postAction('/storePrice/label/print', payload))
        const tpl = data.template
        let html = ''
        for (const row of data.labels) {
          const label = { materialName: row.materialName, sku: row.sku, specText: row.specText, retailUnit: row.retailUnit, barCode: row.barCode, price: row.price, storeName: row.storeName }
          const single = this.labelHtml(label, tpl)
          html += single.repeat(Math.max(0, parseInt(row.count, 10)))
        }
        const win = window.open('', '_blank')
        if (!win) throw new Error('请允许弹出打印窗口后重试')
        win.document.title = '商品标签-' + data.bill.number
        win.document.open()
        win.document.write('<!DOCTYPE html><html><head><meta charset="utf-8"><style>@page{size:' + tpl.widthMm + 'mm ' + tpl.heightMm + 'mm;margin:0}body{margin:0;padding:0;background:#fff}div{box-sizing:border-box}</style></head><body>' + html + '</body></html>')
        win.document.close()
        win.focus()
        setTimeout(() => win.print(), 300)
        if (data.warnings && data.warnings.length) {
          this.$warning({
            title: '打印张数提示',
            content: data.warnings.map(w => w.materialName + '：' + w.message).join('；')
          })
        } else {
          this.$message.success('已生成 ' + data.total + ' 张标签，并记录打印历史')
        }
        this.refreshPreview()
      } catch (e) {
        this.$message.error(e.message || '打印失败')
      } finally {
        this.printing = false
      }
    },
    openHistory () {
      if (!this.preview) return
      this.run(async () => {
        this.historyRows = this.dataOf(await getAction('/storePrice/label/history', { billId: this.preview.bill.id }))
        this.historyModal = true
      })
    },
    editTemplate (row) {
      this.tplEditMode = true
      this.tplForm = {
        code: row.code, name: row.name, widthMm: Number(row.widthMm), heightMm: Number(row.heightMm),
        barcodeType: row.barcodeType, fields: String(row.fields || '').split(',').filter(Boolean)
      }
    },
    newTemplate () {
      this.tplEditMode = false
      this.tplForm = { code: '', name: '', widthMm: 30, heightMm: 20, barcodeType: 'CODE128', fields: ['name', 'spec', 'unit', 'barcode', 'price', 'store'] }
    },
    saveTemplate () {
      this.run(async () => {
        this.dataOf(await postAction('/storePrice/templates', this.tplForm))
        this.$message.success('模板已保存并发布')
        await this.fetchTemplateList()
        this.templateCode = this.tplForm.code
        if (this.preview) {
          this.preview.template = this.templates.find(t => t.code === this.templateCode) || this.preview.template
          this.buildPreview()
        }
        this.templateModal = false
      })
    }
  }
}
</script>

<style scoped>
.store-price-page { background: #fff; padding: 16px; }
.toolbar { margin: 12px 0; display: flex; flex-wrap: wrap; align-items: center; gap: 8px; }
.muted { color: #8a94a6; }
.disabled { color: #bbb; cursor: not-allowed; }
.preview-title { margin: 14px 0 6px; font-weight: bold; }
.label-preview { border: 1px dashed #cfd8e3; padding: 8px; min-height: 60px; max-height: 460px; overflow: auto; background: #fafbfd; }
</style>
