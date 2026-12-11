<template>
  <div class="flex flex-col gap-3 flex-1 min-h-0">
    <!-- Crisp Page Header & Underline Tabs (Zero Redundant Subtitle / Duplicate KPIs) -->
    <section class="bz-surface px-5 pt-3.5 pb-0 shrink-0">
      <div class="flex flex-wrap items-center justify-between gap-3 pb-3">
        <div class="flex items-center gap-3 min-w-0">
          <h2 class="text-[16px] font-semibold tracking-[-0.015em] text-slate-900 truncate">本体与能力编排</h2>
          <button
            type="button"
            class="bz-tag tabular cursor-pointer transition hover:border-slate-300"
            :class="semanticReadyCount === dbTypes.length && dbTypes.length > 0 ? 'bz-tag-status-ok' : 'bz-tag-status-warn'"
            :title="semanticReadyCount < dbTypes.length ? '点击筛选待补全语义的元本体' : '全部元本体已完成 AI 语义配置'"
            @click="jumpToSemanticCheck"
          >
            <span
              class="w-1.5 h-1.5 rounded-full"
              :class="semanticReadyCount === dbTypes.length && dbTypes.length > 0 ? 'bg-emerald-500' : 'bg-amber-500'"
            ></span>
            AI 就绪 {{ semanticReadyCount }}/{{ dbTypes.length }}
          </button>
        </div>

        <button
          type="button"
          class="bz-btn-secondary h-7 px-3 text-[12px] shrink-0"
          @click="openCatalogModal"
        >
          AI 路由试算
        </button>
      </div>

      <!-- Underline Tab Bar -->
      <div class="flex items-center gap-6 border-t border-slate-100 overflow-x-auto overflow-y-hidden">
        <button
          type="button"
          class="bz-tab-btn"
          :class="{ active: tab === 'connectors' }"
          @click="tab = 'connectors'"
        >
          <span>数据接入</span>
          <span class="text-[11px] tabular px-1.5 py-0.5 rounded bg-slate-100 text-slate-600 font-medium leading-none">
            {{ externalConnectors.length + hostedModels.length }}
          </span>
        </button>
        <button
          type="button"
          class="bz-tab-btn"
          :class="{ active: tab === 'ontology' }"
          @click="tab = 'ontology'"
        >
          <span>图元本体</span>
          <span class="text-[11px] tabular px-1.5 py-0.5 rounded bg-slate-100 text-slate-600 font-medium leading-none">
            {{ dbTypes.length }}
          </span>
        </button>
        <button
          type="button"
          class="bz-tab-btn"
          :class="{ active: tab === 'links' }"
          @click="tab = 'links'"
        >
          <span>本体关系</span>
          <span class="text-[11px] tabular px-1.5 py-0.5 rounded bg-slate-100 text-slate-600 font-medium leading-none">
            {{ linkTypes.length }}
          </span>
        </button>
        <button
          type="button"
          class="bz-tab-btn"
          :class="{ active: tab === 'schema' }"
          @click="tab = 'schema'"
        >
          <span>表单与沙盘</span>
          <span class="text-[11px] tabular px-1.5 py-0.5 rounded bg-slate-100 text-slate-600 font-medium leading-none">
            {{ actionSchemas.length + simStrategies.length }}
          </span>
        </button>
      </div>
    </section>

    <!-- Permission / Auth Guard -->
    <div
      v-if="permissionDenied"
      class="bz-surface p-8 flex flex-col items-center justify-center text-center gap-3 flex-1"
    >
      <div class="w-10 h-10 rounded-lg bg-slate-100 border border-slate-200 flex items-center justify-center text-slate-500">
        <svg class="w-5 h-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.8">
          <path stroke-linecap="round" stroke-linejoin="round" d="M12 15v2m-6 4h12a2 2 0 002-2v-6a2 2 0 00-2-2H6a2 2 0 00-2 2v6a2 2 0 002 2zm10-10V7a4 4 0 00-8 0v4h8z" />
        </svg>
      </div>
      <div class="space-y-1 max-w-sm">
        <h3 class="text-[14px] font-semibold text-slate-900">暂无本体编排权限</h3>
        <p class="text-[12px] text-slate-500">
          当前角色「{{ auth.currentUser?.displayName }} · {{ auth.currentUser?.roleName }}」无权访问本体配置。
        </p>
      </div>
      <button
        v-if="adminRoleCandidate"
        type="button"
        class="bz-btn-primary h-8 px-4 text-[12px] mt-1"
        @click="switchToAdminRole"
      >
        切换为「{{ adminRoleCandidate.displayName }}」查看
      </button>
    </div>

    <!-- =========================================================
         Tab 1: Dual-Mode Data Access (External Systems vs Hosted)
         ========================================================= -->
    <div v-else-if="tab === 'connectors'" class="flex flex-col gap-3 flex-1 min-h-0 overflow-y-auto pb-16 md:pb-2 pr-0.5">
      <!-- Single Unified Mode + Action Toolbar -->
      <div class="bz-surface px-4 py-2.5 flex flex-wrap items-center justify-between gap-3 shrink-0">
        <div class="flex items-center gap-3 flex-wrap">
          <div class="bz-segmented text-[12px]">
            <button
              type="button"
              class="bz-seg-btn px-3 py-1 flex items-center gap-1.5"
              :class="{ active: accessSubMode === 'external' }"
              @click="accessSubMode = 'external'"
            >
              <span>外部系统接口</span>
              <span class="text-[11px] tabular text-slate-400">{{ externalConnectors.length }}</span>
            </button>
            <button
              type="button"
              class="bz-seg-btn px-3 py-1 flex items-center gap-1.5"
              :class="{ active: accessSubMode === 'hosted' }"
              @click="accessSubMode = 'hosted'"
            >
              <span>轻托管台账</span>
              <span class="text-[11px] tabular text-slate-400">{{ hostedModels.length }}</span>
            </button>
          </div>

          <span v-if="accessSubMode === 'hosted'" class="text-[12px] text-slate-500 tabular whitespace-nowrap">
            共 {{ hostedInstanceCount }} 条台账
          </span>
        </div>

        <div class="flex items-center gap-2 shrink-0">
          <button
            v-if="accessSubMode === 'hosted'"
            type="button"
            class="bz-btn-secondary h-8 px-3 text-[12px]"
            @click="router.push('/extraction')"
          >
            Excel 导入
          </button>
          <button
            v-if="accessSubMode === 'external'"
            type="button"
            class="bz-btn-primary h-8 px-3.5 text-[12px]"
            @click="openCreateConnectorModal"
          >
            <svg class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
              <path stroke-linecap="round" stroke-linejoin="round" d="M12 4v16m8-8H4" />
            </svg>
            新建接口
          </button>
          <button
            v-else
            type="button"
            class="bz-btn-primary h-8 px-3.5 text-[12px]"
            @click="openCreateHostedModelModal"
          >
            <svg class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
              <path stroke-linecap="round" stroke-linejoin="round" d="M12 4v16m8-8H4" />
            </svg>
            新建模型
          </button>
        </div>
      </div>

      <!-- MODE 1: External Systems Connectors -->
      <template v-if="accessSubMode === 'external'">
        <div
          v-if="externalConnectors.length === 0"
          class="bz-surface p-10 flex flex-col items-center justify-center text-center gap-2"
        >
          <div class="text-[13px] font-medium text-slate-700">暂无外部系统接口</div>
          <button type="button" class="bz-btn-secondary h-8 px-3 text-[12px] mt-1" @click="openCreateConnectorModal">
            新建第一个接口
          </button>
        </div>

        <div v-else class="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-3">
          <article
            v-for="c in externalConnectors"
            :key="c.connectorCode"
            class="bz-card bz-card-interactive p-4 flex flex-col justify-between gap-3"
          >
            <div class="space-y-2.5">
              <div class="flex items-start justify-between gap-2.5">
                <div class="flex items-center gap-2.5 min-w-0">
                  <label
                    class="group relative w-9 h-9 rounded-lg border border-slate-200 bg-slate-50 overflow-hidden shrink-0 cursor-pointer flex items-center justify-center"
                    title="更换系统图标"
                  >
                    <img
                      v-if="resolveConnectorIcon(c)"
                      :src="resolveConnectorIcon(c)"
                      :alt="c.connectorName"
                      class="w-full h-full object-cover"
                    />
                    <span v-else class="text-[13px] font-semibold text-blue-700">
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
                    <div class="text-[11px] font-mono text-slate-400 truncate mt-0.5">
                      {{ c.connectorCode }} → {{ c.boundObjectType }}
                    </div>
                  </div>
                </div>

                <span class="bz-tag bz-tag-status-ok shrink-0 tabular">
                  <span class="w-1.5 h-1.5 rounded-full bg-emerald-500"></span>
                  {{ probeMap[c.connectorCode] ? `${probeMap[c.connectorCode].latencyMs}ms` : c.status }}
                </span>
              </div>

              <!-- At most 2 neutral tags -->
              <div class="flex items-center gap-1.5">
                <span class="bz-tag font-mono text-[10.5px]">{{ c.protocol }}</span>
                <span class="bz-tag text-[10.5px]">
                  {{ c.accessMode === 'BIDIRECTIONAL' ? '双向写回' : '只读抽取' }}
                </span>
              </div>

              <p v-if="c.description" class="text-[12px] text-slate-500 truncate" :title="c.description">
                {{ c.description }}
              </p>
            </div>

            <div class="pt-2.5 border-t border-slate-100 flex items-center justify-between gap-2">
              <button
                type="button"
                class="bz-btn-secondary h-7 px-2.5 text-[11.5px] text-blue-700 border-blue-200 hover:bg-blue-50"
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
                  探针
                </button>
              </div>
            </div>
          </article>
        </div>
      </template>

      <!-- MODE 2: Hosted Pure Modeling -->
      <template v-else>
        <div
          v-if="hostedModels.length === 0"
          class="bz-surface p-10 flex flex-col items-center justify-center text-center gap-2"
        >
          <div class="text-[13px] font-medium text-slate-700">暂无轻托管模型</div>
          <button type="button" class="bz-btn-secondary h-8 px-3 text-[12px] mt-1" @click="openCreateHostedModelModal">
            新建模型
          </button>
        </div>

        <div v-else class="grid grid-cols-1 md:grid-cols-2 xl:grid-cols-3 gap-3">
          <article
            v-for="m in hostedModels"
            :key="m.typeCode"
            class="bz-card bz-card-interactive p-4 flex flex-col justify-between gap-3"
          >
            <div class="space-y-2.5">
              <div class="flex items-start justify-between gap-2">
                <div class="min-w-0">
                  <h4 class="font-semibold text-[13.5px] text-slate-900 truncate">{{ m.typeName }}</h4>
                  <div class="text-[11px] font-mono text-slate-400 mt-0.5 truncate">
                    {{ m.typeCode }} · {{ domainDisplayName(m.industryDomain) }}
                  </div>
                </div>
                <span class="bz-tag bz-tag-accent tabular shrink-0">
                  {{ m.hostedCount }} 条
                </span>
              </div>

              <div class="flex flex-wrap gap-1.5">
                <span
                  v-for="f in (m.fieldSchema || []).slice(0, 4)"
                  :key="f.key"
                  class="bz-tag text-[10.5px]"
                  :title="`${f.label} (${f.key})`"
                >
                  {{ f.label }}
                </span>
                <span
                  v-if="(m.fieldSchema || []).length > 4"
                  class="text-[11px] text-slate-400 self-center tabular"
                >
                  +{{ m.fieldSchema.length - 4 }}
                </span>
              </div>
            </div>

            <div class="pt-2.5 border-t border-slate-100 flex items-center justify-between gap-2">
              <button
                type="button"
                class="bz-btn-secondary h-7 px-2.5 text-[11.5px] text-blue-700 border-blue-200 hover:bg-blue-50"
                @click="downloadExcelTemplate(m.typeCode)"
              >
                Excel 模板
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
                  预览
                </button>
              </div>
            </div>
          </article>
        </div>
      </template>
    </div>

    <!-- =========================================================
         Tab 2: Meta-Ontology Catalog (Anti-Squeeze Master-Detail)
         ========================================================= -->
    <div
      v-else-if="tab === 'ontology'"
      class="flex flex-col xl:flex-row gap-3 flex-1 min-h-0 overflow-y-auto xl:overflow-hidden pb-16 md:pb-0"
    >
      <!-- Left / Full-Width: Clean Ontology Table -->
      <section class="flex-1 min-w-0 bz-surface flex flex-col min-h-[340px] xl:min-h-0 overflow-hidden">
        <!-- Crisp 2-Tier Toolbar (Title + <=3 Actions on Row 1; Search + Filter on Row 2; Never Wraps Awkwardly) -->
        <div class="px-4 py-2.5 border-b border-slate-200 space-y-2 shrink-0">
          <div class="flex items-center justify-between gap-2">
            <div class="flex items-center gap-2 min-w-0">
              <h3 class="text-[13.5px] font-semibold text-slate-900 whitespace-nowrap">图元本体清单</h3>
              <span class="text-[11.5px] text-slate-400 tabular">{{ filteredDbTypes.length }}</span>
            </div>

            <div class="flex items-center gap-1.5 shrink-0">
              <!-- Overflow Menu for Import / Export Template Pack -->
              <div class="relative">
                <button
                  type="button"
                  class="bz-btn-secondary h-7 px-2.5 text-[11.5px]"
                  @click="templateMenuOpen = !templateMenuOpen"
                >
                  模板包
                  <svg class="w-3 h-3 text-slate-400" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                    <path stroke-linecap="round" stroke-linejoin="round" d="M19 9l-7 7-7-7" />
                  </svg>
                </button>
                <div
                  v-if="templateMenuOpen"
                  class="fixed inset-0 z-30"
                  @click="templateMenuOpen = false"
                ></div>
                <div
                  v-if="templateMenuOpen"
                  class="absolute right-0 mt-1 w-36 bg-white border border-slate-200 rounded-lg shadow-md z-40 p-1 text-[12px]"
                >
                  <button
                    type="button"
                    class="w-full text-left px-2.5 py-1.5 rounded-md text-slate-700 hover:bg-slate-100"
                    @click="templateMenuOpen = false; exportTemplatePack()"
                  >
                    导出模板包
                  </button>
                  <label class="w-full block text-left px-2.5 py-1.5 rounded-md text-slate-700 hover:bg-slate-100 cursor-pointer">
                    导入模板包
                    <input
                      type="file"
                      accept=".json"
                      class="hidden"
                      @change="(e) => { templateMenuOpen = false; handleImportTemplate(e) }"
                    />
                  </label>
                </div>
              </div>

              <button
                type="button"
                class="bz-btn-secondary h-7 px-2.5 text-[11.5px]"
                :title="inspectorOpen ? '收起右侧详情面板以全宽查看列表' : '展开右侧详情与表单预览'"
                @click="inspectorOpen = !inspectorOpen"
              >
                {{ inspectorOpen ? '收起预览' : '展开预览' }}
              </button>

              <button
                type="button"
                class="bz-btn-primary h-7 px-3 text-[11.5px]"
                @click="openCreateTypeModal"
              >
                新建元本体
              </button>
            </div>
          </div>

          <div class="flex flex-wrap items-center justify-between gap-2">
            <div class="flex items-center gap-2 flex-1 min-w-[200px]">
              <div class="relative flex-1 max-w-[230px]">
                <input
                  v-model.trim="ontologySearch"
                  type="text"
                  placeholder="搜索名称 / 编码 / 别名..."
                  class="bz-input h-7 w-full pl-2.5 pr-6 text-[12px]"
                />
                <button
                  v-if="ontologySearch"
                  type="button"
                  class="absolute right-1.5 top-1/2 -translate-y-1/2 text-slate-400 hover:text-slate-600 text-[11px]"
                  @click="ontologySearch = ''"
                >
                  ✕
                </button>
              </div>
              <select
                v-model="selectedRoleFilter"
                class="bz-input h-7 px-2 text-[11.5px] max-w-[164px] shrink-0"
                title="按系统配置的角色筛选可见元本体并同步预览视角"
              >
                <option value="">全部系统角色</option>
                <option v-for="r in systemRoles" :key="r.roleCode" :value="r.roleCode">
                  角色：{{ r.roleName }}
                </option>
              </select>
            </div>
            <div class="bz-segmented text-[11px] shrink-0">
              <button
                type="button"
                class="bz-seg-btn px-2.5 py-0.5"
                :class="{ active: ontologyFilter === 'all' }"
                @click="ontologyFilter = 'all'"
              >
                全部
              </button>
              <button
                type="button"
                class="bz-seg-btn px-2.5 py-0.5"
                :class="{ active: ontologyFilter === 'pending' }"
                @click="ontologyFilter = 'pending'"
              >
                待补语义
              </button>
            </div>
          </div>
        </div>

        <!-- Anti-Squeeze Data Table (5 crisp cols when split; 7 spacious cols when full-width) -->
        <div class="overflow-auto flex-1 min-h-0">
          <table class="w-full text-left border-collapse text-[12.5px]">
            <thead class="sticky top-0 bg-slate-50 border-b border-slate-200 z-10">
              <tr class="text-[11.5px] font-semibold text-slate-500 whitespace-nowrap">
                <th class="py-2.5 pl-4 pr-3">元本体</th>
                <th v-if="!inspectorOpen" class="py-2.5 px-3">口语别名</th>
                <th class="py-2.5 px-3 w-[88px]">接入</th>
                <th v-if="!inspectorOpen" class="py-2.5 px-3 w-[96px]">语义状态</th>
                <th class="py-2.5 px-3 w-[64px] text-right">字段</th>
                <th class="py-2.5 px-3 w-[64px] text-right">实例</th>
                <th class="py-2.5 pl-2 pr-4 w-[70px] text-right">操作</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-slate-100">
              <tr v-if="filteredDbTypes.length === 0">
                <td :colspan="inspectorOpen ? 5 : 7" class="py-12 px-4 text-center text-[12px] text-slate-400">
                  {{ dbTypes.length === 0 ? '暂无元本体记录' : '没有匹配的元本体' }}
                </td>
              </tr>
              <tr
                v-for="t in filteredDbTypes"
                :key="t.typeCode"
                class="cursor-pointer transition"
                :class="previewTypeCode === t.typeCode ? 'bg-blue-50/70' : 'hover:bg-slate-50'"
                @click="selectOntologyRow(t.typeCode)"
              >
                <!-- Col 1: Identity + compact status dot -->
                <td
                  class="py-2.5 pl-4 pr-3 border-l-2 max-w-[260px]"
                  :class="previewTypeCode === t.typeCode ? 'border-l-blue-600' : 'border-l-transparent'"
                >
                  <div class="flex items-center gap-2 min-w-0">
                    <span
                      class="w-1.5 h-1.5 rounded-full shrink-0"
                      :class="isTypeSemanticReady(t) ? 'bg-emerald-500' : 'bg-amber-500'"
                      :title="isTypeSemanticReady(t) ? 'AI 语义就绪' : '待补场景描述或别名'"
                    ></span>
                    <span class="font-semibold text-slate-900 truncate" :title="t.typeName">
                      {{ t.typeName }}
                    </span>
                  </div>
                  <div class="text-[11px] font-mono text-slate-400 truncate mt-0.5 pl-3.5" :title="`${t.typeCode} · ${domainDisplayName(t.industryDomain)} (${t.industryDomain})`">
                    {{ t.typeCode }} · {{ domainDisplayName(t.industryDomain) }}
                  </div>
                </td>

                <!-- Full-width only Col: Aliases -->
                <td v-if="!inspectorOpen" class="py-2.5 px-3 max-w-[240px]">
                  <div v-if="(t.aliases || []).length > 0" class="flex items-center gap-1 overflow-hidden">
                    <span
                      v-for="alias in (t.aliases || []).slice(0, 3)"
                      :key="alias"
                      class="bz-tag text-[10.5px]"
                    >
                      {{ alias }}
                    </span>
                    <span v-if="(t.aliases || []).length > 3" class="text-[11px] text-slate-400 tabular shrink-0">
                      +{{ (t.aliases || []).length - 3 }}
                    </span>
                  </div>
                  <span v-else class="text-[11.5px] text-slate-400">—</span>
                </td>

                <!-- Col 2: Adapter Mode (short label, never wraps) -->
                <td class="py-2.5 px-3 whitespace-nowrap">
                  <span class="bz-tag text-[10.5px]">
                    {{ t.adapterMode === 'HOSTED_LEDGER' ? '轻托管' : '外部接口' }}
                  </span>
                </td>

                <!-- Full-width only Col: Semantic Status -->
                <td v-if="!inspectorOpen" class="py-2.5 px-3 whitespace-nowrap">
                  <span
                    class="bz-tag text-[10.5px]"
                    :class="isTypeSemanticReady(t) ? 'bz-tag-status-ok' : 'bz-tag-status-warn'"
                  >
                    {{ isTypeSemanticReady(t) ? 'AI 就绪' : '待补语义' }}
                  </span>
                </td>

                <!-- Col 3: Field count (shows role visible / total when a system role is selected) -->
                <td
                  class="py-2.5 px-3 text-right tabular text-slate-600 whitespace-nowrap"
                  :title="(t.fieldSchema || []).map((f) => `${f.label}(${f.key})`).join('、') || '无字段'"
                >
                  <template v-if="selectedRoleFilter">
                    {{ visibleFieldCountForRole(t, selectedRoleFilter) }}/{{ (t.fieldSchema || []).length }}
                  </template>
                  <template v-else>
                    {{ (t.fieldSchema || []).length }}
                  </template>
                </td>

                <!-- Col 4: Instance count -->
                <td class="py-2.5 px-3 text-right font-semibold tabular text-slate-800 whitespace-nowrap">
                  {{ t.instanceCount ?? 0 }}
                </td>

                <!-- Col 5: Action -->
                <td class="py-2.5 pl-2 pr-4 text-right whitespace-nowrap">
                  <button
                    type="button"
                    class="bz-btn-ghost h-7 px-2 text-[11.5px] text-blue-700 hover:bg-blue-50"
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

      <!-- Right: Fixed-Width Collapsible Inspector (Details + Dialog Form Preview) -->
      <aside
        v-if="inspectorOpen"
        class="w-full xl:w-[396px] 2xl:w-[424px] shrink-0 bz-surface flex flex-col min-h-[420px] xl:min-h-0 overflow-hidden"
      >
        <!-- Inspector Header -->
        <div class="px-3.5 py-2.5 border-b border-slate-200 flex items-center justify-between gap-2 shrink-0 bg-white">
          <div class="min-w-0">
            <div class="font-semibold text-[13px] text-slate-900 truncate">
              {{ selectedPreviewOnto?.typeName || '选择元本体' }}
            </div>
            <div v-if="selectedPreviewOnto" class="text-[11px] font-mono text-slate-400 truncate">
              {{ selectedPreviewOnto.typeCode }} · {{ domainDisplayName(selectedPreviewOnto.industryDomain) }}
            </div>
          </div>

          <div class="flex items-center gap-1 shrink-0">
            <div class="bz-segmented text-[11px]">
              <button
                type="button"
                class="bz-seg-btn px-2 py-0.5"
                :class="{ active: inspectorTab === 'detail' }"
                @click="inspectorTab = 'detail'"
              >
                详情
              </button>
              <button
                type="button"
                class="bz-seg-btn px-2 py-0.5"
                :class="{ active: inspectorTab === 'preview' }"
                @click="inspectorTab = 'preview'"
              >
                表单预览
              </button>
            </div>
            <button
              v-if="selectedPreviewOnto"
              type="button"
              class="bz-btn-ghost h-7 px-2 text-[11.5px] text-blue-700 hover:bg-blue-50"
              @click="openEditTypeModal(selectedPreviewOnto)"
            >
              编辑
            </button>
            <button
              type="button"
              class="bz-btn-ghost w-7 h-7 text-slate-400 hover:text-slate-700"
              title="收起右侧面板"
              @click="inspectorOpen = false"
            >
              ✕
            </button>
          </div>
        </div>

        <!-- Inspector Mode 1: Structured Metadata Overview -->
        <div
          v-if="inspectorTab === 'detail'"
          class="flex-1 min-h-0 overflow-y-auto p-3.5 space-y-3.5"
        >
          <div v-if="!selectedPreviewOnto" class="py-12 text-center text-[12px] text-slate-400">
            点击左侧任意元本体查看详情
          </div>

          <template v-else>
            <!-- Semantic Routing Block -->
            <div class="rounded-[10px] border border-slate-200 bg-slate-50/70 p-3 space-y-2">
              <div class="flex items-center justify-between gap-2">
                <span class="text-[11.5px] font-semibold text-slate-700 flex items-center gap-1.5">
                  <span
                    class="w-1.5 h-1.5 rounded-full"
                    :class="isTypeSemanticReady(selectedPreviewOnto) ? 'bg-emerald-500' : 'bg-amber-500'"
                  ></span>
                  {{ isTypeSemanticReady(selectedPreviewOnto) ? 'AI 语义就绪' : '待补全语义' }}
                </span>
                <button
                  v-if="!isTypeSemanticReady(selectedPreviewOnto)"
                  type="button"
                  class="text-[11px] font-medium text-blue-700 hover:underline"
                  @click="openEditTypeModal(selectedPreviewOnto)"
                >
                  去补全
                </button>
              </div>

              <p
                v-if="selectedPreviewOnto.sceneDescription"
                class="text-[12px] text-slate-600 leading-relaxed"
              >
                {{ selectedPreviewOnto.sceneDescription }}
              </p>
              <p v-else class="text-[11.5px] text-slate-400">
                未配置业务场景描述
              </p>

              <div v-if="(selectedPreviewOnto.aliases || []).length > 0" class="flex flex-wrap gap-1 pt-0.5">
                <span
                  v-for="al in selectedPreviewOnto.aliases"
                  :key="al"
                  class="bz-tag text-[10.5px] bg-white"
                >
                  {{ al }}
                </span>
              </div>
            </div>

            <!-- Field Schema List -->
            <div class="space-y-1.5">
              <div class="flex items-center justify-between px-0.5">
                <span class="text-[11.5px] font-semibold text-slate-700">字段 Schema</span>
                <span class="text-[11px] text-slate-400 tabular">
                  {{ (selectedPreviewOnto.fieldSchema || []).length }} 项
                </span>
              </div>
              <div
                v-if="(selectedPreviewOnto.fieldSchema || []).length > 0"
                class="rounded-[10px] border border-slate-200 divide-y divide-slate-100 bg-white overflow-hidden"
              >
                <div
                  v-for="f in selectedPreviewOnto.fieldSchema"
                  :key="f.key"
                  class="px-3 py-2 flex items-center justify-between gap-2 text-[12px]"
                >
                  <div class="min-w-0 flex items-center gap-1.5">
                    <span class="font-medium text-slate-800 truncate">{{ f.label }}</span>
                    <span class="text-[11px] font-mono text-slate-400 truncate">{{ f.key }}</span>
                  </div>
                  <span class="text-[10.5px] font-mono text-slate-500 shrink-0 whitespace-nowrap">
                    {{ f.type || 'string' }}<template v-if="f.unit"> · {{ f.unit }}</template>
                  </span>
                </div>
              </div>
              <div v-else class="text-[11.5px] text-slate-400 px-1">暂无字段定义</div>
            </div>

            <!-- Role View Projection Summary -->
            <div class="space-y-1.5">
              <div class="flex items-center justify-between px-0.5">
                <span class="text-[11.5px] font-semibold text-slate-700">角色视图投影</span>
                <span class="text-[11px] text-slate-400 tabular">
                  {{ Object.keys(selectedPreviewOnto.roleViewConfig || {}).length }} 角色
                </span>
              </div>
              <div
                v-if="Object.keys(selectedPreviewOnto.roleViewConfig || {}).length > 0"
                class="rounded-[10px] border border-slate-200 divide-y divide-slate-100 bg-white overflow-hidden"
              >
                <div
                  v-for="(cfg, roleCode) in selectedPreviewOnto.roleViewConfig"
                  :key="roleCode"
                  class="px-3 py-2 flex items-center justify-between gap-2 text-[11.5px]"
                >
                  <span class="font-medium text-slate-700 truncate">{{ roleDisplayName(String(roleCode)) }}</span>
                  <span class="text-[11px] text-slate-500 tabular shrink-0 whitespace-nowrap">
                    {{ (cfg.visibleFields || []).length }} 字段 · {{ (cfg.actions || []).length }} 动作
                  </span>
                </div>
              </div>
              <div v-else class="text-[11.5px] text-slate-400 px-1">默认全部角色可见</div>
            </div>
          </template>
        </div>

        <!-- Inspector Mode 2: Compact Live Dialog Form Preview -->
        <DialogFormPreview
          v-else
          class="flex-1 min-h-0"
          mode="ontology"
          :ontology-data="selectedPreviewType"
          :system-roles="systemRoles"
          :active-role-code="selectedRoleFilter || undefined"
          compact
          frameless
          hide-semantic-card
          @update:active-role-code="(rc) => { if (selectedRoleFilter) selectedRoleFilter = rc }"
        />
      </aside>
    </div>

    <!-- =========================================================
         Tab 3: Explicit Ontology Link Types
         ========================================================= -->
    <div v-else-if="tab === 'links'" class="flex flex-col gap-3 flex-1 min-h-0 overflow-hidden pb-16 md:pb-0">
      <section class="bz-surface flex-1 min-h-0 overflow-hidden flex flex-col">
        <div class="px-4 py-2.5 border-b border-slate-200 flex flex-wrap items-center justify-between gap-2 shrink-0">
          <div class="flex items-center gap-2.5">
            <h3 class="text-[13.5px] font-semibold text-slate-900">显式本体关系</h3>
            <span class="bz-tag tabular">{{ filteredLinkTypes.length }}</span>
            <input
              v-model.trim="linkSearch"
              type="text"
              placeholder="搜索关系 / 本体编码..."
              class="bz-input h-7 w-44 sm:w-56 px-2.5 text-[12px]"
            />
          </div>
          <button type="button" class="bz-btn-primary h-7 px-3 text-[11.5px]" @click="openCreateLinkModal">
            新建关系
          </button>
        </div>

        <div class="overflow-auto flex-1">
          <table class="w-full text-left border-collapse text-[12.5px]">
            <thead class="sticky top-0 bg-slate-50 border-b border-slate-200 z-10">
              <tr class="text-[11.5px] font-semibold text-slate-500 whitespace-nowrap">
                <th class="py-2.5 px-4">关系名称</th>
                <th class="py-2.5 px-3">源 → 目标</th>
                <th class="py-2.5 px-3 w-[110px]">基数</th>
                <th class="py-2.5 px-3">关联规则</th>
                <th class="py-2.5 px-3">语义说明</th>
                <th class="py-2.5 px-4 w-[108px] text-right">操作</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-slate-100">
              <tr v-if="filteredLinkTypes.length === 0">
                <td colspan="6" class="py-12 px-4 text-center text-[12px] text-slate-400">
                  暂无显式本体关系
                </td>
              </tr>
              <tr v-for="l in filteredLinkTypes" :key="l.linkCode" class="hover:bg-slate-50 transition">
                <td class="py-2.5 px-4 max-w-[200px]">
                  <div class="font-semibold text-slate-900 truncate">{{ l.linkName }}</div>
                  <div class="text-[11px] font-mono text-slate-400 truncate mt-0.5">{{ l.linkCode }}</div>
                </td>
                <td class="py-2.5 px-3 whitespace-nowrap">
                  <div class="inline-flex items-center gap-1.5 text-[11.5px]">
                    <span class="bz-tag font-mono">{{ l.sourceObjectType }}</span>
                    <span class="text-slate-400">→</span>
                    <span class="bz-tag font-mono">{{ l.targetObjectType }}</span>
                  </div>
                </td>
                <td class="py-2.5 px-3 whitespace-nowrap">
                  <span class="bz-tag font-mono text-[10.5px]">{{ l.cardinality }}</span>
                </td>
                <td class="py-2.5 px-3 max-w-[220px]">
                  <code
                    class="text-[11px] font-mono text-slate-600 bg-slate-50 border border-slate-200/80 rounded px-2 py-0.5 inline-block max-w-full truncate"
                    :title="JSON.stringify(l.joinRule)"
                  >
                    {{ summarizeJoinRule(l.joinRule) }}
                  </code>
                </td>
                <td class="py-2.5 px-3 max-w-[260px]">
                  <p class="text-[12px] text-slate-500 truncate" :title="l.semanticDesc || ''">
                    {{ l.semanticDesc || '—' }}
                  </p>
                </td>
                <td class="py-2.5 px-4 text-right whitespace-nowrap">
                  <div class="inline-flex items-center gap-1">
                    <button
                      type="button"
                      class="bz-btn-ghost h-7 px-2 text-[11.5px] text-blue-700 hover:bg-blue-50"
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
         Tab 4: Action Schema & Simulation Strategy Studio
         ========================================================= -->
    <div v-else class="grid grid-cols-1 lg:grid-cols-12 gap-3 flex-1 min-h-0 overflow-y-auto lg:overflow-hidden pb-16 md:pb-0">
      <!-- Left: Selector Sidebar -->
      <aside class="lg:col-span-3 bz-surface flex flex-col min-h-[220px] lg:min-h-0 overflow-hidden">
        <div class="overflow-y-auto flex-1 divide-y divide-slate-100">
          <!-- Action Schemas Section -->
          <div class="p-3 space-y-1">
            <div class="px-2 py-1 flex items-center justify-between gap-2">
              <div class="flex items-center gap-1.5">
                <span class="text-[11px] font-semibold uppercase tracking-wide text-slate-400">动态表单</span>
                <span class="text-[11px] tabular text-slate-400">{{ actionSchemas.length }}</span>
              </div>
              <button
                type="button"
                class="bz-btn-ghost h-6 px-1.5 text-[11px] text-blue-700 hover:bg-blue-50"
                @click="openCreateActionModal"
              >
                + 新建
              </button>
            </div>
            <div v-if="actionSchemas.length === 0" class="px-2 py-3 text-[11.5px] text-slate-400">
              暂无动态表单
            </div>
            <button
              v-for="a in actionSchemas"
              :key="a.actionCode"
              type="button"
              class="w-full text-left px-2.5 py-2 rounded-lg border transition block"
              :class="
                selectedKind === 'action' && selectedCode === a.actionCode
                  ? 'bg-blue-50/75 border-blue-200 text-slate-900'
                  : 'bg-white border-transparent hover:bg-slate-50 text-slate-700'
              "
              @click="selectSchema('action', a.actionCode)"
            >
              <div class="font-medium text-[12.5px] truncate">{{ a.actionName }}</div>
              <div class="text-[10.5px] font-mono text-slate-400 mt-0.5 truncate">
                {{ a.targetObjectType }} · 规章 {{ (a.boundRuleCodes || []).length }}
              </div>
            </button>
          </div>

          <!-- Simulation Strategies Section -->
          <div class="p-3 space-y-1">
            <div class="px-2 py-1 flex items-center justify-between gap-2">
              <div class="flex items-center gap-1.5">
                <span class="text-[11px] font-semibold uppercase tracking-wide text-slate-400">沙盘策略</span>
                <span class="text-[11px] tabular text-slate-400">{{ simStrategies.length }}</span>
              </div>
              <button
                type="button"
                class="bz-btn-ghost h-6 px-1.5 text-[11px] text-blue-700 hover:bg-blue-50"
                @click="openCreateSimModal"
              >
                + 新建
              </button>
            </div>
            <div v-if="simStrategies.length === 0" class="px-2 py-3 text-[11.5px] text-slate-400">
              暂无沙盘策略
            </div>
            <button
              v-for="s in simStrategies"
              :key="s.simCode"
              type="button"
              class="w-full text-left px-2.5 py-2 rounded-lg border transition block"
              :class="
                selectedKind === 'sim' && selectedCode === s.simCode
                  ? 'bg-blue-50/75 border-blue-200 text-slate-900'
                  : 'bg-white border-transparent hover:bg-slate-50 text-slate-700'
              "
              @click="selectSchema('sim', s.simCode)"
            >
              <div class="font-medium text-[12.5px] truncate">{{ s.simName }}</div>
              <div class="text-[10.5px] font-mono text-slate-400 mt-0.5 truncate">
                {{ domainDisplayName(s.industryDomain) }} · v{{ s.version }}
              </div>
            </button>
          </div>
        </div>
      </aside>

      <!-- Right: Split JSON Editor + Live Preview -->
      <section class="lg:col-span-9 bz-surface p-4 flex flex-col gap-3 min-h-[520px] lg:min-h-0 overflow-hidden">
        <div class="flex flex-wrap items-center justify-between gap-2 pb-2.5 border-b border-slate-100 shrink-0">
          <div class="flex items-center gap-2 min-w-0">
            <h3 class="font-semibold text-[13.5px] text-slate-900 whitespace-nowrap">
              {{ selectedKind === 'action' ? 'Action 表单契约' : '沙盘推演策略' }}
            </h3>
            <code class="bz-tag bz-tag-accent font-mono text-[11px] truncate">{{ selectedCode || '未选择' }}</code>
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
              v-if="selectedCode"
              type="button"
              class="bz-btn-ghost h-8 px-2.5 text-[12px] text-rose-700 hover:bg-rose-50"
              :disabled="savingSchema"
              @click="deleteCurrentSchema"
            >
              删除
            </button>
            <button
              type="button"
              class="bz-btn-primary h-8 px-3.5 text-[12px]"
              :disabled="savingSchema || !selectedCode"
              @click="saveCurrentJson"
            >
              {{ savingSchema ? '保存中...' : '保存生效' }}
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
            :label="selectedKind === 'action' ? `Action · ${selectedCode || '未选择'}` : `沙盘 · ${selectedCode || '未选择'}`"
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
            :compact="studioLayout === 'split'"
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
        <div class="flex items-center justify-between border-b border-slate-200 pb-3 shrink-0">
          <h3 class="text-[15px] font-semibold text-slate-900">
            {{ editingExistingConn ? `配置外部接口：${connForm.connectorName}` : '新建外部接口' }}
          </h3>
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
          <div class="flex items-center gap-2 min-w-0">
            <span class="bz-tag bz-tag-accent font-semibold shrink-0">接入规范</span>
            <h3 class="text-[15px] font-semibold text-slate-900 truncate">{{ activeDoc.connectorName }}</h3>
          </div>
          <div class="flex items-center gap-2 shrink-0">
            <button type="button" class="bz-btn-secondary h-8 px-3 text-[12px]" @click="copyDocMarkdown">
              复制 Markdown
            </button>
            <button type="button" class="bz-btn-primary h-8 px-3.5 text-[12px]" @click="downloadDocMarkdown">
              下载 .md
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
        <div class="flex items-center justify-between border-b border-slate-200 pb-3 shrink-0">
          <h3 class="text-[15px] font-semibold text-slate-900">
            {{ editingExistingType ? `编辑元本体：${typeForm.typeCode}` : '新建元本体' }}
          </h3>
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
                  <option v-for="d in industryDomains" :key="d.domainCode" :value="d.domainCode">
                    {{ d.domainCode }}（{{ d.domainName }}）
                  </option>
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

            <!-- Dynamic System Role View Config (Visual + JSON Dual Mode) -->
            <div class="rounded-[10px] border border-slate-200 bg-white overflow-hidden">
              <div class="px-3 py-2 bg-slate-50 border-b border-slate-200 flex items-center justify-between gap-2 text-[12px]">
                <div class="flex items-center gap-2 min-w-0">
                  <span class="font-semibold text-slate-800 whitespace-nowrap">系统角色视图投影</span>
                  <span class="text-[11px] text-slate-400 tabular">
                    {{ Object.keys(parsedModalRoleViewConfig).length }}/{{ systemRoles.length }} 角色
                  </span>
                </div>
                <div class="flex items-center gap-1.5 shrink-0">
                  <button
                    type="button"
                    class="bz-btn-ghost h-6 px-2 text-[11px] text-slate-500"
                    title="清空隔离配置，使全部系统角色默认可见"
                    @click="clearRoleViewRestrictions"
                  >
                    全员可见
                  </button>
                  <div class="bz-segmented text-[10.5px]">
                    <button
                      type="button"
                      class="bz-seg-btn px-2 py-0.5"
                      :class="{ active: roleConfigEditorMode === 'visual' }"
                      @click="roleConfigEditorMode = 'visual'"
                    >
                      可视化
                    </button>
                    <button
                      type="button"
                      class="bz-seg-btn px-2 py-0.5"
                      :class="{ active: roleConfigEditorMode === 'json' }"
                      @click="roleConfigEditorMode = 'json'"
                    >
                      JSON
                    </button>
                  </div>
                </div>
              </div>

              <div v-if="roleConfigEditorMode === 'visual'" class="p-3 space-y-2.5 text-[12px]">
                <div v-if="systemRoles.length === 0" class="text-[11.5px] text-slate-400 py-2 text-center">
                  暂无系统角色，请先在「系统管理 - 角色管理」中配置
                </div>
                <template v-else>
                  <!-- Role Toggle Chips -->
                  <div class="flex flex-wrap gap-1.5">
                    <div
                      v-for="r in systemRoles"
                      :key="r.roleCode"
                      class="inline-flex items-center gap-1.5 rounded-lg border px-2.5 py-1 transition cursor-pointer"
                      :class="
                        activeRoleConfigCode === r.roleCode
                          ? 'border-blue-400 bg-blue-50/80 text-blue-900'
                          : isModalRoleEnabled(r.roleCode)
                            ? 'border-slate-200 bg-white text-slate-800 hover:border-slate-300'
                            : 'border-slate-200 bg-slate-50 text-slate-400 hover:text-slate-600'
                      "
                      @click="focusModalRole(r.roleCode)"
                    >
                      <input
                        type="checkbox"
                        class="rounded border-slate-300 text-blue-700 cursor-pointer"
                        :checked="isModalRoleEnabled(r.roleCode)"
                        @click.stop
                        @change="toggleModalRoleEnabled(r.roleCode)"
                      />
                      <span class="text-[11.5px] font-medium">{{ r.roleName }}</span>
                    </div>
                  </div>

                  <!-- Active Role Fields & Actions Selector -->
                  <div
                    v-if="activeRoleConfigCode && isModalRoleEnabled(activeRoleConfigCode)"
                    class="rounded-lg border border-slate-200 bg-slate-50/70 p-2.5 space-y-2"
                  >
                    <div class="flex items-center justify-between gap-2 text-[11.5px]">
                      <span class="font-semibold text-slate-800">
                        {{ roleDisplayName(activeRoleConfigCode) }} 可见字段
                      </span>
                      <button
                        type="button"
                        class="text-[11px] text-blue-700 hover:underline"
                        @click="selectAllFieldsForModalRole(activeRoleConfigCode)"
                      >
                        全选字段
                      </button>
                    </div>
                    <div class="flex flex-wrap gap-1.5">
                      <label
                        v-for="f in parsedModalFields"
                        :key="f.key"
                        class="inline-flex items-center gap-1 rounded-md border px-2 py-0.5 text-[11px] cursor-pointer"
                        :class="
                          isFieldVisibleForModalRole(activeRoleConfigCode, f.key)
                            ? 'border-blue-200 bg-white text-slate-800'
                            : 'border-slate-200 bg-slate-100/70 text-slate-400'
                        "
                      >
                        <input
                          type="checkbox"
                          class="rounded border-slate-300 text-blue-700"
                          :checked="isFieldVisibleForModalRole(activeRoleConfigCode, f.key)"
                          @change="toggleFieldForModalRole(activeRoleConfigCode, f.key)"
                        />
                        <span>{{ f.label || f.key }}</span>
                      </label>
                    </div>

                    <div class="pt-1.5 border-t border-slate-200/80 space-y-1.5">
                      <span class="block text-[11.5px] font-semibold text-slate-800">授权动作</span>
                      <div class="flex flex-wrap gap-1.5">
                        <label
                          v-for="act in modalActionCandidates"
                          :key="act.code"
                          class="inline-flex items-center gap-1 rounded-md border px-2 py-0.5 text-[11px] cursor-pointer"
                          :class="
                            isActionEnabledForModalRole(activeRoleConfigCode, act.code)
                              ? 'border-blue-200 bg-white text-slate-800'
                              : 'border-slate-200 bg-slate-100/70 text-slate-400'
                          "
                        >
                          <input
                            type="checkbox"
                            class="rounded border-slate-300 text-blue-700"
                            :checked="isActionEnabledForModalRole(activeRoleConfigCode, act.code)"
                            @change="toggleActionForModalRole(activeRoleConfigCode, act.code)"
                          />
                          <span>{{ act.label }}</span>
                        </label>
                      </div>
                    </div>
                  </div>
                  <div
                    v-else-if="Object.keys(parsedModalRoleViewConfig).length === 0"
                    class="text-[11.5px] text-slate-500 bg-slate-50 rounded-lg px-3 py-2 border border-slate-200/80"
                  >
                    当前未限制角色，全部系统角色默认可见全部字段；勾选上方任意角色即可开启按角色差异化视图隔离。
                  </div>
                  <div
                    v-else
                    class="text-[11.5px] text-amber-700 bg-amber-50/70 rounded-lg px-3 py-2 border border-amber-200"
                  >
                    「{{ roleDisplayName(activeRoleConfigCode) }}」当前未勾选，该角色将看不到此元本体；勾选上方复选框即可为其开通视图。
                  </div>
                </template>
              </div>

              <div v-else class="p-2">
                <JsonCodeViewerEditor
                  v-model="typeForm.roleViewConfigText"
                  label="roleViewConfig JSON 对象"
                  accent="amber"
                  body-height-class="h-[190px] min-h-[190px]"
                />
              </div>
            </div>
          </div>

          <div class="lg:col-span-6 flex flex-col min-h-[360px]">
            <DialogFormPreview
              class="flex-1"
              mode="ontology"
              :ontology-data="modalLiveOntologyPreview.data"
              :system-roles="systemRoles"
              :active-role-code="activeRoleConfigCode || undefined"
              :parse-error="modalLiveOntologyPreview.error"
              compact
              @update:active-role-code="(rc) => { activeRoleConfigCode = rc }"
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
        <div class="flex items-center justify-between border-b border-slate-200 pb-3 shrink-0">
          <h3 class="text-[15px] font-semibold text-slate-900">
            {{ editingExistingLink ? `编辑关系：${linkForm.linkCode}` : '新建本体关系' }}
          </h3>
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
        <div class="flex flex-wrap items-center justify-between gap-2 border-b border-slate-200 pb-3 shrink-0">
          <div class="flex items-center gap-2 min-w-0">
            <h3 class="text-[15px] font-semibold text-slate-900 truncate">AI 语义路由试算</h3>
            <span v-if="agentCatalog?.summary" class="bz-tag font-mono text-[10.5px] shrink-0">
              {{ agentCatalog.summary.routingMode }}
            </span>
          </div>
          <div class="flex items-center gap-2 shrink-0">
            <div class="bz-segmented text-[11.5px]">
              <button type="button" class="bz-seg-btn px-2.5 py-1" :class="{ active: catalogViewMode === 'tester' }" @click="catalogViewMode = 'tester'">
                命中试算
              </button>
              <button type="button" class="bz-seg-btn px-2.5 py-1" :class="{ active: catalogViewMode === 'json' }" @click="catalogViewMode = 'json'">
                Catalog JSON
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

    <!-- =========================================================
         Modal 6: Create New Dynamic Form (Action Definition)
         ========================================================= -->
    <div
      v-if="actionModalOpen"
      class="fixed inset-0 z-50 flex items-center justify-center modal-scrim p-4"
      @click.self="actionModalOpen = false"
    >
      <div class="w-full max-w-6xl glass-modal p-5 space-y-4 max-h-[92vh] flex flex-col animate-in">
        <div class="flex items-center justify-between border-b border-slate-200 pb-3 shrink-0">
          <h3 class="text-[15px] font-semibold text-slate-900">新建动态表单</h3>
          <button type="button" class="bz-btn-ghost w-7 h-7 text-slate-400 hover:text-slate-700" @click="actionModalOpen = false">✕</button>
        </div>

        <div class="grid grid-cols-1 lg:grid-cols-12 gap-4 overflow-y-auto flex-1 pr-0.5">
          <div class="lg:col-span-6 space-y-3 text-[12px]">
            <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <label class="space-y-1">
                <span class="font-medium text-slate-700">动作编码（actionCode）*</span>
                <input
                  v-model="newActionForm.actionCode"
                  placeholder="例如 ACTION_WATER_REPAIR"
                  class="bz-input w-full px-3 py-1.5 font-mono uppercase"
                />
              </label>
              <label class="space-y-1">
                <span class="font-medium text-slate-700">表单名称（actionName）*</span>
                <input
                  v-model="newActionForm.actionName"
                  placeholder="例如 创建泵站应急抢修工单"
                  class="bz-input w-full px-3 py-1.5"
                />
              </label>
              <label class="space-y-1">
                <span class="font-medium text-slate-700">绑定元本体</span>
                <select v-model="newActionForm.targetObjectType" class="bz-input w-full px-3 py-1.5">
                  <option v-for="t in dbTypes" :key="t.typeCode" :value="t.typeCode">
                    {{ t.typeCode }}（{{ t.typeName }}）
                  </option>
                </select>
              </label>
              <label class="space-y-1">
                <span class="font-medium text-slate-700">写回适配模式</span>
                <select v-model="newActionForm.adapterMode" class="bz-input w-full px-3 py-1.5">
                  <option value="HOSTED_LEDGER">轻托管台账库 (HOSTED_LEDGER)</option>
                  <option value="HTTP_REST">外部 REST 接口 (HTTP_REST)</option>
                  <option value="MOCK_LEGACY">外部系统联调 (MOCK_LEGACY)</option>
                </select>
              </label>
            </div>

            <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <label class="space-y-1">
                <span class="font-medium text-slate-700">对话触发词（逗号分隔）</span>
                <input
                  v-model="newActionForm.triggerIntentsText"
                  placeholder="例如 抢修派单, 泵站报修"
                  class="bz-input w-full px-3 py-1.5"
                />
              </label>
              <label class="space-y-1">
                <span class="font-medium text-slate-700">业务场景描述</span>
                <input
                  v-model="newActionForm.sceneDescription"
                  placeholder="简述该表单适用的业务操作场景"
                  class="bz-input w-full px-3 py-1.5"
                />
              </label>
            </div>

            <!-- Bound Rules + L3 Process Options -->
            <div class="rounded-[10px] border border-slate-200 bg-slate-50/70 p-3 space-y-2.5">
              <div v-if="availableRules.length > 0" class="space-y-1.5">
                <span class="font-semibold text-slate-800 block">绑定强制规章（提交前 SpEL 校验）</span>
                <div class="flex flex-wrap gap-1.5">
                  <label
                    v-for="rule in availableRules"
                    :key="rule.ruleCode"
                    class="inline-flex items-center gap-1.5 rounded-md border px-2 py-1 text-[11px] cursor-pointer"
                    :class="
                      newActionForm.boundRuleCodes.includes(rule.ruleCode)
                        ? 'border-blue-300 bg-blue-50/70 text-slate-900'
                        : 'border-slate-200 bg-white text-slate-600'
                    "
                  >
                    <input
                      type="checkbox"
                      :checked="newActionForm.boundRuleCodes.includes(rule.ruleCode)"
                      @change="toggleStringListItem(newActionForm.boundRuleCodes, rule.ruleCode)"
                    />
                    <span class="font-mono">{{ rule.ruleCode }}</span>
                    <span class="text-slate-500">{{ rule.ruleName }}</span>
                  </label>
                </div>
              </div>

              <div v-if="systemRoles.length > 0" class="space-y-1.5 pt-1 border-t border-slate-200/80">
                <span class="font-semibold text-slate-800 block">SoD 职责分离禁止角色</span>
                <div class="flex flex-wrap gap-1.5">
                  <label
                    v-for="r in systemRoles"
                    :key="r.roleCode"
                    class="inline-flex items-center gap-1.5 rounded-md border px-2 py-0.5 text-[11px] cursor-pointer"
                    :class="
                      newActionForm.sodForbiddenRoles.includes(r.roleCode)
                        ? 'border-rose-300 bg-rose-50/70 text-rose-800'
                        : 'border-slate-200 bg-white text-slate-600'
                    "
                  >
                    <input
                      type="checkbox"
                      :checked="newActionForm.sodForbiddenRoles.includes(r.roleCode)"
                      @change="toggleStringListItem(newActionForm.sodForbiddenRoles, r.roleCode)"
                    />
                    <span>{{ r.roleName }}</span>
                  </label>
                </div>
              </div>

              <div class="flex flex-wrap items-center gap-4 pt-1 border-t border-slate-200/80 text-[11.5px] text-slate-700">
                <label class="inline-flex items-center gap-1.5 cursor-pointer">
                  <input v-model="newActionForm.greenChannelEnabled" type="checkbox" />
                  L3 绿通直通
                </label>
                <label class="inline-flex items-center gap-1.5 cursor-pointer">
                  <input v-model="newActionForm.parallelSpareLock" type="checkbox" />
                  L3 并联锁备件
                </label>
                <label class="inline-flex items-center gap-1.5 cursor-pointer">
                  <input v-model="newActionForm.abRoleTransfer" type="checkbox" />
                  L3 AB角转办
                </label>
              </div>
            </div>

            <JsonCodeViewerEditor
              v-model="newActionForm.formSchemaText"
              label="表单字段定义（formSchema JSON 对象）"
              body-height-class="h-[220px] min-h-[220px]"
            />
          </div>

          <div class="lg:col-span-6 flex flex-col min-h-[360px]">
            <DialogFormPreview
              class="flex-1"
              mode="action"
              :action-data="modalLiveActionPreview.data"
              :parse-error="modalLiveActionPreview.error"
              compact
            />
          </div>
        </div>

        <div class="flex justify-end gap-2 pt-3 border-t border-slate-200 shrink-0">
          <button type="button" class="bz-btn-secondary h-8 px-4 text-[12px]" @click="actionModalOpen = false">
            取消
          </button>
          <button
            type="button"
            class="bz-btn-primary h-8 px-4 text-[12px]"
            :disabled="savingSchema"
            @click="submitNewAction"
          >
            {{ savingSchema ? '创建中...' : '创建并保存' }}
          </button>
        </div>
      </div>
    </div>

    <!-- =========================================================
         Modal 7: Create New Simulation Strategy
         ========================================================= -->
    <div
      v-if="simModalOpen"
      class="fixed inset-0 z-50 flex items-center justify-center modal-scrim p-4"
      @click.self="simModalOpen = false"
    >
      <div class="w-full max-w-6xl glass-modal p-5 space-y-4 max-h-[92vh] flex flex-col animate-in">
        <div class="flex items-center justify-between border-b border-slate-200 pb-3 shrink-0">
          <h3 class="text-[15px] font-semibold text-slate-900">新建沙盘策略</h3>
          <button type="button" class="bz-btn-ghost w-7 h-7 text-slate-400 hover:text-slate-700" @click="simModalOpen = false">✕</button>
        </div>

        <div class="grid grid-cols-1 lg:grid-cols-12 gap-4 overflow-y-auto flex-1 pr-0.5">
          <div class="lg:col-span-6 space-y-3 text-[12px]">
            <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <label class="space-y-1">
                <span class="font-medium text-slate-700">沙盘编码（simCode）*</span>
                <input
                  v-model="newSimForm.simCode"
                  placeholder="例如 SIM_WATER_PUMP_BACKUP"
                  class="bz-input w-full px-3 py-1.5 font-mono uppercase"
                />
              </label>
              <label class="space-y-1">
                <span class="font-medium text-slate-700">沙盘名称（simName）*</span>
                <input
                  v-model="newSimForm.simName"
                  placeholder="例如 水务泵站掉压双方案比选沙盘"
                  class="bz-input w-full px-3 py-1.5"
                />
              </label>
              <label class="space-y-1">
                <span class="font-medium text-slate-700">所属行业域</span>
                <select v-model="newSimForm.industryDomain" class="bz-input w-full px-3 py-1.5">
                  <option v-for="d in industryDomains" :key="d.domainCode" :value="d.domainCode">
                    {{ d.domainCode }}（{{ d.domainName }}）
                  </option>
                </select>
              </label>
              <label class="space-y-1">
                <span class="font-medium text-slate-700">触发元本体</span>
                <select v-model="newSimForm.triggerObjectType" class="bz-input w-full px-3 py-1.5">
                  <option v-for="t in dbTypes" :key="t.typeCode" :value="t.typeCode">
                    {{ t.typeCode }}（{{ t.typeName }}）
                  </option>
                </select>
              </label>
            </div>

            <div class="flex items-end gap-2">
              <label class="space-y-1 flex-1">
                <span class="font-medium text-slate-700">默认联动动态表单</span>
                <select v-model="newSimForm.bindAction" class="bz-input w-full px-3 py-1.5">
                  <option v-for="a in actionSchemas" :key="a.actionCode" :value="a.actionCode">
                    {{ a.actionCode }}（{{ a.actionName }}）
                  </option>
                </select>
              </label>
              <button
                type="button"
                class="bz-btn-secondary h-8 px-3 text-[11.5px] shrink-0"
                @click="syncNewSimTemplate"
              >
                同步模板
              </button>
            </div>

            <JsonCodeViewerEditor
              v-model="newSimForm.strategyConfigText"
              label="双方案比选策略配置（strategyConfig JSON 对象）"
              body-height-class="h-[280px] min-h-[280px]"
            />
          </div>

          <div class="lg:col-span-6 flex flex-col min-h-[360px]">
            <DialogFormPreview
              class="flex-1"
              mode="simulation"
              :simulation-data="modalLiveSimPreview.data"
              :linked-action="linkedActionForNewSim"
              :parse-error="modalLiveSimPreview.error"
              compact
            />
          </div>
        </div>

        <div class="flex justify-end gap-2 pt-3 border-t border-slate-200 shrink-0">
          <button type="button" class="bz-btn-secondary h-8 px-4 text-[12px]" @click="simModalOpen = false">
            取消
          </button>
          <button
            type="button"
            class="bz-btn-primary h-8 px-4 text-[12px]"
            :disabled="savingSchema"
            @click="submitNewSim"
          >
            {{ savingSchema ? '创建中...' : '创建并保存' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, watch } from 'vue'
import { useRouter } from 'vue-router'
import http, { extractErrorMessage, extractIntercept, type ApiResponse } from '@/api/http'
import { useAuthStore, type IndustryDomainOption, type SystemRoleOption } from '@/stores/auth'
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
  roleViewConfig: Record<string, { visible?: boolean; visibleFields?: string[]; actions?: string[] }>
}

interface RuleOptionItem {
  ruleCode: string
  ruleName: string
  enforcementLevel?: string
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
const ontologySearch = ref('')
const ontologyFilter = ref<'all' | 'pending'>('all')
const selectedRoleFilter = ref('')
const inspectorOpen = ref(true)
const inspectorTab = ref<'detail' | 'preview'>('detail')
const templateMenuOpen = ref(false)
const linkSearch = ref('')
const actionSchemas = ref<ActionSchemaItem[]>([])
const simStrategies = ref<SimStrategyItem[]>([])
const systemRoles = ref<SystemRoleOption[]>([])
const industryDomains = ref<IndustryDomainOption[]>([])
const availableRules = ref<RuleOptionItem[]>([])

const semanticReadyCount = computed(() => dbTypes.value.filter((t) => isTypeSemanticReady(t)).length)

function isOntologyVisibleToRole(t: OntoType, roleCode: string): boolean {
  if (!roleCode) return true
  const cfg = t.roleViewConfig || {}
  const keys = Object.keys(cfg)
  if (keys.length === 0) return true
  const entry = cfg[roleCode]
  if (!entry) return false
  return entry.visible !== false
}

function visibleFieldCountForRole(t: OntoType, roleCode: string): number {
  const allFields = t.fieldSchema || []
  const cfg = t.roleViewConfig || {}
  if (Object.keys(cfg).length === 0) return allFields.length
  const entry = cfg[roleCode]
  if (!entry || entry.visible === false) return 0
  if (Array.isArray(entry.visibleFields)) {
    return allFields.filter((f) => entry.visibleFields!.includes(f.key)).length
  }
  return allFields.length
}

const filteredDbTypes = computed(() => {
  const q = ontologySearch.value.toLowerCase()
  return dbTypes.value.filter((t) => {
    if (selectedRoleFilter.value && !isOntologyVisibleToRole(t, selectedRoleFilter.value)) return false
    if (ontologyFilter.value === 'pending' && isTypeSemanticReady(t)) return false
    if (!q) return true
    return (
      t.typeName.toLowerCase().includes(q) ||
      t.typeCode.toLowerCase().includes(q) ||
      t.industryDomain.toLowerCase().includes(q) ||
      domainDisplayName(t.industryDomain).toLowerCase().includes(q) ||
      (t.aliases || []).some((al) => al.toLowerCase().includes(q))
    )
  })
})

const filteredLinkTypes = computed(() => {
  const q = linkSearch.value.toLowerCase()
  if (!q) return linkTypes.value
  return linkTypes.value.filter(
    (l) =>
      l.linkName.toLowerCase().includes(q) ||
      l.linkCode.toLowerCase().includes(q) ||
      l.sourceObjectType.toLowerCase().includes(q) ||
      l.targetObjectType.toLowerCase().includes(q)
  )
})

const selectedPreviewOnto = computed<OntoType | null>(() => {
  return (
    filteredDbTypes.value.find((t) => t.typeCode === previewTypeCode.value) ||
    filteredDbTypes.value[0] ||
    (selectedRoleFilter.value ? null : dbTypes.value.find((t) => t.typeCode === previewTypeCode.value) || dbTypes.value[0] || null)
  )
})

const roleNameMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = {}
  for (const r of systemRoles.value) {
    map[r.roleCode] = r.roleName
  }
  return map
})

function roleDisplayName(code: string): string {
  return roleNameMap.value[code] || code
}

const domainNameMap = computed<Record<string, string>>(() => {
  const map: Record<string, string> = { ...auth.domainLabelMap }
  for (const d of industryDomains.value) {
    map[d.domainCode] = d.domainName
  }
  return map
})

function domainDisplayName(code: string): string {
  return domainNameMap.value[code] || code
}

function selectOntologyRow(typeCode: string) {
  previewTypeCode.value = typeCode
  if (!inspectorOpen.value) {
    inspectorOpen.value = true
  }
}

function jumpToSemanticCheck() {
  tab.value = 'ontology'
  ontologyFilter.value = semanticReadyCount.value < dbTypes.value.length ? 'pending' : 'all'
}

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
const roleConfigEditorMode = ref<'visual' | 'json'>('visual')
const activeRoleConfigCode = ref('')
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

const parsedModalFields = computed<OntoFieldSchema[]>(() => {
  try {
    const parsed = JSON.parse(typeForm.fieldSchemaText || '[]')
    return Array.isArray(parsed) ? parsed.filter((f) => f && f.key) : []
  } catch {
    return []
  }
})

const parsedModalRoleViewConfig = computed<Record<string, { visible?: boolean; visibleFields?: string[]; actions?: string[] }>>(() => {
  try {
    const parsed = JSON.parse(typeForm.roleViewConfigText || '{}')
    return parsed && typeof parsed === 'object' && !Array.isArray(parsed) ? parsed : {}
  } catch {
    return {}
  }
})

const modalActionCandidates = computed(() => {
  const list: { code: string; label: string }[] = []
  const seen = new Set<string>()
  for (const a of actionSchemas.value) {
    if (a.actionCode && !seen.has(a.actionCode)) {
      seen.add(a.actionCode)
      list.push({ code: a.actionCode, label: a.actionName || a.actionCode })
    }
  }
  for (const builtIn of [
    { code: 'ACTION_PHOTO_LEDGER', label: '拍照轻托管建单' },
    { code: 'ACTION_EXP_SAVE', label: '沉淀老师傅经验' },
    { code: 'ACTION_GROUP_SUPERVISE', label: '集团督办催办' },
    { code: 'ACTION_AUDIT_REPLAY', label: '审计账本复盘' }
  ]) {
    if (!seen.has(builtIn.code)) {
      seen.add(builtIn.code)
      list.push(builtIn)
    }
  }
  return list
})

function updateModalRoleViewConfig(next: Record<string, { visible?: boolean; visibleFields?: string[]; actions?: string[] }>) {
  typeForm.roleViewConfigText = JSON.stringify(next, null, 2)
}

function isModalRoleEnabled(roleCode: string): boolean {
  const cfg = parsedModalRoleViewConfig.value
  const entry = cfg[roleCode]
  return Boolean(entry && entry.visible !== false)
}

function focusModalRole(roleCode: string) {
  activeRoleConfigCode.value = roleCode
}

function toggleModalRoleEnabled(roleCode: string) {
  const next = { ...parsedModalRoleViewConfig.value }
  if (isModalRoleEnabled(roleCode)) {
    delete next[roleCode]
  } else {
    const allKeys = parsedModalFields.value.map((f) => f.key)
    const roleMeta = systemRoles.value.find((r) => r.roleCode === roleCode)
    const defaultActs = (roleMeta?.defaultActions || []).filter((a) => a !== 'ALL').slice(0, 2)
    next[roleCode] = {
      visibleFields: allKeys,
      actions: defaultActs
    }
  }
  activeRoleConfigCode.value = roleCode
  updateModalRoleViewConfig(next)
}

function clearRoleViewRestrictions() {
  updateModalRoleViewConfig({})
  auth.showToast('已清空角色视图隔离，全部系统角色默认可见全部字段', 'info')
}

function isFieldVisibleForModalRole(roleCode: string, fieldKey: string): boolean {
  const entry = parsedModalRoleViewConfig.value[roleCode]
  if (!entry) return false
  return Array.isArray(entry.visibleFields) ? entry.visibleFields.includes(fieldKey) : true
}

function toggleFieldForModalRole(roleCode: string, fieldKey: string) {
  const next = { ...parsedModalRoleViewConfig.value }
  const current = next[roleCode] || { visibleFields: [], actions: [] }
  const fields = Array.isArray(current.visibleFields) ? [...current.visibleFields] : []
  const idx = fields.indexOf(fieldKey)
  if (idx >= 0) fields.splice(idx, 1)
  else fields.push(fieldKey)
  next[roleCode] = { ...current, visibleFields: fields }
  updateModalRoleViewConfig(next)
}

function selectAllFieldsForModalRole(roleCode: string) {
  const next = { ...parsedModalRoleViewConfig.value }
  const current = next[roleCode] || { visibleFields: [], actions: [] }
  next[roleCode] = { ...current, visibleFields: parsedModalFields.value.map((f) => f.key) }
  updateModalRoleViewConfig(next)
}

function isActionEnabledForModalRole(roleCode: string, actionCode: string): boolean {
  const entry = parsedModalRoleViewConfig.value[roleCode]
  return Boolean(entry && Array.isArray(entry.actions) && entry.actions.includes(actionCode))
}

function toggleActionForModalRole(roleCode: string, actionCode: string) {
  const next = { ...parsedModalRoleViewConfig.value }
  const current = next[roleCode] || { visibleFields: [], actions: [] }
  const acts = Array.isArray(current.actions) ? [...current.actions] : []
  const idx = acts.indexOf(actionCode)
  if (idx >= 0) acts.splice(idx, 1)
  else acts.push(actionCode)
  next[roleCode] = { ...current, actions: acts }
  updateModalRoleViewConfig(next)
}

function toggleStringListItem(arr: string[], val: string) {
  const idx = arr.indexOf(val)
  if (idx >= 0) arr.splice(idx, 1)
  else arr.push(val)
}

// Create Action Schema Modal
const actionModalOpen = ref(false)
const newActionForm = reactive({
  actionCode: '',
  actionName: '',
  targetObjectType: 'Incident',
  adapterMode: 'HOSTED_LEDGER',
  sceneDescription: '',
  triggerIntentsText: '',
  boundRuleCodes: [] as string[],
  sodForbiddenRoles: [] as string[],
  greenChannelEnabled: false,
  parallelSpareLock: false,
  abRoleTransfer: false,
  formSchemaText: '{}'
})

const modalLiveActionPreview = computed(() => {
  let formSchema: { fields?: { name?: string; key?: string; label?: string; required?: boolean }[] } = { fields: [] }
  let err: string | null = null
  try {
    formSchema = JSON.parse(newActionForm.formSchemaText || '{}')
  } catch {
    err = 'formSchema JSON 尚未闭合'
  }
  const triggerIntents = newActionForm.triggerIntentsText
    .split(/[,，、;；]/)
    .map((s) => s.trim())
    .filter(Boolean)
  return {
    data: {
      actionCode: newActionForm.actionCode.trim().toUpperCase() || 'ACTION_NEW_FORM',
      actionName: newActionForm.actionName.trim() || '新建动态表单',
      targetObjectType: newActionForm.targetObjectType,
      adapterMode: newActionForm.adapterMode,
      sceneDescription: newActionForm.sceneDescription.trim(),
      triggerIntents,
      formSchema,
      boundRuleCodes: [...newActionForm.boundRuleCodes],
      processRuleConfig: {
        greenChannelEnabled: newActionForm.greenChannelEnabled,
        parallelSpareLock: newActionForm.parallelSpareLock,
        abRoleTransfer: newActionForm.abRoleTransfer
      },
      sodForbiddenRoles: [...newActionForm.sodForbiddenRoles]
    } as ActionPreviewInput,
    error: err
  }
})

// Create Simulation Strategy Modal
const simModalOpen = ref(false)
const newSimForm = reactive({
  simCode: '',
  simName: '',
  industryDomain: 'TRANSIT',
  triggerObjectType: 'Incident',
  bindAction: 'ACTION_DISPATCH_WORKORDER',
  strategyConfigText: '{}'
})

const modalLiveSimPreview = computed(() => {
  let strategyConfig: SimulationPreviewInput['strategyConfig'] = { plans: [] }
  let err: string | null = null
  try {
    strategyConfig = JSON.parse(newSimForm.strategyConfigText || '{}')
  } catch {
    err = 'strategyConfig JSON 尚未闭合'
  }
  return {
    data: {
      simCode: newSimForm.simCode.trim().toUpperCase() || 'SIM_NEW_STRATEGY',
      simName: newSimForm.simName.trim() || '新建沙盘策略',
      industryDomain: newSimForm.industryDomain,
      triggerObjectType: newSimForm.triggerObjectType,
      strategyConfig
    } as SimulationPreviewInput,
    error: err
  }
})

const linkedActionForNewSim = computed<ActionPreviewInput | null>(() => {
  return actionSchemas.value.find((a) => a.actionCode === newSimForm.bindAction) || actionSchemas.value[0] || null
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

const selectedPreviewType = computed<OntologyPreviewInput | null>(() => selectedPreviewOnto.value)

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
    const [connRes, typesRes, linksRes, schemaRes, simRes, rolesRes, domainsRes, rulesRes] = await Promise.all([
      http.get<ApiResponse<{
        externalConnectors: ExternalConnector[]
        hostedModels: HostedModel[]
        summary: { hostedInstanceCount: number }
      }>>('/ontology/connectors'),
      http.get<ApiResponse<OntoType[]>>('/ontology/types'),
      http.get<ApiResponse<OntoLinkType[]>>('/ontology/links'),
      http.get<ApiResponse<ActionSchemaItem[]>>('/ontology/schemas'),
      http.get<ApiResponse<SimStrategyItem[]>>('/ontology/simulations'),
      http.get<ApiResponse<SystemRoleOption[]>>('/iam/roles/options'),
      http.get<ApiResponse<{ items?: IndustryDomainOption[]; labelMap?: Record<string, string> }>>('/iam/domains/options'),
      http.get<ApiResponse<RuleOptionItem[]>>('/rules')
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
    systemRoles.value = rolesRes.data.data || []
    availableRules.value = rulesRes.data.data || []
    if (Array.isArray(domainsRes.data.data?.items) && domainsRes.data.data.items.length > 0) {
      industryDomains.value = domainsRes.data.data.items
      auth.industryDomains = domainsRes.data.data.items
    } else if (auth.industryDomains.length > 0) {
      industryDomains.value = auth.industryDomains
    }
    if (domainsRes.data.data?.labelMap) {
      auth.domainLabelMap = { ...auth.domainLabelMap, ...domainsRes.data.data.labelMap }
    }
    if (selectedRoleFilter.value && !systemRoles.value.some((r) => r.roleCode === selectedRoleFilter.value)) {
      selectedRoleFilter.value = ''
    }

    if (!selectedCode.value && actionSchemas.value.length > 0) {
      selectSchema('action', actionSchemas.value[0].actionCode)
    } else if (selectedKind.value === 'action' && selectedCode.value && !actionSchemas.value.some((a) => a.actionCode === selectedCode.value)) {
      if (actionSchemas.value.length > 0) selectSchema('action', actionSchemas.value[0].actionCode)
      else if (simStrategies.value.length > 0) selectSchema('sim', simStrategies.value[0].simCode)
      else {
        selectedCode.value = ''
        editorJson.value = ''
      }
    } else if (selectedKind.value === 'sim' && selectedCode.value && !simStrategies.value.some((s) => s.simCode === selectedCode.value)) {
      if (simStrategies.value.length > 0) selectSchema('sim', simStrategies.value[0].simCode)
      else if (actionSchemas.value.length > 0) selectSchema('action', actionSchemas.value[0].actionCode)
      else {
        selectedCode.value = ''
        editorJson.value = ''
      }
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
  inspectorOpen.value = true
  inspectorTab.value = 'preview'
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
  roleConfigEditorMode.value = 'visual'
  typeForm.typeCode = ''
  typeForm.typeName = ''
  typeForm.industryDomain =
    industryDomains.value.find((d) => d.domainCode === 'WATER')?.domainCode ||
    industryDomains.value[0]?.domainCode ||
    'GENERAL'
  typeForm.adapterMode = 'HOSTED_LEDGER'
  typeForm.sceneDescription = '用于查询加压泵站机组出口水压、运行状态与备用泵待命情况。当员工询问泵站掉压、备用泵切换或机组状态时命中本本体。'
  typeForm.aliasesText = '水泵, 加压泵, 泵站机组, 备用泵, 水压'
  const starterFields = [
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
  ]
  typeForm.fieldSchemaText = JSON.stringify(starterFields, null, 2)

  // 动态根据系统角色表生成初始角色视图配置，彻底告别原型硬编码 4 角色
  const allKeys = starterFields.map((f) => f.key)
  const dynamicRoleView: Record<string, { visibleFields: string[]; actions: string[] }> = {}
  for (const r of systemRoles.value) {
    const isAdmin = r.roleCategory === 'ADMIN' || r.roleCode === 'CONFIG_ADMIN'
    const isSupervisor = r.roleCategory === 'SUPERVISOR' || Boolean(r.sodReadonly)
    const defaultActs = (r.defaultActions || []).filter((a) => a !== 'ALL').slice(0, 2)
    dynamicRoleView[r.roleCode] = {
      visibleFields: isAdmin ? [...allKeys] : isSupervisor ? allKeys.slice(0, 3) : [...allKeys],
      actions: isAdmin ? [actionSchemas.value[0]?.actionCode || 'ACTION_DISPATCH_WORKORDER'] : defaultActs
    }
  }
  typeForm.roleViewConfigText = JSON.stringify(dynamicRoleView, null, 2)
  activeRoleConfigCode.value = selectedRoleFilter.value || systemRoles.value[0]?.roleCode || ''
  typeModalOpen.value = true
}

function openEditTypeModal(t: OntoType) {
  editingExistingType.value = true
  roleConfigEditorMode.value = 'visual'
  typeForm.typeCode = t.typeCode
  typeForm.typeName = t.typeName
  typeForm.industryDomain = t.industryDomain
  typeForm.adapterMode = t.adapterMode
  typeForm.sceneDescription = t.sceneDescription || ''
  typeForm.aliasesText = (t.aliases || []).join(', ')
  typeForm.fieldSchemaText = JSON.stringify(t.fieldSchema || [], null, 2)
  typeForm.roleViewConfigText = JSON.stringify(t.roleViewConfig || {}, null, 2)
  const configuredKeys = Object.keys(t.roleViewConfig || {})
  activeRoleConfigCode.value =
    selectedRoleFilter.value ||
    configuredKeys.find((k) => systemRoles.value.some((r) => r.roleCode === k)) ||
    systemRoles.value[0]?.roleCode ||
    configuredKeys[0] ||
    ''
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
    else auth.showToast(extractErrorMessage(err, '保存配置失败'), 'danger')
  } finally {
    savingSchema.value = false
  }
}

// ---------- Tab 4: Create / Delete Dynamic Form & Simulation Strategy ----------

function openCreateActionModal() {
  newActionForm.actionCode = ''
  newActionForm.actionName = ''
  newActionForm.targetObjectType = dbTypes.value[0]?.typeCode || 'Incident'
  newActionForm.adapterMode = 'HOSTED_LEDGER'
  newActionForm.sceneDescription = ''
  newActionForm.triggerIntentsText = '新建工单, 派工处理'
  newActionForm.boundRuleCodes = []
  newActionForm.sodForbiddenRoles = systemRoles.value.filter((r) => r.sodReadonly).map((r) => r.roleCode)
  newActionForm.greenChannelEnabled = false
  newActionForm.parallelSpareLock = false
  newActionForm.abRoleTransfer = false
  newActionForm.formSchemaText = JSON.stringify(
    {
      fields: [
        { name: 'incidentCode', label: '关联事件编号', required: true },
        { name: 'assetCode', label: '目标设备/资产', required: true },
        { name: 'assigneeCode', label: '处置责任人', required: true },
        { name: 'remark', label: '处置说明', required: false }
      ]
    },
    null,
    2
  )
  actionModalOpen.value = true
}

async function submitNewAction() {
  const code = newActionForm.actionCode.trim().toUpperCase()
  const name = newActionForm.actionName.trim()
  if (!code || !name) {
    auth.showToast('请填写动作编码与表单名称', 'amber')
    return
  }
  let formSchema: Record<string, unknown>
  try {
    formSchema = JSON.parse(newActionForm.formSchemaText || '{}')
  } catch {
    auth.showToast('formSchema 不是合法 JSON 对象，请检查格式', 'danger')
    return
  }
  const triggerIntents = newActionForm.triggerIntentsText
    .split(/[,，、;；]/)
    .map((s) => s.trim())
    .filter(Boolean)

  savingSchema.value = true
  try {
    await http.post('/ontology/schemas', {
      actionCode: code,
      actionName: name,
      targetObjectType: newActionForm.targetObjectType,
      adapterMode: newActionForm.adapterMode,
      sceneDescription: newActionForm.sceneDescription.trim(),
      triggerIntents,
      formSchema,
      boundRuleCodes: newActionForm.boundRuleCodes,
      processRuleConfig: {
        greenChannelEnabled: newActionForm.greenChannelEnabled,
        parallelSpareLock: newActionForm.parallelSpareLock,
        abRoleTransfer: newActionForm.abRoleTransfer
      },
      sodForbiddenRoles: newActionForm.sodForbiddenRoles
    })
    actionModalOpen.value = false
    await loadAll()
    selectSchema('action', code)
    auth.showToast(`动态表单 [${name}] 已创建并写入 PostgreSQL！`, 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast(extractErrorMessage(err, '创建动态表单失败'), 'danger')
  } finally {
    savingSchema.value = false
  }
}

function buildStarterSimStrategy(simCode: string, triggerObject: string, bindAction: string) {
  return {
    simCode: simCode || 'SIM_NEW_STRATEGY',
    triggerObject: triggerObject || 'Incident',
    plans: [
      {
        planId: 'PLAN_A',
        title: '方案 A：调配同区域达标备用资源应急顶班',
        resourceQuery: { objectType: 'Asset', filter: "status == 'STANDBY'" },
        metrics: [
          { label: '预计延误', expr: '0', unit: '分钟' },
          { label: '受影响范围', expr: '0', unit: '人' },
          { label: '额外成本', expr: '120', unit: '元' }
        ],
        checkRules: availableRules.value[0]?.ruleCode ? [availableRules.value[0].ruleCode] : [],
        bindAction: bindAction || 'ACTION_DISPATCH_WORKORDER'
      },
      {
        planId: 'PLAN_B',
        title: '方案 B：降级保供等待抢修班组处置',
        metrics: [
          { label: '预计延误', expr: '15', unit: '分钟' },
          { label: '受影响范围', expr: '30', unit: '人' },
          { label: '额外成本', expr: '0', unit: '元' }
        ],
        checkRules: [],
        bindAction: bindAction || 'ACTION_DISPATCH_WORKORDER'
      }
    ]
  }
}

function syncNewSimTemplate() {
  const code = newSimForm.simCode.trim().toUpperCase() || 'SIM_NEW_STRATEGY'
  newSimForm.strategyConfigText = JSON.stringify(
    buildStarterSimStrategy(code, newSimForm.triggerObjectType, newSimForm.bindAction),
    null,
    2
  )
}

function openCreateSimModal() {
  newSimForm.simCode = ''
  newSimForm.simName = ''
  newSimForm.industryDomain =
    industryDomains.value.find((d) => d.domainCode === 'TRANSIT')?.domainCode ||
    industryDomains.value[0]?.domainCode ||
    'GENERAL'
  newSimForm.triggerObjectType = dbTypes.value[0]?.typeCode || 'Incident'
  newSimForm.bindAction = actionSchemas.value[0]?.actionCode || 'ACTION_DISPATCH_WORKORDER'
  syncNewSimTemplate()
  simModalOpen.value = true
}

async function submitNewSim() {
  const code = newSimForm.simCode.trim().toUpperCase()
  const name = newSimForm.simName.trim()
  if (!code || !name) {
    auth.showToast('请填写沙盘编码与策略名称', 'amber')
    return
  }
  let strategyConfig: Record<string, unknown>
  try {
    strategyConfig = JSON.parse(newSimForm.strategyConfigText || '{}')
  } catch {
    auth.showToast('strategyConfig 不是合法 JSON 对象，请检查格式', 'danger')
    return
  }
  if (!strategyConfig.simCode || strategyConfig.simCode === 'SIM_NEW_STRATEGY') {
    strategyConfig = { ...strategyConfig, simCode: code }
  }
  savingSchema.value = true
  try {
    await http.post('/ontology/simulations', {
      simCode: code,
      simName: name,
      industryDomain: newSimForm.industryDomain,
      triggerObjectType: newSimForm.triggerObjectType,
      strategyConfig
    })
    simModalOpen.value = false
    await loadAll()
    selectSchema('sim', code)
    auth.showToast(`沙盘策略 [${name}] 已创建并写入 PostgreSQL！`, 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast(extractErrorMessage(err, '创建沙盘策略失败'), 'danger')
  } finally {
    savingSchema.value = false
  }
}

async function deleteCurrentSchema() {
  if (!selectedCode.value) return
  const label = selectedKind.value === 'action' ? '动态表单' : '沙盘策略'
  if (!window.confirm(`确认删除${label}「${selectedCode.value}」？该操作不可撤销。`)) return
  const codeToDelete = selectedCode.value
  savingSchema.value = true
  try {
    if (selectedKind.value === 'action') {
      await http.delete(`/ontology/schemas/${encodeURIComponent(codeToDelete)}`)
    } else {
      await http.delete(`/ontology/simulations/${encodeURIComponent(codeToDelete)}`)
    }
    selectedCode.value = ''
    await loadAll()
    auth.showToast(`已删除${label} [${codeToDelete}]`, 'info')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast(extractErrorMessage(err, `删除${label}失败`), 'danger')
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
