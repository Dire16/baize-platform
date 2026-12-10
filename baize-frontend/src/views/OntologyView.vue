<template>
  <div class="flex flex-col gap-3 flex-1 min-h-0">
    <!-- Unified Page Header with Crisp Underline Navigation Tabs -->
    <section class="bz-surface px-5 pt-4 pb-0 shrink-0">
      <div class="flex flex-wrap items-start justify-between gap-3 pb-3">
        <div class="space-y-0.5 min-w-0">
          <h2 class="text-[16px] font-semibold tracking-[-0.015em] text-slate-900">本体与能力编排台</h2>
          <p class="text-[12px] text-slate-500">
            统一管理外部系统接口、轻托管台账模型、白泽图元本体与动态表单沙盘策略
          </p>
        </div>

        <!-- Compact Summary KPIs -->
        <div class="flex items-center gap-4 text-[12px] text-slate-500 shrink-0 flex-wrap">
          <div class="flex items-center gap-1.5">
            <span class="text-slate-400">外部接口</span>
            <strong class="font-semibold text-slate-900 tabular">{{ externalConnectors.length }}</strong>
          </div>
          <span class="h-3.5 w-px bg-slate-200"></span>
          <div class="flex items-center gap-1.5">
            <span class="text-slate-400">轻托管模型</span>
            <strong class="font-semibold text-slate-900 tabular">{{ hostedModels.length }}</strong>
          </div>
          <span class="h-3.5 w-px bg-slate-200"></span>
          <div class="flex items-center gap-1.5">
            <span class="text-slate-400">图元本体</span>
            <strong class="font-semibold text-slate-900 tabular">{{ dbTypes.length }}</strong>
          </div>
          <span class="h-3.5 w-px bg-slate-200"></span>
          <div class="flex items-center gap-1.5">
            <span class="text-slate-400">显式关系</span>
            <strong class="font-semibold text-slate-900 tabular">{{ linkTypes.length }}</strong>
          </div>
          <span class="h-3.5 w-px bg-slate-200"></span>
          <div class="flex items-center gap-1.5">
            <span class="text-slate-400">AI 语义就绪</span>
            <strong class="font-semibold tabular" :class="semanticReadyCount === dbTypes.length && dbTypes.length > 0 ? 'text-emerald-700' : 'text-amber-700'">
              {{ semanticReadyCount }}/{{ dbTypes.length }}
            </strong>
          </div>
        </div>
      </div>

      <!-- Underline Tab Bar -->
      <div class="flex items-center gap-6 border-t border-slate-100 overflow-x-auto overflow-y-hidden">
        <button
          type="button"
          class="bz-tab-btn"
          :class="{ active: tab === 'connectors' }"
          @click="tab = 'connectors'"
        >
          <span>数据接入模式</span>
          <span class="text-[11px] tabular px-1.5 py-0.2 rounded bg-slate-100 text-slate-600 font-medium">
            {{ externalConnectors.length + hostedModels.length }}
          </span>
        </button>
        <button
          type="button"
          class="bz-tab-btn"
          :class="{ active: tab === 'ontology' }"
          @click="tab = 'ontology'"
        >
          <span>白泽图元本体</span>
          <span class="text-[11px] tabular px-1.5 py-0.2 rounded bg-slate-100 text-slate-600 font-medium">
            {{ dbTypes.length }}
          </span>
        </button>
        <button
          type="button"
          class="bz-tab-btn"
          :class="{ active: tab === 'links' }"
          @click="tab = 'links'"
        >
          <span>本体关系 (Link)</span>
          <span class="text-[11px] tabular px-1.5 py-0.2 rounded bg-slate-100 text-slate-600 font-medium">
            {{ linkTypes.length }}
          </span>
        </button>
        <button
          type="button"
          class="bz-tab-btn"
          :class="{ active: tab === 'schema' }"
          @click="tab = 'schema'"
        >
          <span>Schema 与沙盘配置</span>
          <span class="text-[11px] tabular px-1.5 py-0.2 rounded bg-slate-100 text-slate-600 font-medium">
            {{ actionSchemas.length + simStrategies.length }}
          </span>
        </button>
      </div>
    </section>

    <!-- Permission / Auth Guard Banner (only when current role has no ontology access) -->
    <div
      v-if="permissionDenied"
      class="bz-surface p-8 flex flex-col items-center justify-center text-center gap-3 flex-1"
    >
      <div class="w-10 h-10 rounded-lg bg-slate-100 border border-slate-200 flex items-center justify-center text-slate-500">
        <svg class="w-5 h-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.8">
          <path stroke-linecap="round" stroke-linejoin="round" d="M12 15v2m-6 4h12a2 2 0 002-2v-6a2 2 0 00-2-2H6a2 2 0 00-2 2v6a2 2 0 002 2zm10-10V7a4 4 0 00-8 0v4h8z" />
        </svg>
      </div>
      <div class="space-y-1 max-w-md">
        <h3 class="text-[14px] font-semibold text-slate-900">当前身份暂无本体编排权限</h3>
        <p class="text-[12.5px] text-slate-500">
          当前角色「{{ auth.currentUser?.displayName }} · {{ auth.currentUser?.roleName }}」受四维权限网关限制，无法读取或修改平台元本体与连接器配置。
        </p>
      </div>
      <button
        v-if="adminRoleCandidate"
        type="button"
        class="bz-btn-primary h-8 px-4 text-[12.5px] mt-1"
        @click="switchToAdminRole"
      >
        切换为「{{ adminRoleCandidate.displayName }} · {{ adminRoleCandidate.roleName }}」查看
      </button>
    </div>

    <!-- =========================================================
         Tab 1: Dual-Mode Data Access (External Systems vs Hosted)
         ========================================================= -->
    <div v-else-if="tab === 'connectors'" class="flex flex-col gap-3 flex-1 min-h-0 overflow-y-auto pb-16 md:pb-2 pr-0.5">
      <!-- Clean 2-Column Mode Selector -->
      <div class="grid grid-cols-1 md:grid-cols-2 gap-3 shrink-0">
        <button
          type="button"
          class="text-left px-4 py-3 rounded-[10px] border bg-white transition flex items-center justify-between gap-4"
          :class="
            accessSubMode === 'external'
              ? 'border-blue-600 ring-1 ring-blue-600/15 shadow-xs'
              : 'border-slate-200 hover:border-slate-300'
          "
          @click="accessSubMode = 'external'"
        >
          <div class="space-y-0.5 min-w-0">
            <div class="flex items-center gap-2">
              <span
                class="w-2 h-2 rounded-full shrink-0"
                :class="accessSubMode === 'external' ? 'bg-blue-600' : 'bg-slate-300'"
              ></span>
              <span class="text-[11px] font-medium text-slate-500">模式一 · 有系统单位</span>
            </div>
            <div class="font-semibold text-[13.5px] text-slate-900">外部已有系统接口对接</div>
          </div>
          <div class="text-right shrink-0">
            <div
              class="text-[20px] font-semibold tabular leading-none"
              :class="accessSubMode === 'external' ? 'text-blue-700' : 'text-slate-700'"
            >
              {{ externalConnectors.length }}
            </div>
            <div class="text-[10.5px] text-slate-400 mt-1">已配置</div>
          </div>
        </button>

        <button
          type="button"
          class="text-left px-4 py-3 rounded-[10px] border bg-white transition flex items-center justify-between gap-4"
          :class="
            accessSubMode === 'hosted'
              ? 'border-blue-600 ring-1 ring-blue-600/15 shadow-xs'
              : 'border-slate-200 hover:border-slate-300'
          "
          @click="accessSubMode = 'hosted'"
        >
          <div class="space-y-0.5 min-w-0">
            <div class="flex items-center gap-2">
              <span
                class="w-2 h-2 rounded-full shrink-0"
                :class="accessSubMode === 'hosted' ? 'bg-blue-600' : 'bg-slate-300'"
              ></span>
              <span class="text-[11px] font-medium text-slate-500">模式二 · 未建设系统</span>
            </div>
            <div class="font-semibold text-[13.5px] text-slate-900">纯建模 + Excel 轻托管台账</div>
          </div>
          <div class="text-right shrink-0">
            <div
              class="text-[20px] font-semibold tabular leading-none"
              :class="accessSubMode === 'hosted' ? 'text-blue-700' : 'text-slate-700'"
            >
              {{ hostedModels.length }}
            </div>
            <div class="text-[10.5px] text-slate-400 mt-1">模型数</div>
          </div>
        </button>
      </div>

      <!-- MODE 1: External Systems Connectors -->
      <template v-if="accessSubMode === 'external'">
        <div class="bz-surface px-4 py-3 flex flex-wrap items-center justify-between gap-3 shrink-0">
          <div class="min-w-0 space-y-0.5">
            <div class="flex items-center gap-2 flex-wrap">
              <h3 class="text-[13.5px] font-semibold text-slate-900">外部业务系统连接器</h3>
              <code class="bz-tag font-mono text-[10.5px]">sys_connector_config</code>
              <span class="text-[12px] text-slate-500 tabular">共 {{ externalConnectors.length }} 个</span>
            </div>
            <p class="text-[11.5px] text-slate-500">
              支持 REST API、只读数据库视图与 Webhook 推送，可随时探测连通性并导出标准接入规范
            </p>
          </div>
          <button
            type="button"
            class="bz-btn-primary h-8 px-3.5 text-[12px]"
            @click="openCreateConnectorModal"
          >
            <svg class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
              <path stroke-linecap="round" stroke-linejoin="round" d="M12 4v16m8-8H4" />
            </svg>
            新增外部系统接口
          </button>
        </div>

        <!-- Empty State -->
        <div
          v-if="externalConnectors.length === 0"
          class="bz-surface p-10 flex flex-col items-center justify-center text-center gap-2.5"
        >
          <div class="w-9 h-9 rounded-lg bg-slate-100 border border-slate-200 flex items-center justify-center text-slate-400">
            <svg class="w-4.5 h-4.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.8">
              <path stroke-linecap="round" stroke-linejoin="round" d="M13.828 10.172a4 4 0 00-5.656 0l-4 4a4 4 0 105.656 5.656l1.102-1.101m-.758-4.899a4 4 0 005.656 0l4-4a4 4 0 00-5.656-5.656l-1.1 1.1" />
            </svg>
          </div>
          <div class="text-[13px] font-medium text-slate-800">暂无外部系统连接器</div>
          <p class="text-[12px] text-slate-500 max-w-sm">
            点击上方「新增外部系统接口」配置 OA / ERP / SCADA 接入端点与字段映射规则。
          </p>
        </div>

        <!-- Connector Cards Grid -->
        <div v-else class="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-3.5">
          <article
            v-for="c in externalConnectors"
            :key="c.connectorCode"
            class="bz-card bz-card-interactive p-4 flex flex-col justify-between gap-3.5"
          >
            <div class="space-y-3">
              <!-- Card Header with System Icon -->
              <div class="flex items-start justify-between gap-2.5">
                <div class="flex items-center gap-3 min-w-0">
                  <label
                    class="group relative w-10 h-10 rounded-[10px] border border-slate-200 bg-slate-50 overflow-hidden shrink-0 cursor-pointer flex items-center justify-center"
                    title="点击上传或更换系统图标"
                  >
                    <img
                      v-if="resolveConnectorIcon(c)"
                      :src="resolveConnectorIcon(c)"
                      :alt="c.connectorName"
                      class="w-full h-full object-cover"
                    />
                    <span v-else class="text-[14px] font-semibold text-blue-700">
                      {{ (c.connectorName || c.connectorCode).slice(0, 1) }}
                    </span>
                    <span class="absolute inset-0 bg-slate-900/55 text-white text-[10px] font-medium flex items-center justify-center opacity-0 group-hover:opacity-100 transition">
                      换图
                    </span>
                    <input
                      type="file"
                      accept="image/png,image/jpeg,image/svg+xml,image/webp"
                      class="hidden"
                      @change="(e) => onQuickCardIconUpload(c, e)"
                    />
                  </label>

                  <div class="min-w-0">
                    <h4 class="font-semibold text-[13.5px] text-slate-900 truncate">{{ c.connectorName }}</h4>
                    <div class="text-[11px] font-mono text-slate-500 truncate mt-0.5">
                      {{ c.connectorCode }}
                      <span class="text-slate-300 mx-1">/</span>
                      <span>{{ c.boundObjectType }}</span>
                    </div>
                  </div>
                </div>

                <span class="bz-tag bz-tag-status-ok shrink-0 tabular">
                  <span class="w-1.5 h-1.5 rounded-full bg-emerald-500"></span>
                  {{ probeMap[c.connectorCode] ? `在线 ${probeMap[c.connectorCode].latencyMs}ms` : c.status }}
                </span>
              </div>

              <!-- Neutral Technical Metadata Tags -->
              <div class="flex flex-wrap gap-1.5">
                <span class="bz-tag font-mono text-[10.5px]">{{ c.protocol }}</span>
                <span class="bz-tag text-[10.5px]">
                  {{ c.accessMode === 'BIDIRECTIONAL' ? '双向写回' : '只读抽取' }}
                </span>
                <span class="bz-tag font-mono text-[10.5px]">{{ c.authType }}</span>
              </div>

              <!-- Concise Description -->
              <p v-if="c.description" class="text-[12px] text-slate-500 line-clamp-2 leading-relaxed">
                {{ c.description }}
              </p>
            </div>

            <!-- Card Footer Actions -->
            <div class="pt-3 border-t border-slate-100 flex items-center justify-between gap-2">
              <button
                type="button"
                class="bz-btn-secondary h-7 px-2.5 text-[11.5px] text-blue-700 border-blue-200 hover:bg-blue-50 hover:border-blue-300"
                @click="openIntegrationDoc(c.connectorCode)"
              >
                接入文档
              </button>
              <div class="flex items-center gap-1">
                <button
                  type="button"
                  class="bz-btn-ghost h-7 px-2.5 text-[11.5px]"
                  @click="openEditConnectorModal(c)"
                >
                  配置
                </button>
                <button
                  type="button"
                  class="bz-btn-ghost h-7 px-2.5 text-[11.5px]"
                  @click="probeConnector(c.connectorCode)"
                >
                  连通探针
                </button>
              </div>
            </div>
          </article>
        </div>
      </template>

      <!-- MODE 2: Hosted Pure Modeling -->
      <template v-else>
        <div class="bz-surface px-4 py-3 flex flex-wrap items-center justify-between gap-3 shrink-0">
          <div class="min-w-0 space-y-0.5">
            <div class="flex items-center gap-2 flex-wrap">
              <h3 class="text-[13.5px] font-semibold text-slate-900">轻托管台账模型库</h3>
              <span class="bz-tag tabular">{{ hostedModels.length }} 个模型</span>
              <span class="bz-tag tabular">实存 {{ hostedInstanceCount }} 条台账</span>
            </div>
            <p class="text-[11.5px] text-slate-500">
              建立纯本体模型后导出标准 Excel 采集模板，经萃取台体检导入即可形成带权限与审计的活台账
            </p>
          </div>
          <div class="flex items-center gap-2">
            <button
              type="button"
              class="bz-btn-secondary h-8 px-3 text-[12px]"
              @click="router.push('/extraction')"
            >
              上传 Excel 建库
            </button>
            <button
              type="button"
              class="bz-btn-primary h-8 px-3.5 text-[12px]"
              @click="openCreateHostedModelModal"
            >
              <svg class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                <path stroke-linecap="round" stroke-linejoin="round" d="M12 4v16m8-8H4" />
              </svg>
              新建轻托管模型
            </button>
          </div>
        </div>

        <!-- Empty State -->
        <div
          v-if="hostedModels.length === 0"
          class="bz-surface p-10 flex flex-col items-center justify-center text-center gap-2.5"
        >
          <div class="text-[13px] font-medium text-slate-800">暂无轻托管台账模型</div>
          <p class="text-[12px] text-slate-500 max-w-sm">
            点击上方「新建轻托管模型」定义字段结构，即可自动生成标准 Excel 采集模板。
          </p>
        </div>

        <div v-else class="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-3.5">
          <article
            v-for="m in hostedModels"
            :key="m.typeCode"
            class="bz-card bz-card-interactive p-4 flex flex-col justify-between gap-3.5"
          >
            <div class="space-y-3">
              <div class="flex items-start justify-between gap-2">
                <div class="min-w-0">
                  <h4 class="font-semibold text-[13.5px] text-slate-900 truncate">{{ m.typeName }}</h4>
                  <div class="text-[11px] font-mono text-slate-500 mt-0.5 truncate">
                    {{ m.typeCode }} · {{ m.industryDomain }}
                  </div>
                </div>
                <span class="bz-tag bz-tag-accent tabular shrink-0">
                  {{ m.hostedCount }} 条
                </span>
              </div>

              <div class="space-y-1.5">
                <div class="text-[11px] font-medium text-slate-500">已建模字段（Excel 列头）</div>
                <div class="flex flex-wrap gap-1.5">
                  <span
                    v-for="f in (m.fieldSchema || [])"
                    :key="f.key"
                    class="bz-tag text-[10.5px]"
                  >
                    <span>{{ f.label }}</span>
                    <span class="font-mono text-slate-400">{{ f.key }}</span>
                  </span>
                </div>
              </div>
            </div>

            <div class="pt-3 border-t border-slate-100 flex items-center justify-between gap-2">
              <button
                type="button"
                class="bz-btn-secondary h-7 px-2.5 text-[11.5px] text-blue-700 border-blue-200 hover:bg-blue-50 hover:border-blue-300"
                @click="downloadExcelTemplate(m.typeCode)"
              >
                下载 Excel 模板
              </button>
              <div class="flex items-center gap-1">
                <button
                  type="button"
                  class="bz-btn-ghost h-7 px-2.5 text-[11.5px]"
                  @click="openEditHostedModel(m.typeCode)"
                >
                  编辑
                </button>
                <button
                  type="button"
                  class="bz-btn-ghost h-7 px-2.5 text-[11.5px]"
                  @click="jumpToPreviewModel(m.typeCode)"
                >
                  预览表单
                </button>
              </div>
            </div>
          </article>
        </div>
      </template>
    </div>

    <!-- =========================================================
         Tab 2: Meta-Ontology List + Live Dialog Form Preview
         ========================================================= -->
    <div v-else-if="tab === 'ontology'" class="grid grid-cols-1 xl:grid-cols-12 gap-3 flex-1 min-h-0 overflow-y-auto xl:overflow-hidden pb-16 md:pb-0">
      <!-- Left: Meta-Ontology Table -->
      <section class="xl:col-span-7 bz-surface flex flex-col min-h-[340px] xl:min-h-0 overflow-hidden">
        <div class="px-4 py-3 border-b border-slate-200 flex flex-wrap items-center justify-between gap-2 shrink-0">
          <div class="min-w-0">
            <div class="flex items-center gap-2">
              <h3 class="text-[13.5px] font-semibold text-slate-900">图元本体清单</h3>
              <span class="bz-tag tabular">{{ dbTypes.length }} 类</span>
            </div>
            <p class="text-[11.5px] text-slate-500 mt-0.5">选中任意元对象，在实时预览面板中查看工作台对话表单效果</p>
          </div>
          <div class="flex flex-wrap items-center gap-1.5">
            <button type="button" class="bz-btn-secondary h-7 px-2.5 text-[11.5px] text-blue-700 border-blue-200 hover:bg-blue-50" @click="openCatalogModal">
              AI 路由目录预览
            </button>
            <button type="button" class="bz-btn-secondary h-7 px-2.5 text-[11.5px]" @click="exportTemplatePack">
              导出模板包
            </button>
            <label class="bz-btn-secondary h-7 px-2.5 text-[11.5px] cursor-pointer">
              导入模板包
              <input type="file" accept=".json" class="hidden" @change="handleImportTemplate" />
            </label>
            <button type="button" class="bz-btn-primary h-7 px-3 text-[11.5px]" @click="openCreateTypeModal">
              新建元本体
            </button>
          </div>
        </div>

        <div class="overflow-auto flex-1">
          <table class="w-full text-left border-collapse text-[12px]">
            <thead class="sticky top-0 bg-slate-50 border-b border-slate-200 z-10">
              <tr class="text-[11.5px] font-semibold text-slate-500 whitespace-nowrap">
                <th class="py-2.5 px-4">元对象 / 语义就绪</th>
                <th class="py-2.5 px-3">口语别名 (Aliases)</th>
                <th class="py-2.5 px-3">接入模式</th>
                <th class="py-2.5 px-3 text-right">实例数</th>
                <th class="py-2.5 px-3">字段 Schema</th>
                <th class="py-2.5 px-4 text-right">操作</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-slate-100">
              <tr v-if="dbTypes.length === 0">
                <td colspan="6" class="py-12 px-4 text-center text-[12px] text-slate-400">
                  暂无元本体记录，点击右上角「新建元本体」或导入集团模板包。
                </td>
              </tr>
              <tr
                v-for="t in dbTypes"
                :key="t.typeCode"
                class="cursor-pointer transition"
                :class="
                  previewTypeCode === t.typeCode
                    ? 'bg-blue-50/70'
                    : 'hover:bg-slate-50'
                "
                @click="previewTypeCode = t.typeCode"
              >
                <td
                  class="py-3 px-4 border-l-2"
                  :class="previewTypeCode === t.typeCode ? 'border-l-blue-600' : 'border-l-transparent'"
                >
                  <div class="flex items-center gap-2">
                    <span class="font-semibold text-slate-900">{{ t.typeName }}</span>
                    <span
                      class="inline-flex items-center gap-1 text-[10px] font-medium px-1.5 py-0.5 rounded-md border"
                      :class="
                        isTypeSemanticReady(t)
                          ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                          : 'bg-amber-50 text-amber-700 border-amber-200'
                      "
                      :title="isTypeSemanticReady(t) ? '已配置业务场景描述与口语别名，可被大模型语义路由命中' : '请编辑补全业务场景描述与口语别名'"
                    >
                      <span
                        class="w-1.5 h-1.5 rounded-full"
                        :class="isTypeSemanticReady(t) ? 'bg-emerald-500' : 'bg-amber-500'"
                      ></span>
                      {{ isTypeSemanticReady(t) ? 'AI 就绪' : '待补语义' }}
                    </span>
                  </div>
                  <div class="text-[11px] font-mono text-slate-500 mt-0.5">
                    {{ t.typeCode }} · {{ t.industryDomain }}
                  </div>
                </td>
                <td class="py-3 px-3">
                  <div v-if="(t.aliases || []).length > 0" class="flex flex-wrap gap-1 max-w-[190px]">
                    <span
                      v-for="alias in (t.aliases || []).slice(0, 3)"
                      :key="alias"
                      class="bz-tag text-[10px]"
                    >
                      {{ alias }}
                    </span>
                    <span v-if="(t.aliases || []).length > 3" class="text-[10.5px] text-slate-400 self-center tabular">
                      +{{ (t.aliases || []).length - 3 }}
                    </span>
                  </div>
                  <span v-else class="text-[11px] text-slate-400">未配置别名</span>
                </td>
                <td class="py-3 px-3 whitespace-nowrap">
                  <span class="bz-tag text-[10.5px]">
                    {{ t.adapterMode === 'HOSTED_LEDGER' ? '纯建模轻托管' : '外部系统接口' }}
                  </span>
                </td>
                <td class="py-3 px-3 text-right font-semibold tabular text-slate-800">
                  {{ t.instanceCount ?? 0 }}
                </td>
                <td class="py-3 px-3">
                  <div class="flex flex-wrap gap-1 max-w-[180px]">
                    <span
                      v-for="f in (t.fieldSchema || []).slice(0, 2)"
                      :key="f.key"
                      class="bz-tag font-mono text-[10px]"
                      :title="f.type ? `${f.label} (${f.type}${f.unit ? ' · ' + f.unit : ''})` : f.label"
                    >
                      {{ f.key }}<span v-if="f.type" class="text-slate-400 ml-0.5">:{{ f.type }}</span>
                    </span>
                    <span v-if="(t.fieldSchema || []).length > 2" class="text-[10.5px] text-slate-400 self-center tabular">
                      +{{ t.fieldSchema.length - 2 }}
                    </span>
                  </div>
                </td>
                <td class="py-3 px-4 text-right whitespace-nowrap">
                  <button
                    type="button"
                    class="bz-btn-ghost h-7 px-2.5 text-[11.5px] text-blue-700 hover:bg-blue-50"
                    @click.stop="openEditTypeModal(t)"
                  >
                    编辑
                  </button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <!-- Right: Live Dialog Form Preview -->
      <section class="xl:col-span-5 flex flex-col min-h-[420px] xl:min-h-0">
        <DialogFormPreview
          class="flex-1 min-h-0"
          mode="ontology"
          :ontology-data="selectedPreviewType"
        />
      </section>
    </div>

    <!-- =========================================================
         Tab 3: Explicit Ontology Link Types (onto_link_type)
         ========================================================= -->
    <div v-else-if="tab === 'links'" class="flex flex-col gap-3 flex-1 min-h-0 overflow-hidden pb-16 md:pb-0">
      <div class="bz-surface px-4 py-3 flex flex-wrap items-center justify-between gap-3 shrink-0">
        <div class="min-w-0 space-y-0.5">
          <div class="flex items-center gap-2 flex-wrap">
            <h3 class="text-[13.5px] font-semibold text-slate-900">显式本体关系元模型 (Link Type)</h3>
            <code class="bz-tag font-mono text-[10.5px]">onto_link_type</code>
            <span class="text-[12px] text-slate-500 tabular">共 {{ linkTypes.length }} 条</span>
          </div>
          <p class="text-[11.5px] text-slate-500">
            声明对象间多跳关联规则与 AI 关系语义，供智能体跨对象查询与白泽图动态展开（替代硬编码关系）
          </p>
        </div>
        <div class="flex items-center gap-2">
          <button type="button" class="bz-btn-secondary h-8 px-3 text-[12px]" @click="openCatalogModal">
            AI 路由目录预览
          </button>
          <button type="button" class="bz-btn-primary h-8 px-3.5 text-[12px]" @click="openCreateLinkModal">
            <svg class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
              <path stroke-linecap="round" stroke-linejoin="round" d="M12 4v16m8-8H4" />
            </svg>
            新建本体关系
          </button>
        </div>
      </div>

      <section class="bz-surface flex-1 min-h-0 overflow-hidden flex flex-col">
        <div class="overflow-auto flex-1">
          <table class="w-full text-left border-collapse text-[12px]">
            <thead class="sticky top-0 bg-slate-50 border-b border-slate-200 z-10">
              <tr class="text-[11.5px] font-semibold text-slate-500 whitespace-nowrap">
                <th class="py-2.5 px-4">关系名称 / 编码</th>
                <th class="py-2.5 px-3">源本体 → 目标本体</th>
                <th class="py-2.5 px-3">基数</th>
                <th class="py-2.5 px-3">关联规则 (joinRule)</th>
                <th class="py-2.5 px-3">AI 语义说明</th>
                <th class="py-2.5 px-4 text-right">操作</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-slate-100">
              <tr v-if="linkTypes.length === 0">
                <td colspan="6" class="py-12 px-4 text-center text-[12px] text-slate-400">
                  暂无显式本体关系，点击右上角「新建本体关系」声明对象关联路径。
                </td>
              </tr>
              <tr v-for="l in linkTypes" :key="l.linkCode" class="hover:bg-slate-50 transition">
                <td class="py-3 px-4">
                  <div class="font-semibold text-slate-900">{{ l.linkName }}</div>
                  <div class="text-[11px] font-mono text-slate-500 mt-0.5">{{ l.linkCode }}</div>
                </td>
                <td class="py-3 px-3 whitespace-nowrap">
                  <div class="inline-flex items-center gap-1.5 text-[11.5px]">
                    <span class="bz-tag font-mono">{{ l.sourceObjectType }}</span>
                    <span class="text-slate-400">→</span>
                    <span class="bz-tag font-mono">{{ l.targetObjectType }}</span>
                  </div>
                  <div v-if="l.sourceTypeName || l.targetTypeName" class="text-[10.5px] text-slate-400 mt-0.5">
                    {{ l.sourceTypeName || l.sourceObjectType }} → {{ l.targetTypeName || l.targetObjectType }}
                  </div>
                </td>
                <td class="py-3 px-3 whitespace-nowrap">
                  <span class="bz-tag font-mono text-[10.5px]">{{ l.cardinality }}</span>
                </td>
                <td class="py-3 px-3">
                  <code class="text-[11px] font-mono text-slate-600 bg-slate-50 border border-slate-200/80 rounded px-2 py-0.5 inline-block max-w-[240px] truncate" :title="JSON.stringify(l.joinRule)">
                    {{ summarizeJoinRule(l.joinRule) }}
                  </code>
                </td>
                <td class="py-3 px-3 max-w-[300px]">
                  <p class="text-[11.5px] text-slate-600 line-clamp-2 leading-relaxed">
                    {{ l.semanticDesc || '未填写语义说明' }}
                  </p>
                </td>
                <td class="py-3 px-4 text-right whitespace-nowrap">
                  <div class="inline-flex items-center gap-1">
                    <button
                      type="button"
                      class="bz-btn-ghost h-7 px-2.5 text-[11.5px] text-blue-700 hover:bg-blue-50"
                      @click="openEditLinkModal(l)"
                    >
                      编辑
                    </button>
                    <button
                      type="button"
                      class="bz-btn-ghost h-7 px-2 text-[11.5px] text-red-600 hover:bg-red-50"
                      @click="deleteLink(l.linkCode)"
                    >
                      删除
                    </button>
                  </div>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>
    </div>

    <!-- =========================================================
         Tab 3: Action Schema & Simulation Strategy Studio
         ========================================================= -->
    <div v-else class="grid grid-cols-1 lg:grid-cols-12 gap-3 flex-1 min-h-0 overflow-y-auto lg:overflow-hidden pb-16 md:pb-0">
      <!-- Left: Selector Sidebar -->
      <aside class="lg:col-span-3 bz-surface flex flex-col min-h-[220px] lg:min-h-0 overflow-hidden">
        <div class="overflow-y-auto flex-1 divide-y divide-slate-100">
          <!-- Action Schemas Section -->
          <div class="p-3 space-y-1.5">
            <div class="px-2 py-1 flex items-center justify-between">
              <span class="text-[11px] font-semibold uppercase tracking-wide text-slate-400">Action 动态表单</span>
              <span class="text-[11px] tabular text-slate-400">{{ actionSchemas.length }}</span>
            </div>
            <div v-if="actionSchemas.length === 0" class="px-2 py-3 text-[11.5px] text-slate-400">
              暂无动态表单契约
            </div>
            <button
              v-for="a in actionSchemas"
              :key="a.actionCode"
              type="button"
              class="w-full text-left px-3 py-2.5 rounded-lg border transition block"
              :class="
                selectedKind === 'action' && selectedCode === a.actionCode
                  ? 'bg-blue-50/75 border-blue-200 text-slate-900'
                  : 'bg-white border-transparent hover:bg-slate-50 text-slate-700'
              "
              @click="selectSchema('action', a.actionCode)"
            >
              <div class="font-medium text-[12.5px] truncate">{{ a.actionName }}</div>
              <div class="text-[10.5px] font-mono text-slate-500 mt-0.5 truncate">{{ a.actionCode }}</div>
              <div class="text-[10.5px] text-slate-400 mt-0.5 truncate">
                {{ a.targetObjectType }} · 规章 {{ (a.boundRuleCodes || []).length }} 项 · 触发词 {{ (a.triggerIntents || []).length }}
              </div>
            </button>
          </div>

          <!-- Simulation Strategies Section -->
          <div class="p-3 space-y-1.5">
            <div class="px-2 py-1 flex items-center justify-between">
              <span class="text-[11px] font-semibold uppercase tracking-wide text-slate-400">双方案沙盘策略</span>
              <span class="text-[11px] tabular text-slate-400">{{ simStrategies.length }}</span>
            </div>
            <div v-if="simStrategies.length === 0" class="px-2 py-3 text-[11.5px] text-slate-400">
              暂无沙盘策略配置
            </div>
            <button
              v-for="s in simStrategies"
              :key="s.simCode"
              type="button"
              class="w-full text-left px-3 py-2.5 rounded-lg border transition block"
              :class="
                selectedKind === 'sim' && selectedCode === s.simCode
                  ? 'bg-blue-50/75 border-blue-200 text-slate-900'
                  : 'bg-white border-transparent hover:bg-slate-50 text-slate-700'
              "
              @click="selectSchema('sim', s.simCode)"
            >
              <div class="font-medium text-[12.5px] truncate">{{ s.simName }}</div>
              <div class="text-[10.5px] font-mono text-slate-500 mt-0.5 truncate">{{ s.simCode }} · v{{ s.version }}</div>
              <div class="text-[10.5px] text-slate-400 mt-0.5 truncate">
                {{ s.industryDomain }} · {{ s.triggerObjectType }}
              </div>
            </button>
          </div>
        </div>
      </aside>

      <!-- Right: Split JSON Editor + Live Preview -->
      <section class="lg:col-span-9 bz-surface p-4 flex flex-col gap-3 min-h-[520px] lg:min-h-0 overflow-hidden">
        <div class="flex flex-wrap items-center justify-between gap-2 pb-3 border-b border-slate-100 shrink-0">
          <div class="min-w-0">
            <div class="flex items-center gap-2 flex-wrap">
              <h3 class="font-semibold text-[13.5px] text-slate-900">
                {{ selectedKind === 'action' ? 'Action 动态表单编排' : '零代码沙盘策略编排' }}
              </h3>
              <code class="bz-tag bz-tag-accent font-mono text-[11px]">{{ selectedCode || '未选择' }}</code>
            </div>
            <p class="text-[11.5px] text-slate-500 mt-0.5">编辑 JSON 契约后可即时同步查看对话预览与表单渲染结果</p>
          </div>
          <div class="flex items-center gap-2 shrink-0">
            <div class="bz-segmented text-[11.5px]">
              <button type="button" class="bz-seg-btn px-2.5 py-1" :class="{ active: studioLayout === 'split' }" @click="studioLayout = 'split'">
                分屏
              </button>
              <button type="button" class="bz-seg-btn px-2.5 py-1" :class="{ active: studioLayout === 'json' }" @click="studioLayout = 'json'">
                JSON
              </button>
              <button type="button" class="bz-seg-btn px-2.5 py-1" :class="{ active: studioLayout === 'preview' }" @click="studioLayout = 'preview'">
                预览
              </button>
            </div>
            <button
              type="button"
              class="bz-btn-primary h-8 px-3.5 text-[12px]"
              :disabled="savingSchema || !selectedCode"
              @click="saveCurrentJson"
            >
              {{ savingSchema ? '保存中...' : '保存并生效' }}
            </button>
          </div>
        </div>

        <div
          class="grid gap-3 flex-1 min-h-0"
          :class="studioLayout === 'split' ? 'grid-cols-1 xl:grid-cols-2' : 'grid-cols-1'"
        >
          <JsonCodeViewerEditor
            v-if="studioLayout !== 'preview'"
            v-model="editorJson"
            :label="selectedKind === 'action' ? `Action Schema · ${selectedCode || '未选择'}` : `沙盘策略 · ${selectedCode || '未选择'}`"
            container-class="h-full min-h-[380px]"
            body-height-class="min-h-[320px] h-full"
          />

          <DialogFormPreview
            v-if="studioLayout !== 'json'"
            class="h-full min-h-[320px]"
            :mode="selectedKind === 'action' ? 'action' : 'simulation'"
            :action-data="selectedKind === 'action' ? liveParsedAction : null"
            :simulation-data="selectedKind === 'sim' ? liveParsedSim : null"
            :linked-action="selectedKind === 'sim' ? linkedActionForSim : null"
            :parse-error="liveJsonError"
          />
        </div>
      </section>
    </div>

    <!-- =========================================================
         Modal 1: Create / Edit External System Connector
         ========================================================= -->
    <div
      v-if="connModalOpen"
      class="fixed inset-0 z-50 flex items-center justify-center modal-scrim p-4"
      @click.self="connModalOpen = false"
    >
      <div class="w-full max-w-3xl glass-modal p-5 space-y-4 max-h-[92vh] flex flex-col animate-in">
        <div class="flex items-start justify-between border-b border-slate-200 pb-3 shrink-0">
          <div>
            <h3 class="text-[15px] font-semibold text-slate-900">
              {{ editingExistingConn ? `配置外部系统接口：${connForm.connectorName}` : '新增外部系统接口连接器' }}
            </h3>
            <p class="text-[11.5px] text-slate-500 mt-0.5">保存后自动持久化至 PostgreSQL，并可一键导出标准接入规范文档</p>
          </div>
          <button type="button" class="bz-btn-ghost w-7 h-7 text-slate-400 hover:text-slate-700" @click="connModalOpen = false">✕</button>
        </div>

        <div class="space-y-3 overflow-y-auto flex-1 pr-1 text-[12.5px]">
          <!-- System Icon Upload Field -->
          <div class="rounded-[10px] border border-slate-200 bg-slate-50/70 p-3 flex flex-wrap items-center justify-between gap-3">
            <div class="flex items-center gap-3 min-w-0">
              <div class="w-12 h-12 rounded-[10px] border border-slate-200 bg-white overflow-hidden shrink-0 flex items-center justify-center">
                <img
                  v-if="connForm.iconUrl || defaultIconForCode(connForm.connectorCode)"
                  :src="connForm.iconUrl || defaultIconForCode(connForm.connectorCode)"
                  alt="系统图标预览"
                  class="w-full h-full object-cover"
                />
                <span v-else class="text-[16px] font-semibold text-blue-700">
                  {{ (connForm.connectorName || connForm.connectorCode || '系').slice(0, 1) }}
                </span>
              </div>
              <div class="min-w-0">
                <div class="font-medium text-slate-800 text-[12.5px]">外部系统图标</div>
                <p class="text-[11px] text-slate-500 mt-0.5">
                  支持 PNG / JPG / SVG / WebP（自动缩放至 128×128），保存后显示在对接卡片上
                </p>
              </div>
            </div>
            <div class="flex items-center gap-1.5 shrink-0">
              <label class="bz-btn-secondary h-7 px-3 text-[11.5px] cursor-pointer">
                上传图标
                <input
                  type="file"
                  accept="image/png,image/jpeg,image/svg+xml,image/webp"
                  class="hidden"
                  @change="onModalIconUpload"
                />
              </label>
              <button
                v-if="connForm.iconUrl"
                type="button"
                class="bz-btn-ghost h-7 px-2.5 text-[11.5px] text-slate-500"
                @click="connForm.iconUrl = ''"
              >
                清除
              </button>
            </div>
          </div>

          <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <label class="space-y-1">
              <span class="font-medium text-slate-700">连接器编码（connectorCode）</span>
              <input v-model="connForm.connectorCode" :disabled="editingExistingConn" placeholder="如 CONN_ERP_ASSET" class="bz-input w-full px-3 py-1.5 font-mono" />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">外部系统名称</span>
              <input v-model="connForm.connectorName" placeholder="如 集团财务与资产 ERP" class="bz-input w-full px-3 py-1.5" />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">接入协议</span>
              <select v-model="connForm.protocol" class="bz-input w-full px-3 py-1.5">
                <option value="REST_API">REST_API（标准 HTTP/JSON）</option>
                <option value="DB_READONLY_VIEW">DB_READONLY_VIEW（只读数据库视图）</option>
                <option value="WEBHOOK_PUSH">WEBHOOK_PUSH（事件推送+回写）</option>
              </select>
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">通道能力</span>
              <select v-model="connForm.accessMode" class="bz-input w-full px-3 py-1.5">
                <option value="BIDIRECTIONAL">BIDIRECTIONAL（双向：查数 + 幂等写回）</option>
                <option value="READ_ONLY">READ_ONLY（仅只读抽取，绝不写回）</option>
              </select>
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">认证方式</span>
              <select v-model="connForm.authType" class="bz-input w-full px-3 py-1.5">
                <option value="BEARER_TOKEN">BEARER_TOKEN（企业统一 Token）</option>
                <option value="APP_KEY_SECRET">APP_KEY_SECRET（HMAC 签名）</option>
                <option value="BASIC_AUTH">BASIC_AUTH</option>
                <option value="DB_VIEW">DB_VIEW（只读视图账号）</option>
              </select>
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">映射至白泽元本体</span>
              <select v-model="connForm.boundObjectType" class="bz-input w-full px-3 py-1.5">
                <option v-for="t in dbTypes" :key="t.typeCode" :value="t.typeCode">{{ t.typeCode }}（{{ t.typeName }}）</option>
              </select>
            </label>
          </div>

          <label class="space-y-1 block">
            <span class="font-medium text-slate-700">目标系统 Base URL / JDBC 连接地址</span>
            <input v-model="connForm.baseUrl" placeholder="https://erp.corp-group.internal/api/v1" class="bz-input w-full px-3 py-1.5 font-mono text-[12px]" />
          </label>

          <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <label class="space-y-1">
              <span class="font-medium text-slate-700">查询接口端点 / 视图 SQL</span>
              <input v-model="connForm.queryEndpoint" placeholder="GET /assets?depotId={depotId}" class="bz-input w-full px-3 py-1.5 font-mono text-[12px]" />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">幂等写回端点（只读模式留空）</span>
              <input v-model="connForm.writeEndpoint" placeholder="POST /workorders/submit" class="bz-input w-full px-3 py-1.5 font-mono text-[12px]" />
            </label>
          </div>

          <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <label class="space-y-1">
              <span class="font-medium text-slate-700">强制脱敏字段（逗号分隔）</span>
              <input v-model="connForm.maskedFieldsText" placeholder="idCardNo, mobilePhone, salary" class="bz-input w-full px-3 py-1.5 font-mono text-[12px]" />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">对接说明</span>
              <input v-model="connForm.description" placeholder="简述该外部系统对接用途" class="bz-input w-full px-3 py-1.5" />
            </label>
          </div>

          <JsonCodeViewerEditor
            v-model="connForm.fieldMappingsText"
            label="字段映射规则（外部字段 ↔ 白泽元本体字段）"
            body-height-class="h-[220px] min-h-[220px]"
          />
        </div>

        <div class="flex items-center justify-between pt-3 border-t border-slate-200 shrink-0">
          <button
            v-if="editingExistingConn"
            type="button"
            class="bz-btn-danger h-8 px-3 text-[12px]"
            @click="deleteCurrentConnector"
          >
            删除此接口
          </button>
          <span v-else></span>
          <div class="flex items-center gap-2">
            <button type="button" class="bz-btn-secondary h-8 px-4 text-[12px]" @click="connModalOpen = false">
              取消
            </button>
            <button type="button" class="bz-btn-primary h-8 px-4 text-[12px]" @click="submitConnector">
              保存接口配置
            </button>
          </div>
        </div>
      </div>
    </div>

    <!-- =========================================================
         Modal 2: Generated Integration Specification Doc
         ========================================================= -->
    <div
      v-if="docModalOpen && activeDoc"
      class="fixed inset-0 z-50 flex items-center justify-center modal-scrim p-4"
      @click.self="docModalOpen = false"
    >
      <div class="w-full max-w-4xl glass-modal p-5 space-y-4 max-h-[92vh] flex flex-col animate-in">
        <div class="flex flex-wrap items-center justify-between gap-2 border-b border-slate-200 pb-3 shrink-0">
          <div>
            <div class="flex items-center gap-2">
              <span class="bz-tag bz-tag-accent font-semibold">标准接入规范</span>
              <h3 class="text-[15px] font-semibold text-slate-900">{{ activeDoc.connectorName }} · 对接接口文档</h3>
            </div>
            <p class="text-[11.5px] text-slate-500 mt-0.5">
              可直接交付 OA / ERP / SCADA 研发或厂商按此契约对接，白泽平台不侵入原系统数据库
            </p>
          </div>
          <div class="flex items-center gap-2">
            <button type="button" class="bz-btn-secondary h-8 px-3 text-[12px]" @click="copyDocMarkdown">
              复制 Markdown
            </button>
            <button type="button" class="bz-btn-primary h-8 px-3.5 text-[12px]" @click="downloadDocMarkdown">
              下载 .md 文档
            </button>
            <button type="button" class="bz-btn-ghost w-7 h-7 text-slate-400 hover:text-slate-700" @click="docModalOpen = false">✕</button>
          </div>
        </div>

        <pre class="flex-1 overflow-auto rounded-[10px] bg-slate-950 text-slate-100 p-4 text-[12px] font-mono leading-relaxed whitespace-pre-wrap border border-slate-800">{{ activeDoc.markdown }}</pre>
      </div>
    </div>

    <!-- =========================================================
         Modal 3: Create / Edit ObjectType + Live Form Preview
         ========================================================= -->
    <div
      v-if="typeModalOpen"
      class="fixed inset-0 z-50 flex items-center justify-center modal-scrim p-4"
      @click.self="typeModalOpen = false"
    >
      <div class="w-full max-w-6xl glass-modal p-5 space-y-4 max-h-[92vh] flex flex-col animate-in">
        <div class="flex items-start justify-between border-b border-slate-200 pb-3 shrink-0">
          <div>
            <h3 class="text-[15px] font-semibold text-slate-900">
              {{ editingExistingType ? `编辑元本体：${typeForm.typeCode}` : '新建白泽图元本体对象' }}
            </h3>
            <p class="text-[11.5px] text-slate-500 mt-0.5">配置元模型字段与角色视图投影，实时查看工作台对话表单效果</p>
          </div>
          <button type="button" class="bz-btn-ghost w-7 h-7 text-slate-400 hover:text-slate-700" @click="typeModalOpen = false">✕</button>
        </div>

        <div class="grid grid-cols-1 lg:grid-cols-12 gap-4 overflow-y-auto flex-1 pr-0.5">
          <div class="lg:col-span-6 space-y-3">
            <div class="grid grid-cols-1 sm:grid-cols-2 gap-3 text-[12px]">
              <label class="space-y-1">
                <span class="font-medium text-slate-700">元对象编码（typeCode）</span>
                <input
                  v-model="typeForm.typeCode"
                  :disabled="editingExistingType"
                  placeholder="例如 WaterPump / Equipment"
                  class="bz-input w-full px-3 py-1.5 font-mono"
                />
              </label>
              <label class="space-y-1">
                <span class="font-medium text-slate-700">元对象名称（typeName）</span>
                <input
                  v-model="typeForm.typeName"
                  placeholder="例如 加压泵站机组"
                  class="bz-input w-full px-3 py-1.5"
                />
              </label>
              <label class="space-y-1">
                <span class="font-medium text-slate-700">所属行业域</span>
                <select v-model="typeForm.industryDomain" class="bz-input w-full px-3 py-1.5">
                  <option value="GENERAL">GENERAL（全集团通用）</option>
                  <option value="TRANSIT">TRANSIT（公交运营）</option>
                  <option value="WATER">WATER（水务泵站）</option>
                  <option value="PARK">PARK（园区维保）</option>
                </select>
              </label>
              <label class="space-y-1">
                <span class="font-medium text-slate-700">数据接入模式</span>
                <select v-model="typeForm.adapterMode" class="bz-input w-full px-3 py-1.5">
                  <option value="HOSTED_LEDGER">模式二：未建设系统 · 纯建模轻托管</option>
                  <option value="HTTP_REST">模式一：外部已有系统接口 (REST API)</option>
                  <option value="MOCK_LEGACY">模式一：外部已有系统接口 (模拟联调)</option>
                </select>
              </label>
            </div>

            <!-- AI Semantic Routing Metadata Section -->
            <div class="rounded-[10px] border border-slate-200 bg-slate-50/70 p-3 space-y-2.5 text-[12px]">
              <div class="flex items-center justify-between gap-2">
                <span class="font-semibold text-slate-800">大模型语义路由配置</span>
                <span class="text-[11px] text-slate-500">用于对话框自然语言精准命中本本体</span>
              </div>
              <label class="space-y-1 block">
                <span class="font-medium text-slate-700">业务场景与问法描述（sceneDescription）</span>
                <textarea
                  v-model="typeForm.sceneDescription"
                  rows="2"
                  placeholder="例如：用于查询公交故障停运、水务泵站掉压告警与维修派工进度。当员工提到车坏了、报修、告警时命中。"
                  class="bz-input w-full px-3 py-1.5 leading-relaxed resize-none"
                ></textarea>
              </label>
              <label class="space-y-1 block">
                <span class="font-medium text-slate-700">一线口语别名 / 同义词（aliases，逗号分隔）</span>
                <input
                  v-model="typeForm.aliasesText"
                  placeholder="例如：异常事件, 故障单, 报修, 停运, 告警, 趴窝"
                  class="bz-input w-full px-3 py-1.5"
                />
              </label>
              <div v-if="parsedTypeAliases.length > 0" class="flex flex-wrap gap-1 pt-0.5">
                <span v-for="al in parsedTypeAliases" :key="al" class="bz-tag text-[10.5px]">{{ al }}</span>
              </div>
            </div>

            <div class="space-y-1.5">
              <div class="flex items-center justify-between">
                <span class="text-[11.5px] text-slate-500">
                  建议每个字段包含 <code class="font-mono text-slate-700">type / searchable / unit / enumValues</code>
                </span>
                <button
                  type="button"
                  class="bz-btn-ghost h-6 px-2 text-[11px] text-blue-700 hover:bg-blue-50"
                  @click="enrichFieldSchemaTypes"
                >
                  一键补齐标准字段类型
                </button>
              </div>
              <JsonCodeViewerEditor
                v-model="typeForm.fieldSchemaText"
                label="字段元定义（fieldSchema JSON 数组）"
                body-height-class="h-[200px] min-h-[200px]"
              />
            </div>

            <JsonCodeViewerEditor
              v-model="typeForm.roleViewConfigText"
              label="三层角色视图投影（roleViewConfig JSON 对象）"
              accent="amber"
              body-height-class="h-[190px] min-h-[190px]"
            />
          </div>

          <div class="lg:col-span-6 flex flex-col min-h-[360px]">
            <DialogFormPreview
              class="flex-1"
              mode="ontology"
              :ontology-data="modalLiveOntologyPreview.data"
              :parse-error="modalLiveOntologyPreview.error"
            />
          </div>
        </div>

        <div class="flex justify-end gap-2 pt-3 border-t border-slate-200 shrink-0">
          <button type="button" class="bz-btn-secondary h-8 px-4 text-[12px]" @click="typeModalOpen = false">
            取消
          </button>
          <button type="button" class="bz-btn-primary h-8 px-4 text-[12px]" @click="submitObjectType">
            保存至 PostgreSQL
          </button>
        </div>
      </div>
    </div>

    <!-- =========================================================
         Modal 4: Create / Edit Explicit Link Type (onto_link_type)
         ========================================================= -->
    <div
      v-if="linkModalOpen"
      class="fixed inset-0 z-50 flex items-center justify-center modal-scrim p-4"
      @click.self="linkModalOpen = false"
    >
      <div class="w-full max-w-2xl glass-modal p-5 space-y-4 max-h-[92vh] flex flex-col animate-in">
        <div class="flex items-start justify-between border-b border-slate-200 pb-3 shrink-0">
          <div>
            <h3 class="text-[15px] font-semibold text-slate-900">
              {{ editingExistingLink ? `编辑本体关系：${linkForm.linkCode}` : '新建显式本体关系 (Link Type)' }}
            </h3>
            <p class="text-[11.5px] text-slate-500 mt-0.5">声明源对象到目标对象的关联规则，驱动白泽图展开与智能体多跳查询</p>
          </div>
          <button type="button" class="bz-btn-ghost w-7 h-7 text-slate-400 hover:text-slate-700" @click="linkModalOpen = false">✕</button>
        </div>

        <div class="space-y-3 overflow-y-auto flex-1 pr-0.5 text-[12.5px]">
          <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <label class="space-y-1">
              <span class="font-medium text-slate-700">关系编码（linkCode）</span>
              <input
                v-model="linkForm.linkCode"
                :disabled="editingExistingLink"
                placeholder="例如 LINK_INCIDENT_ASSET"
                class="bz-input w-full px-3 py-1.5 font-mono"
              />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">关系名称（linkName）</span>
              <input
                v-model="linkForm.linkName"
                placeholder="例如 故障事件关联核心资产"
                class="bz-input w-full px-3 py-1.5"
              />
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">源元本体（sourceObjectType）</span>
              <select v-model="linkForm.sourceObjectType" class="bz-input w-full px-3 py-1.5">
                <option v-for="t in dbTypes" :key="t.typeCode" :value="t.typeCode">{{ t.typeCode }}（{{ t.typeName }}）</option>
              </select>
            </label>
            <label class="space-y-1">
              <span class="font-medium text-slate-700">目标元本体（targetObjectType）</span>
              <select v-model="linkForm.targetObjectType" class="bz-input w-full px-3 py-1.5">
                <option v-for="t in dbTypes" :key="t.typeCode" :value="t.typeCode">{{ t.typeCode }}（{{ t.typeName }}）</option>
              </select>
            </label>
            <label class="space-y-1 sm:col-span-2">
              <span class="font-medium text-slate-700">关系基数（cardinality）</span>
              <select v-model="linkForm.cardinality" class="bz-input w-full px-3 py-1.5 font-mono">
                <option value="MANY_TO_ONE">MANY_TO_ONE（多对一）</option>
                <option value="ONE_TO_MANY">ONE_TO_MANY（一对多）</option>
                <option value="ONE_TO_ONE">ONE_TO_ONE（一对一）</option>
                <option value="MANY_TO_MANY">MANY_TO_MANY（多对多）</option>
              </select>
            </label>
          </div>

          <label class="space-y-1 block">
            <span class="font-medium text-slate-700">AI 关系语义说明（semanticDesc）</span>
            <textarea
              v-model="linkForm.semanticDesc"
              rows="2"
              placeholder="简述该关系在业务上的含义，帮助大模型判断何时沿此关系做跨对象查询"
              class="bz-input w-full px-3 py-1.5 leading-relaxed resize-none"
            ></textarea>
          </label>

          <JsonCodeViewerEditor
            v-model="linkForm.joinRuleText"
            label="关联规则（joinRule JSON 对象）"
            body-height-class="h-[180px] min-h-[180px]"
          />
        </div>

        <div class="flex items-center justify-between pt-3 border-t border-slate-200 shrink-0">
          <button
            v-if="editingExistingLink"
            type="button"
            class="bz-btn-danger h-8 px-3 text-[12px]"
            @click="deleteLink(linkForm.linkCode, true)"
          >
            删除关系
          </button>
          <span v-else></span>
          <div class="flex items-center gap-2">
            <button type="button" class="bz-btn-secondary h-8 px-4 text-[12px]" @click="linkModalOpen = false">
              取消
            </button>
            <button type="button" class="bz-btn-primary h-8 px-4 text-[12px]" @click="submitLinkType">
              保存至 PostgreSQL
            </button>
          </div>
        </div>
      </div>
    </div>

    <!-- =========================================================
         Modal 5: AI Agent Semantic Catalog Preview & NL Route Tester
         ========================================================= -->
    <div
      v-if="catalogModalOpen"
      class="fixed inset-0 z-50 flex items-center justify-center modal-scrim p-4"
      @click.self="catalogModalOpen = false"
    >
      <div class="w-full max-w-5xl glass-modal p-5 space-y-4 max-h-[92vh] flex flex-col animate-in">
        <div class="flex flex-wrap items-start justify-between gap-2 border-b border-slate-200 pb-3 shrink-0">
          <div>
            <div class="flex items-center gap-2">
              <h3 class="text-[15px] font-semibold text-slate-900">大模型语义路由目录预览（Agent Catalog）</h3>
              <span v-if="agentCatalog?.summary" class="bz-tag font-mono text-[10.5px]">
                {{ agentCatalog.summary.routingMode }}
              </span>
            </div>
            <p class="text-[11.5px] text-slate-500 mt-0.5">
              实时展示后端按当前角色四维权限裁剪后喂给大模型的本体地图，并可模拟自然语言命中试算
            </p>
          </div>
          <div class="flex items-center gap-2">
            <div class="bz-segmented text-[11.5px]">
              <button type="button" class="bz-seg-btn px-2.5 py-1" :class="{ active: catalogViewMode === 'tester' }" @click="catalogViewMode = 'tester'">
                命中试算
              </button>
              <button type="button" class="bz-seg-btn px-2.5 py-1" :class="{ active: catalogViewMode === 'json' }" @click="catalogViewMode = 'json'">
                原始 Catalog JSON
              </button>
            </div>
            <button type="button" class="bz-btn-ghost w-7 h-7 text-slate-400 hover:text-slate-700" @click="catalogModalOpen = false">✕</button>
          </div>
        </div>

        <!-- Catalog KPI Summary Strip -->
        <div v-if="agentCatalog?.summary" class="grid grid-cols-2 sm:grid-cols-5 gap-2.5 shrink-0">
          <div class="rounded-[10px] border border-slate-200 bg-slate-50/70 px-3 py-2">
            <div class="text-[11px] text-slate-500">元本体 / AI就绪</div>
            <div class="text-[15px] font-semibold text-slate-900 tabular mt-0.5">
              {{ agentCatalog.summary.semanticReadyCount }} / {{ agentCatalog.summary.objectTypeCount }}
            </div>
          </div>
          <div class="rounded-[10px] border border-slate-200 bg-slate-50/70 px-3 py-2">
            <div class="text-[11px] text-slate-500">显式关系 (Link)</div>
            <div class="text-[15px] font-semibold text-slate-900 tabular mt-0.5">{{ agentCatalog.summary.linkTypeCount }}</div>
          </div>
          <div class="rounded-[10px] border border-slate-200 bg-slate-50/70 px-3 py-2">
            <div class="text-[11px] text-slate-500">授权动作 (Action)</div>
            <div class="text-[15px] font-semibold text-slate-900 tabular mt-0.5">{{ agentCatalog.summary.authorizedActionCount }}</div>
          </div>
          <div class="rounded-[10px] border border-slate-200 bg-slate-50/70 px-3 py-2">
            <div class="text-[11px] text-slate-500">授权知识库</div>
            <div class="text-[15px] font-semibold text-slate-900 tabular mt-0.5">{{ agentCatalog.summary.authorizedKbCount }}</div>
          </div>
          <div class="rounded-[10px] border border-slate-200 bg-slate-50/70 px-3 py-2">
            <div class="text-[11px] text-slate-500">预估路由 Token</div>
            <div class="text-[15px] font-semibold text-blue-700 tabular mt-0.5">~{{ agentCatalog.summary.estimatedPromptTokens }}</div>
          </div>
        </div>

        <!-- View Mode 1: Natural Language Match Tester -->
        <div v-if="catalogViewMode === 'tester'" class="space-y-3 overflow-y-auto flex-1 pr-0.5">
          <div class="rounded-[10px] border border-slate-200 bg-white p-3.5 space-y-2.5">
            <div class="text-[12px] font-semibold text-slate-800">输入一线自然语言，验证当前本体语义配置能否命中</div>
            <input
              v-model="catalogTestQuery"
              type="text"
              placeholder="例如：88210 高压告警停运了，帮我查城西站备用车电量并派单"
              class="bz-input w-full px-3 py-2 text-[12.5px]"
            />
            <div class="flex flex-wrap items-center gap-1.5 text-[11px]">
              <span class="text-slate-400">示例问句：</span>
              <button
                v-for="sample in catalogTestSamples"
                :key="sample"
                type="button"
                class="bz-tag hover:border-blue-300 hover:text-blue-700 cursor-pointer transition"
                @click="catalogTestQuery = sample"
              >
                {{ sample }}
              </button>
            </div>
          </div>

          <div class="grid grid-cols-1 md:grid-cols-3 gap-3">
            <!-- Matched ObjectTypes -->
            <div class="bz-card p-3 space-y-2">
              <div class="flex items-center justify-between">
                <span class="text-[12px] font-semibold text-slate-900">命中元本体</span>
                <span class="bz-tag tabular">{{ catalogMatchResult.objectTypes.length }}</span>
              </div>
              <div v-if="catalogMatchResult.objectTypes.length === 0" class="text-[11.5px] text-slate-400 py-4 text-center">
                未命中元本体，建议补充对应口语别名
              </div>
              <div v-for="m in catalogMatchResult.objectTypes" :key="m.typeCode" class="rounded-lg border border-blue-200 bg-blue-50/60 p-2.5 space-y-1">
                <div class="flex items-center justify-between gap-1">
                  <span class="font-semibold text-[12px] text-slate-900">{{ m.typeName }}</span>
                  <span class="font-mono text-[10.5px] text-blue-700">{{ m.typeCode }}</span>
                </div>
                <div class="text-[11px] text-slate-600">命中词：{{ m.matchedTokens.join('、') }}</div>
              </div>
            </div>

            <!-- Related LinkTypes -->
            <div class="bz-card p-3 space-y-2">
              <div class="flex items-center justify-between">
                <span class="text-[12px] font-semibold text-slate-900">可展开关联路径 (Link)</span>
                <span class="bz-tag tabular">{{ catalogMatchResult.linkTypes.length }}</span>
              </div>
              <div v-if="catalogMatchResult.linkTypes.length === 0" class="text-[11.5px] text-slate-400 py-4 text-center">
                暂无关联多跳路径
              </div>
              <div v-for="l in catalogMatchResult.linkTypes" :key="l.linkCode" class="rounded-lg border border-slate-200 bg-slate-50/70 p-2.5 space-y-1">
                <div class="font-semibold text-[12px] text-slate-900">{{ l.linkName }}</div>
                <div class="font-mono text-[10.5px] text-slate-600">{{ l.sourceObjectType }} → {{ l.targetObjectType }}</div>
                <div class="text-[11px] text-slate-500 line-clamp-2">{{ l.semanticDesc }}</div>
              </div>
            </div>

            <!-- Matched Actions & KBs -->
            <div class="bz-card p-3 space-y-2">
              <div class="flex items-center justify-between">
                <span class="text-[12px] font-semibold text-slate-900">命中动作 / 知识库</span>
                <span class="bz-tag tabular">{{ catalogMatchResult.actions.length + catalogMatchResult.kbs.length }}</span>
              </div>
              <div v-if="catalogMatchResult.actions.length === 0 && catalogMatchResult.kbs.length === 0" class="text-[11.5px] text-slate-400 py-4 text-center">
                未命中特定动作或知识库
              </div>
              <div v-for="a in catalogMatchResult.actions" :key="a.actionCode" class="rounded-lg border border-emerald-200 bg-emerald-50/60 p-2.5 space-y-1">
                <div class="font-semibold text-[12px] text-slate-900">{{ a.actionName }}</div>
                <div class="font-mono text-[10.5px] text-emerald-700">{{ a.actionCode }}</div>
                <div class="text-[11px] text-slate-600">触发词：{{ a.matchedTokens.join('、') }}</div>
              </div>
              <div v-for="k in catalogMatchResult.kbs" :key="k.kbId" class="rounded-lg border border-slate-200 bg-slate-50/70 p-2.5 space-y-0.5">
                <div class="font-semibold text-[12px] text-slate-900">{{ k.kbName }}</div>
                <div class="text-[10.5px] font-mono text-slate-500">{{ k.kbId }} · {{ k.docType }}</div>
              </div>
            </div>
          </div>
        </div>

        <!-- View Mode 2: Raw Catalog JSON -->
        <pre v-else class="flex-1 overflow-auto rounded-[10px] bg-slate-950 text-slate-100 p-4 text-[12px] font-mono leading-relaxed whitespace-pre-wrap border border-slate-800">{{ JSON.stringify(agentCatalog || {}, null, 2) }}</pre>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, watch } from 'vue'
import { useRouter } from 'vue-router'
import http, { extractIntercept, type ApiResponse } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import DialogFormPreview, {
  type ActionPreviewInput,
  type OntologyPreviewInput,
  type SimulationPreviewInput
} from '@/components/DialogFormPreview.vue'
import JsonCodeViewerEditor from '@/components/JsonCodeViewerEditor.vue'

interface OntoFieldSchema {
  key: string
  label: string
  type?: string
  searchable?: boolean
  unit?: string
  enumValues?: { value: string; label: string }[]
}

interface OntoType {
  typeCode: string
  typeName: string
  industryDomain: string
  adapterMode: string
  sceneDescription?: string
  aliases?: string[]
  instanceCount?: number
  fieldSchema: OntoFieldSchema[]
  roleViewConfig: Record<string, { visibleFields?: string[]; actions?: string[] }>
}

interface OntoLinkType {
  linkCode: string
  linkName: string
  sourceObjectType: string
  sourceTypeName?: string
  targetObjectType: string
  targetTypeName?: string
  cardinality: string
  joinRule: Record<string, unknown>
  semanticDesc?: string
  status?: string
}

interface AgentCatalogPayload {
  generatedAt: string
  viewerRole: string
  viewerDepotScope: string[]
  objectTypes: {
    typeCode: string
    typeName: string
    industryDomain: string
    sceneDescription: string
    aliases: string[]
    semanticReady: boolean
    typedSchemaReady: boolean
  }[]
  linkTypes: OntoLinkType[]
  actions: {
    actionCode: string
    actionName: string
    targetObjectType: string
    sceneDescription: string
    triggerIntents: string[]
    boundRuleCodes: string[]
  }[]
  knowledgeBases: {
    kbId: string
    kbName: string
    docType: string
    sceneDescription: string
  }[]
  summary: {
    objectTypeCount: number
    semanticReadyCount: number
    linkTypeCount: number
    authorizedActionCount: number
    authorizedKbCount: number
    estimatedPromptTokens: number
    routingMode: string
  }
}

interface ExternalConnector {
  connectorCode: string
  connectorName: string
  systemCategory: string
  protocol: string
  accessMode: string
  baseUrl: string
  queryEndpoint: string
  writeEndpoint?: string | null
  authType: string
  boundObjectType: string
  fieldMappings: { externalField: string; ontoField: string; label: string; transform?: string }[]
  maskedFields: string[]
  timeoutMs: number
  status: string
  description?: string
  iconUrl?: string | null
}

interface HostedModel {
  typeCode: string
  typeName: string
  industryDomain: string
  adapterMode: string
  hostedCount: number
  fieldSchema: { key: string; label: string }[]
}

interface ActionSchemaItem extends ActionPreviewInput {
  actionCode: string
  actionName: string
  targetObjectType: string
  adapterMode: string
  sceneDescription?: string
  triggerIntents?: string[]
  formSchema: { fields?: { name?: string; key?: string; label?: string; required?: boolean }[] }
  boundRuleCodes: string[]
  processRuleConfig: Record<string, unknown>
  sodForbiddenRoles: string[]
}

interface SimStrategyItem extends SimulationPreviewInput {
  simCode: string
  simName: string
  industryDomain: string
  triggerObjectType: string
  version: number
}

const auth = useAuthStore()
const router = useRouter()
const tab = ref<'connectors' | 'ontology' | 'links' | 'schema'>('connectors')
const accessSubMode = ref<'external' | 'hosted'>('external')
const studioLayout = ref<'split' | 'json' | 'preview'>('split')
const permissionDenied = ref(false)

const externalConnectors = ref<ExternalConnector[]>([])
const hostedModels = ref<HostedModel[]>([])
const hostedInstanceCount = ref(0)
const probeMap = reactive<Record<string, { latencyMs: number; checkedAt: string }>>({})

const dbTypes = ref<OntoType[]>([])
const linkTypes = ref<OntoLinkType[]>([])
const previewTypeCode = ref('')
const actionSchemas = ref<ActionSchemaItem[]>([])
const simStrategies = ref<SimStrategyItem[]>([])

const semanticReadyCount = computed(() => dbTypes.value.filter((t) => isTypeSemanticReady(t)).length)

function isTypeSemanticReady(t: OntoType): boolean {
  return Boolean((t.sceneDescription || '').trim() && Array.isArray(t.aliases) && t.aliases.length > 0)
}

function summarizeJoinRule(rule: Record<string, unknown> | undefined): string {
  if (!rule || typeof rule !== 'object') return '{}'
  const src = rule.sourceField ? String(rule.sourceField) : ''
  const tgt = rule.targetField ? String(rule.targetField) : ''
  const scope = rule.scope ? String(rule.scope) : ''
  const filter = rule.targetFilter ? String(rule.targetFilter) : ''
  const parts: string[] = []
  if (src && tgt) parts.push(`${src} = ${tgt}`)
  if (scope) parts.push(scope)
  if (filter) parts.push(filter)
  return parts.length > 0 ? parts.join(' · ') : JSON.stringify(rule)
}

const selectedKind = ref<'action' | 'sim'>('action')
const selectedCode = ref('')
const editorJson = ref('')
const savingSchema = ref(false)

const adminRoleCandidate = computed(() => {
  return auth.presetRoles.find((r) => r.allowedMenus?.includes('ontology')) || null
})

async function switchToAdminRole() {
  if (!adminRoleCandidate.value) return
  await auth.switchRole(adminRoleCandidate.value.userCode)
}

// External Connector Config Modal
const connModalOpen = ref(false)
const editingExistingConn = ref(false)
const connForm = reactive({
  connectorCode: '',
  connectorName: '',
  systemCategory: 'ERP',
  protocol: 'REST_API',
  accessMode: 'BIDIRECTIONAL',
  baseUrl: '',
  queryEndpoint: '',
  writeEndpoint: '',
  authType: 'BEARER_TOKEN',
  boundObjectType: 'Incident',
  maskedFieldsText: '',
  description: '',
  iconUrl: '',
  fieldMappingsText: '[]'
})

// Integration Doc Modal
const docModalOpen = ref(false)
const activeDoc = ref<{ connectorCode: string; connectorName: string; fileName: string; markdown: string } | null>(null)

// ObjectType Modal
const typeModalOpen = ref(false)
const editingExistingType = ref(false)
const typeForm = reactive({
  typeCode: '',
  typeName: '',
  industryDomain: 'GENERAL',
  adapterMode: 'HOSTED_LEDGER',
  sceneDescription: '',
  aliasesText: '',
  fieldSchemaText: '[]',
  roleViewConfigText: '{}'
})

const parsedTypeAliases = computed(() =>
  typeForm.aliasesText
    .split(/[,，、;；]/)
    .map((s) => s.trim())
    .filter(Boolean)
)

// Explicit LinkType Modal
const linkModalOpen = ref(false)
const editingExistingLink = ref(false)
const linkForm = reactive({
  linkCode: '',
  linkName: '',
  sourceObjectType: 'Incident',
  targetObjectType: 'Asset',
  cardinality: 'MANY_TO_ONE',
  semanticDesc: '',
  joinRuleText: '{}'
})

// AI Agent Semantic Catalog Modal & NL Match Tester
const catalogModalOpen = ref(false)
const catalogViewMode = ref<'tester' | 'json'>('tester')
const agentCatalog = ref<AgentCatalogPayload | null>(null)
const catalogTestQuery = ref('88210 高压告警停运了，帮我查城西站备用车电量并派单')
const catalogTestSamples = [
  '88210 高压告警停运了，帮我查城西站备用车电量并派单',
  '我下周三到周五想请3天年假，帮我走OA审批',
  '北一泵站2号机组掉压告警，查一下备用机组并切备泵抢修'
]

const catalogMatchResult = computed(() => {
  const q = catalogTestQuery.value.trim().toLowerCase()
  const cat = agentCatalog.value
  if (!q || !cat) {
    return {
      objectTypes: [] as { typeCode: string; typeName: string; matchedTokens: string[] }[],
      linkTypes: [] as OntoLinkType[],
      actions: [] as { actionCode: string; actionName: string; matchedTokens: string[] }[],
      kbs: [] as { kbId: string; kbName: string; docType: string }[]
    }
  }

  const matchedTypes: { typeCode: string; typeName: string; matchedTokens: string[] }[] = []
  const matchedTypeCodes = new Set<string>()
  for (const t of cat.objectTypes || []) {
    const tokens: string[] = []
    if (q.includes(t.typeCode.toLowerCase())) tokens.push(t.typeCode)
    if (q.includes(t.typeName.toLowerCase())) tokens.push(t.typeName)
    for (const al of t.aliases || []) {
      if (al && q.includes(al.toLowerCase())) tokens.push(al)
    }
    if (tokens.length > 0) {
      matchedTypes.push({ typeCode: t.typeCode, typeName: t.typeName, matchedTokens: Array.from(new Set(tokens)) })
      matchedTypeCodes.add(t.typeCode)
    }
  }

  const relatedLinks = (cat.linkTypes || []).filter(
    (l) => matchedTypeCodes.has(l.sourceObjectType) || matchedTypeCodes.has(l.targetObjectType)
  )

  const matchedActions: { actionCode: string; actionName: string; matchedTokens: string[] }[] = []
  for (const a of cat.actions || []) {
    const tokens: string[] = []
    for (const intent of a.triggerIntents || []) {
      if (intent && q.includes(intent.toLowerCase())) tokens.push(intent)
    }
    if (tokens.length > 0) {
      matchedActions.push({ actionCode: a.actionCode, actionName: a.actionName, matchedTokens: Array.from(new Set(tokens)) })
    }
  }

  const matchedKbs = (cat.knowledgeBases || []).filter((k) => {
    const desc = (k.sceneDescription || '').toLowerCase()
    const keywords = desc.replace(/适用场景[:：]/g, '').split(/[、，,\s]+/).filter((w) => w.length >= 2)
    return keywords.some((w) => q.includes(w))
  })

  return {
    objectTypes: matchedTypes,
    linkTypes: relatedLinks,
    actions: matchedActions,
    kbs: matchedKbs
  }
})

const selectedPreviewType = computed<OntologyPreviewInput | null>(() => {
  const found = dbTypes.value.find((t) => t.typeCode === previewTypeCode.value) || dbTypes.value[0]
  return found || null
})

const liveParsedState = computed(() => {
  if (!editorJson.value.trim()) return { data: null as Record<string, unknown> | null, error: null as string | null }
  try {
    return { data: JSON.parse(editorJson.value) as Record<string, unknown>, error: null }
  } catch (e) {
    return { data: null, error: e instanceof Error ? e.message : 'JSON 格式不完整' }
  }
})

const liveJsonError = computed(() => liveParsedState.value.error)

const liveParsedAction = computed<ActionPreviewInput | null>(() => {
  if (selectedKind.value !== 'action') return null
  if (liveParsedState.value.data) return liveParsedState.value.data as ActionPreviewInput
  return actionSchemas.value.find((a) => a.actionCode === selectedCode.value) || null
})

const liveParsedSim = computed<SimulationPreviewInput | null>(() => {
  if (selectedKind.value !== 'sim') return null
  if (liveParsedState.value.data) return liveParsedState.value.data as SimulationPreviewInput
  return simStrategies.value.find((s) => s.simCode === selectedCode.value) || null
})

const linkedActionForSim = computed<ActionPreviewInput | null>(() => {
  if (selectedKind.value !== 'sim') return null
  const plans = liveParsedSim.value?.strategyConfig?.plans || []
  const bindCode = plans.find((p) => p.bindAction)?.bindAction || 'ACTION_DISPATCH_WORKORDER'
  return actionSchemas.value.find((a) => a.actionCode === bindCode) || actionSchemas.value[0] || null
})

const modalLiveOntologyPreview = computed(() => {
  let fieldSchema: { key: string; label: string }[] = []
  let roleViewConfig: Record<string, { visibleFields?: string[]; actions?: string[] }> = {}
  let err: string | null = null
  try {
    fieldSchema = JSON.parse(typeForm.fieldSchemaText || '[]')
  } catch {
    err = 'fieldSchema JSON 尚未闭合'
  }
  try {
    roleViewConfig = JSON.parse(typeForm.roleViewConfigText || '{}')
  } catch {
    err = err ? `${err}；roleViewConfig JSON 尚未闭合` : 'roleViewConfig JSON 尚未闭合'
  }
  return {
    data: {
      typeCode: typeForm.typeCode || 'NewObject',
      typeName: typeForm.typeName || '新建元本体对象',
      industryDomain: typeForm.industryDomain,
      adapterMode: typeForm.adapterMode,
      sceneDescription: typeForm.sceneDescription,
      aliases: parsedTypeAliases.value,
      fieldSchema: Array.isArray(fieldSchema) ? fieldSchema : [],
      roleViewConfig: roleViewConfig && typeof roleViewConfig === 'object' ? roleViewConfig : {}
    } as OntologyPreviewInput,
    error: err
  }
})

async function loadAll() {
  if (!auth.isAuthenticated) return
  if (!auth.hasMenu('ontology')) {
    permissionDenied.value = true
    return
  }
  permissionDenied.value = false
  try {
    const [connRes, typesRes, linksRes, schemaRes, simRes] = await Promise.all([
      http.get<ApiResponse<{
        externalConnectors: ExternalConnector[]
        hostedModels: HostedModel[]
        summary: { hostedInstanceCount: number }
      }>>('/ontology/connectors'),
      http.get<ApiResponse<OntoType[]>>('/ontology/types'),
      http.get<ApiResponse<OntoLinkType[]>>('/ontology/links'),
      http.get<ApiResponse<ActionSchemaItem[]>>('/ontology/schemas'),
      http.get<ApiResponse<SimStrategyItem[]>>('/ontology/simulations')
    ])

    const cData = connRes.data.data
    externalConnectors.value = cData.externalConnectors || []
    hostedModels.value = cData.hostedModels || []
    hostedInstanceCount.value = cData.summary?.hostedInstanceCount || 0

    dbTypes.value = typesRes.data.data || []
    linkTypes.value = linksRes.data.data || []
    if (!previewTypeCode.value && dbTypes.value.length > 0) {
      previewTypeCode.value = dbTypes.value[0].typeCode
    }

    actionSchemas.value = schemaRes.data.data || []
    simStrategies.value = simRes.data.data || []

    if (!selectedCode.value && actionSchemas.value.length > 0) {
      selectSchema('action', actionSchemas.value[0].actionCode)
    }
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) {
      permissionDenied.value = true
      auth.setIntercept(intercept)
    }
  }
}

watch(
  () => auth.currentUser?.userCode,
  (code) => {
    if (code) {
      loadAll()
    }
  },
  { immediate: true }
)

// ---------- Mode 1: External Connectors & Custom Icons ----------

const DEFAULT_CONNECTOR_ICONS: Record<string, string> = {
  CONN_OA_LEAVE: '/connector-icons/oa.svg',
  CONN_HR_ATTENDANCE: '/connector-icons/hr.svg',
  CONN_BUS_DISPATCH: '/connector-icons/bus-dispatch.svg',
  CONN_MAINT_EAM: '/connector-icons/eam.svg',
  CONN_WATER_SCADA: '/connector-icons/scada.svg'
}

function defaultIconForCode(code?: string): string {
  if (!code) return ''
  return DEFAULT_CONNECTOR_ICONS[code] || ''
}

function resolveConnectorIcon(c: ExternalConnector): string {
  if (c.iconUrl && c.iconUrl.trim()) return c.iconUrl.trim()
  return defaultIconForCode(c.connectorCode)
}

function readIconFileAsDataUrl(file: File): Promise<string> {
  return new Promise((resolve, reject) => {
    if (!file.type.startsWith('image/')) {
      reject(new Error('仅支持图片格式（PNG / JPG / SVG / WebP）'))
      return
    }
    if (file.size > 2 * 1024 * 1024) {
      reject(new Error('图标文件不能超过 2MB'))
      return
    }
    const reader = new FileReader()
    reader.onerror = () => reject(new Error('读取图片失败'))
    reader.onload = () => {
      const rawUrl = String(reader.result || '')
      if (file.type === 'image/svg+xml') {
        resolve(rawUrl)
        return
      }
      const img = new Image()
      img.onerror = () => resolve(rawUrl)
      img.onload = () => {
        const size = 128
        const canvas = document.createElement('canvas')
        canvas.width = size
        canvas.height = size
        const ctx = canvas.getContext('2d')
        if (!ctx) {
          resolve(rawUrl)
          return
        }
        const scale = Math.min(size / img.width, size / img.height)
        const drawW = img.width * scale
        const drawH = img.height * scale
        ctx.clearRect(0, 0, size, size)
        ctx.drawImage(img, (size - drawW) / 2, (size - drawH) / 2, drawW, drawH)
        resolve(canvas.toDataURL('image/png'))
      }
      img.src = rawUrl
    }
    reader.readAsDataURL(file)
  })
}

async function onModalIconUpload(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  try {
    connForm.iconUrl = await readIconFileAsDataUrl(file)
    auth.showToast('系统图标已加载，点击「保存接口配置」生效', 'info')
  } catch (err) {
    auth.showToast(err instanceof Error ? err.message : '图标读取失败', 'amber')
  } finally {
    input.value = ''
  }
}

async function onQuickCardIconUpload(c: ExternalConnector, e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  try {
    const dataUrl = await readIconFileAsDataUrl(file)
    await http.put(`/ontology/connectors/${encodeURIComponent(c.connectorCode)}`, {
      ...c,
      iconUrl: dataUrl
    })
    c.iconUrl = dataUrl
    auth.showToast(`已更新「${c.connectorName}」的系统图标`, 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast(err instanceof Error ? err.message : '更新系统图标失败', 'danger')
  } finally {
    input.value = ''
  }
}

function openCreateConnectorModal() {
  editingExistingConn.value = false
  connForm.connectorCode = ''
  connForm.connectorName = ''
  connForm.systemCategory = 'ERP'
  connForm.protocol = 'REST_API'
  connForm.accessMode = 'BIDIRECTIONAL'
  connForm.baseUrl = 'https://erp.corp-group.internal/api/v1'
  connForm.queryEndpoint = 'GET /records?depotId={depotId}'
  connForm.writeEndpoint = 'POST /records/submit'
  connForm.authType = 'BEARER_TOKEN'
  connForm.boundObjectType = 'Incident'
  connForm.maskedFieldsText = 'idCardNo, mobilePhone'
  connForm.description = ''
  connForm.iconUrl = ''
  connForm.fieldMappingsText = JSON.stringify(
    [
      { externalField: 'ext_id', ontoField: 'assetCode', label: '资产编号', transform: 'direct' },
      { externalField: 'dept_code', ontoField: 'depotId', label: '所属场站', transform: 'abac_key' }
    ],
    null,
    2
  )
  connModalOpen.value = true
}

function openEditConnectorModal(c: ExternalConnector) {
  editingExistingConn.value = true
  connForm.connectorCode = c.connectorCode
  connForm.connectorName = c.connectorName
  connForm.systemCategory = c.systemCategory || 'ERP'
  connForm.protocol = c.protocol
  connForm.accessMode = c.accessMode
  connForm.baseUrl = c.baseUrl
  connForm.queryEndpoint = c.queryEndpoint
  connForm.writeEndpoint = c.writeEndpoint || ''
  connForm.authType = c.authType
  connForm.boundObjectType = c.boundObjectType
  connForm.maskedFieldsText = (c.maskedFields || []).join(', ')
  connForm.description = c.description || ''
  connForm.iconUrl = c.iconUrl || ''
  connForm.fieldMappingsText = JSON.stringify(c.fieldMappings || [], null, 2)
  connModalOpen.value = true
}

async function submitConnector() {
  if (!connForm.connectorCode.trim() || !connForm.connectorName.trim() || !connForm.baseUrl.trim()) {
    auth.showToast('请填写连接器编码、外部系统名称与 Base URL', 'amber')
    return
  }
  let fieldMappings: unknown
  try {
    fieldMappings = JSON.parse(connForm.fieldMappingsText || '[]')
  } catch {
    auth.showToast('字段映射规则不是合法 JSON 数组', 'danger')
    return
  }
  const maskedFields = connForm.maskedFieldsText
    .split(/[,，]/)
    .map((s) => s.trim())
    .filter(Boolean)

  try {
    const payload = {
      connectorCode: connForm.connectorCode.trim(),
      connectorName: connForm.connectorName.trim(),
      systemCategory: connForm.systemCategory,
      protocol: connForm.protocol,
      accessMode: connForm.accessMode,
      baseUrl: connForm.baseUrl.trim(),
      queryEndpoint: connForm.queryEndpoint.trim(),
      writeEndpoint: connForm.accessMode === 'BIDIRECTIONAL' ? connForm.writeEndpoint.trim() : null,
      authType: connForm.authType,
      boundObjectType: connForm.boundObjectType,
      maskedFields,
      description: connForm.description.trim(),
      iconUrl: connForm.iconUrl.trim() || null,
      fieldMappings
    }
    if (editingExistingConn.value) {
      await http.put(`/ontology/connectors/${encodeURIComponent(payload.connectorCode)}`, payload)
    } else {
      await http.post('/ontology/connectors', payload)
    }
    connModalOpen.value = false
    await loadAll()
    auth.showToast(`外部系统接口 [${payload.connectorName}] 已保存至 PostgreSQL！`, 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast('保存外部系统接口失败', 'danger')
  }
}

async function deleteCurrentConnector() {
  if (!connForm.connectorCode) return
  try {
    await http.delete(`/ontology/connectors/${encodeURIComponent(connForm.connectorCode)}`)
    connModalOpen.value = false
    await loadAll()
    auth.showToast(`已删除连接器 [${connForm.connectorCode}]`, 'info')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
  }
}

async function probeConnector(connectorCode: string) {
  try {
    const res = await http.post<ApiResponse<{ latencyMs: number; checkedAt: string; message: string }>>(
      '/ontology/connectors/probe',
      { connectorCode }
    )
    probeMap[connectorCode] = {
      latencyMs: res.data.data.latencyMs,
      checkedAt: res.data.data.checkedAt
    }
    auth.showToast(`${connectorCode} 探针通过（延迟 ${res.data.data.latencyMs}ms）`, 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
  }
}

async function openIntegrationDoc(connectorCode: string) {
  try {
    const res = await http.get<ApiResponse<{ connectorCode: string; connectorName: string; fileName: string; markdown: string }>>(
      `/ontology/connectors/${encodeURIComponent(connectorCode)}/doc`
    )
    activeDoc.value = res.data.data
    docModalOpen.value = true
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast('生成接口接入文档失败', 'danger')
  }
}

async function copyDocMarkdown() {
  if (!activeDoc.value) return
  try {
    await navigator.clipboard.writeText(activeDoc.value.markdown)
    auth.showToast('已复制标准接口接入文档（Markdown）到剪贴板！', 'success')
  } catch {
    auth.showToast('复制失败，请手动选中复制或直接下载 .md 文件', 'amber')
  }
}

function downloadDocMarkdown() {
  if (!activeDoc.value) return
  const blob = new Blob([activeDoc.value.markdown], { type: 'text/markdown;charset=utf-8' })
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = activeDoc.value.fileName || `${activeDoc.value.connectorCode}.md`
  a.click()
  URL.revokeObjectURL(url)
  auth.showToast(`已下载《${activeDoc.value.fileName}》！`, 'success')
}

// ---------- Mode 2: Hosted Pure Modeling ----------

function openCreateHostedModelModal() {
  openCreateTypeModal()
  typeForm.adapterMode = 'HOSTED_LEDGER'
}

function openEditHostedModel(typeCode: string) {
  const found = dbTypes.value.find((t) => t.typeCode === typeCode)
  if (found) openEditTypeModal(found)
}

function jumpToPreviewModel(typeCode: string) {
  previewTypeCode.value = typeCode
  tab.value = 'ontology'
}

async function downloadExcelTemplate(typeCode: string) {
  try {
    const res = await http.get(`/ontology/hosted/${encodeURIComponent(typeCode)}/excel-template`, {
      responseType: 'blob'
    })
    const url = URL.createObjectURL(new Blob([res.data]))
    const a = document.createElement('a')
    a.href = url
    a.download = `白泽轻托管标准采集模板-${typeCode}.xlsx`
    a.click()
    URL.revokeObjectURL(url)
    auth.showToast(`已动态生成并下载 [${typeCode}] 标准 Excel 采集模板 (.xlsx)！`, 'success')
  } catch {
    auth.showToast('下载标准 Excel 模板失败，请确认后端已重启加载最新接口', 'danger')
  }
}

// ---------- Tab 2 & Tab 3: Ontology Types & Schemas ----------

function openCreateTypeModal() {
  editingExistingType.value = false
  typeForm.typeCode = ''
  typeForm.typeName = ''
  typeForm.industryDomain = 'WATER'
  typeForm.adapterMode = 'HOSTED_LEDGER'
  typeForm.sceneDescription = '用于查询加压泵站机组出口水压、运行状态与备用泵待命情况。当员工询问泵站掉压、备用泵切换或机组状态时命中本本体。'
  typeForm.aliasesText = '水泵, 加压泵, 泵站机组, 备用泵, 水压'
  typeForm.fieldSchemaText = JSON.stringify(
    [
      { key: 'assetCode', label: '资产/机组编号', type: 'string', searchable: true, unit: '' },
      { key: 'pressureMpa', label: '出口水压', type: 'number', searchable: true, unit: 'MPa' },
      {
        key: 'runStatus',
        label: '运行状态',
        type: 'enum',
        searchable: true,
        enumValues: [
          { value: 'STANDBY', label: '待命可用' },
          { value: 'RUNNING', label: '运行中' },
          { value: 'FAULT', label: '故障告警' }
        ]
      },
      { key: 'backupAsset', label: '备用切换机组', type: 'string', searchable: true, unit: '' }
    ],
    null,
    2
  )
  typeForm.roleViewConfigText = JSON.stringify(
    {
      DEPOT_DISPATCHER: { visibleFields: ['assetCode', 'pressureMpa', 'runStatus', 'backupAsset'], actions: ['ACTION_DISPATCH_WORKORDER'] },
      FIELD_MECHANIC: { visibleFields: ['assetCode', 'pressureMpa', 'runStatus'], actions: ['ACTION_REPAIR_FEEDBACK'] },
      CONFIG_ADMIN: { visibleFields: ['assetCode', 'pressureMpa', 'runStatus', 'backupAsset'], actions: ['ACTION_DISPATCH_WORKORDER'] }
    },
    null,
    2
  )
  typeModalOpen.value = true
}

function openEditTypeModal(t: OntoType) {
  editingExistingType.value = true
  typeForm.typeCode = t.typeCode
  typeForm.typeName = t.typeName
  typeForm.industryDomain = t.industryDomain
  typeForm.adapterMode = t.adapterMode
  typeForm.sceneDescription = t.sceneDescription || ''
  typeForm.aliasesText = (t.aliases || []).join(', ')
  typeForm.fieldSchemaText = JSON.stringify(t.fieldSchema || [], null, 2)
  typeForm.roleViewConfigText = JSON.stringify(t.roleViewConfig || {}, null, 2)
  typeModalOpen.value = true
}

function enrichFieldSchemaTypes() {
  try {
    const parsed = JSON.parse(typeForm.fieldSchemaText || '[]')
    if (!Array.isArray(parsed)) {
      auth.showToast('fieldSchema 必须是 JSON 数组', 'amber')
      return
    }
    const enriched = parsed.map((item: Record<string, unknown>) => {
      const key = String(item.key || '')
      const label = String(item.label || key)
      const lower = (key + ' ' + label).toLowerCase()
      const inferredType = item.type
        ? String(item.type)
        : lower.includes('status') || lower.includes('type') || lower.includes('状态') || lower.includes('类型')
          ? 'enum'
          : lower.includes('soc') || lower.includes('pressure') || lower.includes('cost') || lower.includes('count') || lower.includes('passengers') || lower.includes('成本') || lower.includes('人数') || lower.includes('电量') || lower.includes('水压')
            ? 'number'
            : lower.includes('date') || lower.includes('time') || lower.includes('时间') || lower.includes('日期')
              ? 'datetime'
              : 'string'
      const inferredUnit = item.unit !== undefined
        ? item.unit
        : lower.includes('mpa') || lower.includes('水压')
          ? 'MPa'
          : lower.includes('soc') || lower.includes('电量')
            ? '%'
            : lower.includes('cost') || lower.includes('成本')
              ? '元'
              : lower.includes('passengers') || lower.includes('人数')
                ? '人'
                : ''
      return {
        ...item,
        type: inferredType,
        searchable: item.searchable !== undefined ? Boolean(item.searchable) : true,
        unit: inferredUnit
      }
    })
    typeForm.fieldSchemaText = JSON.stringify(enriched, null, 2)
    auth.showToast('已按标准化格式补齐 type / searchable / unit 元数据', 'success')
  } catch {
    auth.showToast('当前 fieldSchema JSON 格式有误，请先修复再补齐', 'danger')
  }
}

async function submitObjectType() {
  if (!typeForm.typeCode.trim() || !typeForm.typeName.trim()) {
    auth.showToast('请填写元对象编码与名称', 'amber')
    return
  }
  let fieldSchema: unknown
  let roleViewConfig: unknown
  try {
    fieldSchema = JSON.parse(typeForm.fieldSchemaText || '[]')
    roleViewConfig = JSON.parse(typeForm.roleViewConfigText || '{}')
  } catch {
    auth.showToast('fieldSchema 或 roleViewConfig 不是合法 JSON，请检查格式', 'danger')
    return
  }

  try {
    const payload = {
      typeCode: typeForm.typeCode.trim(),
      typeName: typeForm.typeName.trim(),
      industryDomain: typeForm.industryDomain,
      adapterMode: typeForm.adapterMode,
      sceneDescription: typeForm.sceneDescription.trim(),
      aliases: parsedTypeAliases.value,
      fieldSchema,
      roleViewConfig
    }
    if (editingExistingType.value) {
      await http.put(`/ontology/types/${encodeURIComponent(payload.typeCode)}`, payload)
    } else {
      await http.post('/ontology/types', payload)
    }
    typeModalOpen.value = false
    previewTypeCode.value = payload.typeCode
    await loadAll()
    auth.showToast(`元本体 [${payload.typeCode}] 及 AI 语义配置已写入 PostgreSQL！`, 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast('保存元本体失败，请检查权限或参数', 'danger')
  }
}

// ---------- Tab 3: Explicit Link Types CRUD ----------

function openCreateLinkModal() {
  editingExistingLink.value = false
  linkForm.linkCode = ''
  linkForm.linkName = ''
  linkForm.sourceObjectType = dbTypes.value[0]?.typeCode || 'Incident'
  linkForm.targetObjectType = dbTypes.value[1]?.typeCode || dbTypes.value[0]?.typeCode || 'Asset'
  linkForm.cardinality = 'MANY_TO_ONE'
  linkForm.semanticDesc = ''
  linkForm.joinRuleText = JSON.stringify(
    {
      sourceField: 'assetCode',
      targetField: 'assetCode',
      scope: 'SAME_DEPOT'
    },
    null,
    2
  )
  linkModalOpen.value = true
}

function openEditLinkModal(l: OntoLinkType) {
  editingExistingLink.value = true
  linkForm.linkCode = l.linkCode
  linkForm.linkName = l.linkName
  linkForm.sourceObjectType = l.sourceObjectType
  linkForm.targetObjectType = l.targetObjectType
  linkForm.cardinality = l.cardinality || 'MANY_TO_ONE'
  linkForm.semanticDesc = l.semanticDesc || ''
  linkForm.joinRuleText = JSON.stringify(l.joinRule || {}, null, 2)
  linkModalOpen.value = true
}

async function submitLinkType() {
  if (!linkForm.linkCode.trim() || !linkForm.linkName.trim()) {
    auth.showToast('请填写关系编码与关系名称', 'amber')
    return
  }
  let joinRule: unknown
  try {
    joinRule = JSON.parse(linkForm.joinRuleText || '{}')
  } catch {
    auth.showToast('joinRule 不是合法 JSON 对象，请检查格式', 'danger')
    return
  }

  try {
    const payload = {
      linkCode: linkForm.linkCode.trim(),
      linkName: linkForm.linkName.trim(),
      sourceObjectType: linkForm.sourceObjectType,
      targetObjectType: linkForm.targetObjectType,
      cardinality: linkForm.cardinality,
      semanticDesc: linkForm.semanticDesc.trim(),
      joinRule
    }
    if (editingExistingLink.value) {
      await http.put(`/ontology/links/${encodeURIComponent(payload.linkCode)}`, payload)
    } else {
      await http.post('/ontology/links', payload)
    }
    linkModalOpen.value = false
    await loadAll()
    auth.showToast(`显式本体关系 [${payload.linkCode}] 已写入 PostgreSQL！`, 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast('保存本体关系失败，请检查参数或后端日志', 'danger')
  }
}

async function deleteLink(linkCode: string, closeModal = false) {
  if (!linkCode) return
  try {
    await http.delete(`/ontology/links/${encodeURIComponent(linkCode)}`)
    if (closeModal) linkModalOpen.value = false
    await loadAll()
    auth.showToast(`已删除显式关系 [${linkCode}]`, 'info')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast('删除本体关系失败', 'danger')
  }
}

async function openCatalogModal() {
  try {
    const res = await http.get<ApiResponse<AgentCatalogPayload>>('/ontology/agent-catalog')
    agentCatalog.value = res.data.data
    catalogViewMode.value = 'tester'
    catalogModalOpen.value = true
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast('加载 AI 路由目录失败，请确认后端已重启加载最新接口', 'danger')
  }
}

function selectSchema(kind: 'action' | 'sim', code: string) {
  selectedKind.value = kind
  selectedCode.value = code
  if (kind === 'action') {
    const target = actionSchemas.value.find((a) => a.actionCode === code)
    editorJson.value = target ? JSON.stringify(target, null, 2) : '{}'
  } else {
    const target = simStrategies.value.find((s) => s.simCode === code)
    editorJson.value = target ? JSON.stringify(target, null, 2) : '{}'
  }
}

async function saveCurrentJson() {
  if (!selectedCode.value) return
  let parsed: Record<string, unknown>
  try {
    parsed = JSON.parse(editorJson.value)
  } catch {
    auth.showToast('JSON 语法有误，请修正后再保存', 'danger')
    return
  }
  savingSchema.value = true
  try {
    if (selectedKind.value === 'action') {
      await http.put(`/ontology/schemas/${encodeURIComponent(selectedCode.value)}`, parsed)
    } else {
      await http.put(`/ontology/simulations/${encodeURIComponent(selectedCode.value)}`, parsed)
    }
    await loadAll()
    selectSchema(selectedKind.value, selectedCode.value)
    auth.showToast(`配置 [${selectedCode.value}] 已持久化并记入审计账本！`, 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast('保存配置失败', 'danger')
  } finally {
    savingSchema.value = false
  }
}

async function exportTemplatePack() {
  try {
    const res = await http.get<ApiResponse<Record<string, unknown>>>('/ontology/template/export')
    const blob = new Blob([JSON.stringify(res.data.data, null, 2)], { type: 'application/json;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = `白泽图-集团场景复用模板包-${new Date().toISOString().slice(0, 10)}.json`
    a.click()
    URL.revokeObjectURL(url)
    auth.showToast('已导出真实白泽图元本体 + 规章 + 沙盘模板包 JSON！', 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
  }
}

async function handleImportTemplate(e: Event) {
  const input = e.target as HTMLInputElement
  const file = input.files?.[0]
  if (!file) return
  try {
    const text = await file.text()
    const parsed = JSON.parse(text)
    const res = await http.post<ApiResponse<{
      importedObjectTypes: number
      importedLinkTypes?: number
      importedActions: number
      importedSimulations: number
      importedRules: number
    }>>('/ontology/template/import', parsed)
    const d = res.data.data
    await loadAll()
    auth.showToast(
      `导入成功：元本体 ${d.importedObjectTypes} / 关系 ${d.importedLinkTypes ?? 0} / Action ${d.importedActions} / 沙盘 ${d.importedSimulations} / 规章 ${d.importedRules}`,
      'success'
    )
  } catch {
    auth.showToast('模板包导入失败：请确认文件为合法的白泽 JSON 模板包', 'danger')
  } finally {
    input.value = ''
  }
}
</script>
