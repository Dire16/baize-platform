<template>
  <div class="grid grid-cols-1 lg:grid-cols-12 gap-3 flex-1 min-h-0">
    <!-- LEFT: 授权范围内事件 + 业务知识库授权状态 -->
    <section class="lg:col-span-3 glass-panel p-3.5 flex flex-col min-h-0">
      <div class="flex items-center justify-between pb-2.5 shrink-0">
        <div>
          <h2 class="text-[14px] font-semibold text-slate-900">
            {{ auth.currentUser?.roleCode === 'FIELD_MECHANIC' ? '分派给我的工单' : '授权范围内事件' }}
          </h2>
          <p class="text-[11.5px] text-slate-500">点击自动预分析与双方案比选</p>
        </div>
        <span class="text-[11.5px] font-semibold tabular px-2.5 py-0.5 rounded-full bg-blue-50 text-blue-700">
          {{ filteredIncidents.length }}
        </span>
      </div>

      <div class="flex-1 overflow-y-auto space-y-2.5 pr-0.5">
        <div
          v-if="filteredIncidents.length === 0"
          class="rounded-[16px] bg-white/60 border border-dashed border-slate-300 p-4 text-center text-[12px] text-slate-500"
        >
          当前场景与岗位权限范围内暂无可见工单。<br />
          可切换上方场景或角色查看其他场站数据。
        </div>

        <div
          v-for="inc in filteredIncidents"
          :key="inc.instanceCode"
          class="glass-card glass-card-hover p-3 cursor-pointer"
          :class="anchoredCode === inc.instanceCode ? 'ring-2 ring-blue-500/40 bg-white/95' : ''"
          @click="anchorIncidentAndAnalyze(inc)"
        >
          <div class="flex items-center justify-between gap-2 mb-1">
            <span class="font-semibold text-[13px] text-slate-900">
              {{ inc.properties.assetCode || inc.instanceCode }}
            </span>
            <span class="text-[11px] font-medium px-2 py-0.5 rounded-full border" :class="statusBadgeClass(inc.status)">
              {{ statusLabel(inc.status) }}
            </span>
          </div>
          <div class="text-[12px] text-slate-600 line-clamp-2 mb-2">{{ inc.title }}</div>
          <div class="flex items-center justify-between text-[11px] text-slate-400">
            <span>{{ inc.depotName }}</span>
            <span class="text-blue-600 font-medium">沙盘处置 →</span>
          </div>
        </div>
      </div>

      <!-- 业务知识库授权状态 -->
      <div class="pt-3 mt-2 border-t border-slate-200/70 space-y-1.5 shrink-0">
        <div class="flex items-center justify-between">
          <span class="text-[11px] font-semibold text-slate-400">业务知识库授权状态</span>
          <button type="button" class="text-[11px] text-blue-600 hover:underline" @click="router.push('/knowledge')">
            管理 →
          </button>
        </div>
        <div class="space-y-1 max-h-[132px] overflow-y-auto pr-0.5">
          <div
            v-for="kb in kbCatalog"
            :key="kb.kbId"
            class="px-2.5 py-1.5 rounded-[10px] text-[11px] flex items-center justify-between gap-1.5"
            :class="
              kb.authorized
                ? 'bg-white/80 border border-white text-slate-700'
                : 'bg-slate-100/70 border border-slate-200/60 text-slate-400'
            "
          >
            <span class="truncate flex items-center gap-1.5">
              <span
                class="w-1.5 h-1.5 rounded-full shrink-0"
                :class="kb.authorized ? (kb.docType === 'RULES' ? 'bg-orange-500' : 'bg-blue-500') : 'bg-slate-300'"
              ></span>
              <span class="truncate">{{ kb.kbName }}</span>
            </span>
            <span v-if="kb.authorized && kb.docType === 'RULES'" class="text-[10px] font-bold text-orange-600 shrink-0">
              ⚖️Rules
            </span>
            <span v-else-if="kb.authorized" class="text-[10px] text-blue-600 shrink-0">SOP</span>
            <span v-else class="text-[10px] text-slate-400 shrink-0">🔒未授权</span>
          </div>
        </div>
      </div>
    </section>

    <!-- CENTER: 白泽 · 权限感知协同助手 -->
    <section class="lg:col-span-6 glass-panel p-4 flex flex-col min-h-0">
      <div class="pb-3 border-b border-slate-200/70 space-y-2.5 shrink-0">
        <div class="flex items-center justify-between gap-2 flex-wrap">
          <div class="flex items-center gap-2">
            <span class="w-2.5 h-2.5 rounded-full bg-gradient-to-tr from-blue-600 to-sky-400 shadow-sm shadow-blue-400/50"></span>
            <h2 class="text-[14.5px] font-semibold text-slate-900">白泽 · 权限感知协同助手</h2>
            <button
              type="button"
              class="text-[10.5px] px-2.5 py-0.5 rounded-full border font-medium transition flex items-center gap-1"
              :class="
                llmStatus.configured
                  ? 'bg-emerald-50 text-emerald-700 border-emerald-200 hover:bg-emerald-100'
                  : 'bg-amber-50 text-amber-700 border-amber-200'
              "
              title="点击实时 Ping 公司大模型连通性"
              @click="pingLlmNow"
            >
              <span class="w-1.5 h-1.5 rounded-full" :class="llmStatus.configured ? 'bg-emerald-500' : 'bg-amber-500'"></span>
              <span>{{ llmStatus.configured ? `公司模型 ${llmStatus.fastModel} 在线` : '离线兜底模式' }}</span>
            </button>
          </div>
          <div
            v-if="anchoredIncident"
            class="glass-pill px-2.5 py-1 text-[11.5px] text-blue-700 flex items-center gap-1.5"
          >
            <span>已锚定：<strong>{{ anchoredIncident.properties.assetCode || anchoredIncident.instanceCode }}</strong></span>
            <button type="button" class="hover:text-blue-900" @click="anchoredCode = null">✕</button>
          </div>
          <span v-else class="text-[11.5px] text-slate-400">配置化沙盘 · 规章 Rules · 动态表单</span>
        </div>

        <!-- Role-Specific Quick Prompts -->
        <div class="flex flex-wrap gap-1.5">
          <button
            v-for="q in quickPrompts"
            :key="q.label"
            type="button"
            class="px-3 py-1 rounded-full text-[11.5px] font-medium transition"
            :class="
              q.danger
                ? 'bg-red-50/85 text-red-700 border border-red-200/80 hover:bg-red-100/80'
                : q.rule
                  ? 'bg-orange-50/90 text-orange-800 border border-orange-200/90 hover:bg-orange-100/80'
                  : 'bg-white/85 text-slate-700 border border-white hover:border-blue-300 hover:text-blue-700 shadow-sm'
            "
            @click="handlePromptClick(q)"
          >
            {{ q.label }}
          </button>
        </div>
      </div>

      <!-- Chat Stream -->
      <div ref="chatContainer" class="flex-1 overflow-y-auto py-3.5 space-y-3.5 pr-1">
        <template v-for="m in messages" :key="m.id">
          <!-- User Bubble -->
          <div v-if="m.sender === 'user'" class="flex justify-end animate-in">
            <div class="max-w-[82%] rounded-[18px] rounded-tr-[6px] bg-gradient-to-br from-[#0071E3] to-[#2563EB] text-white px-4 py-2.5 text-[13px] shadow-md shadow-blue-500/15">
              {{ m.text }}
            </div>
          </div>

          <!-- Blocked Red Card (real backend 403) -->
          <div v-else-if="m.blockedCard" class="animate-in glass-danger p-4 space-y-2.5">
            <div class="flex items-center justify-between gap-2">
              <div class="flex items-center gap-2 text-red-700 font-semibold text-[13.5px]">
                <svg class="w-4 h-4 shrink-0" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2.2">
                  <path stroke-linecap="round" stroke-linejoin="round" d="M18.364 18.364A9 9 0 005.636 5.636m12.728 12.728A9 9 0 015.636 5.636m12.728 12.728L5.636 5.636" />
                </svg>
                <span>权限引擎硬拦截 · 拒绝执行</span>
              </div>
              <span class="text-[11px] font-mono font-semibold px-2 py-0.5 rounded-full bg-red-100 text-red-800">
                {{ m.blockedCard.policyCode }}
              </span>
            </div>
            <p class="text-[12.5px] text-slate-700">{{ m.blockedCard.reason }}</p>
            <div class="rounded-[12px] bg-white/75 border border-red-200/60 px-3 py-2 text-[11.5px] text-slate-600 flex flex-wrap items-center justify-between gap-2">
              <span>拦截防线：{{ m.blockedCard.detail }}</span>
              <span class="font-mono text-red-700 font-medium">已记入安全审计 {{ m.blockedCard.auditId }}</span>
            </div>
          </div>

          <!-- Assistant Rich Card -->
          <div v-else class="animate-in space-y-2.5 max-w-[98%]">
            <div class="glass-card p-3.5 text-[13px] text-slate-800 space-y-2.5">
              <div class="whitespace-pre-wrap leading-relaxed" v-html="m.text"></div>
              <div v-if="m.llmMeta" class="flex flex-wrap items-center gap-2 pt-1 border-t border-slate-100 text-[10.5px] text-slate-400 font-mono">
                <span class="px-2 py-0.5 rounded-full bg-blue-50 text-blue-700 font-semibold">
                  🤖 {{ m.llmMeta.model }}
                </span>
                <span>耗时 {{ m.llmMeta.elapsedMs }}ms</span>
                <span v-if="m.llmMeta.totalTokens">Tokens {{ m.llmMeta.totalTokens }}</span>
                <span v-if="m.llmMeta.traceId">审计 {{ m.llmMeta.traceId }}</span>
              </div>

              <!-- 老师傅实战经验提示 -->
              <div
                v-if="m.veteranExp"
                class="rounded-[14px] bg-gradient-to-r from-indigo-50/90 via-blue-50/75 to-white/90 border border-indigo-200/80 p-3 space-y-1"
              >
                <div class="flex flex-wrap items-center justify-between gap-2">
                  <span class="text-[11.5px] font-semibold text-indigo-800">
                    👨‍🔧 老师傅实战经验提示（已挂载至本体节点）
                  </span>
                  <span class="text-[10.5px] px-2 py-0.5 rounded-full bg-white/90 border border-indigo-200/80 text-indigo-700 font-medium">
                    {{ m.veteranExp.author }} · 复用 {{ m.veteranExp.reuseCount }} 次
                  </span>
                </div>
                <p class="text-[12px] text-slate-700 leading-relaxed">{{ m.veteranExp.tip }}</p>
                <div class="text-[11px] text-indigo-600 font-medium">✨ 实战成效：{{ m.veteranExp.savedDesc }}</div>
              </div>

              <!-- 自主路由知识库 & 强制 RULES -->
              <div
                v-if="m.kbRoute"
                class="space-y-2"
                :class="m.kbRoute.kind === 'RULES' ? 'glass-rule p-3.5' : 'rounded-[14px] bg-blue-50/70 border border-blue-200/75 p-3'"
              >
                <div class="flex flex-wrap items-center justify-between gap-2">
                  <div class="flex items-center gap-2">
                    <span v-if="m.kbRoute.kind === 'RULES'" class="rule-badge">⚖️ 必须遵守 · 规章 RULES</span>
                    <span v-else class="text-[11px] font-semibold px-2 py-0.5 rounded-full bg-blue-100 text-blue-700">
                      📘 参考业务知识
                    </span>
                    <span class="text-[12px] font-semibold text-slate-800">自主路由命中：{{ m.kbRoute.kbName }}</span>
                  </div>
                </div>
                <div
                  v-for="r in m.kbRoute.rules"
                  :key="r.code"
                  class="rounded-[12px] bg-white/90 border p-2.5 space-y-1"
                  :class="m.kbRoute.kind === 'RULES' ? 'border-orange-200/90' : 'border-blue-200/70'"
                >
                  <div class="flex items-center gap-1.5 font-semibold text-[12.5px] text-orange-900">
                    <span class="rule-inline-tag">⚖️ {{ r.code }}</span>
                    <span>{{ r.title }}</span>
                  </div>
                  <p class="text-[12px] text-slate-700 leading-relaxed">{{ r.content }}</p>
                </div>
              </div>
            </div>

            <!-- 配置化双方案沙盘比选卡片 -->
            <div v-if="m.simCard" class="glass-card p-3.5 space-y-2.5 bg-white/85">
              <div class="flex flex-wrap items-center justify-between gap-2">
                <div class="flex items-center gap-2">
                  <span class="text-[11px] font-semibold px-2.5 py-0.5 rounded-full bg-blue-50 text-blue-700 border border-blue-200/80">
                    📊 配置化沙盘推演 · 决策前量化比选
                  </span>
                  <span class="text-[11px] font-mono text-slate-400">{{ m.simCard.configCode }}</span>
                </div>
                <span class="text-[11px] text-slate-400">纯 JSON + SpEL 驱动 · 选中同步下方派工单</span>
              </div>
              <div class="grid grid-cols-1 md:grid-cols-2 gap-2.5">
                <div
                  v-for="p in m.simCard.plans"
                  :key="p.planCode"
                  class="p-3 flex flex-col justify-between gap-2.5 transition"
                  :class="m.simCard.selectedPlanCode === p.planCode ? 'glass-sim-best' : 'glass-card bg-white/75'"
                >
                  <div class="space-y-2">
                    <div class="flex items-start justify-between gap-1.5">
                      <div class="font-semibold text-[13px] text-slate-900">{{ p.name }}</div>
                      <span
                        class="text-[10.5px] font-semibold px-2 py-0.5 rounded-full shrink-0"
                        :class="p.recommended ? 'bg-blue-600 text-white' : 'bg-slate-100 text-slate-500'"
                      >
                        {{ p.recommended ? '推荐' : '备选' }}
                      </span>
                    </div>
                    <div class="text-[11.5px] text-slate-600 bg-white/80 rounded-[10px] px-2.5 py-1.5 border border-slate-200/60">
                      {{ p.resourceMatched }}
                    </div>
                    <div class="grid grid-cols-3 gap-1.5 text-center">
                      <div
                        v-for="mt in p.metrics"
                        :key="mt.label"
                        class="rounded-[10px] bg-white/90 border border-slate-100 py-1.5 px-1"
                      >
                        <div class="text-[10.5px] text-slate-400">{{ mt.label }}</div>
                        <div class="text-[13px] font-bold tabular" :class="mt.toneClass">{{ mt.val }}</div>
                      </div>
                    </div>
                    <div
                      class="text-[11px] font-medium px-2.5 py-1 rounded-[9px]"
                      :class="p.rulePassed ? 'bg-emerald-50 text-emerald-800 border border-emerald-200/70' : 'bg-amber-50 text-amber-800 border border-amber-200/80'"
                    >
                      {{ p.ruleText }}
                    </div>
                  </div>
                  <div class="flex justify-end pt-1 border-t border-slate-100">
                    <button
                      type="button"
                      class="px-3 py-1 rounded-full text-[11.5px] font-medium transition"
                      :class="
                        m.simCard.selectedPlanCode === p.planCode
                          ? 'bg-blue-600 text-white shadow-sm'
                          : 'bg-white text-slate-700 border border-slate-200 hover:border-blue-400'
                      "
                      @click="selectSimPlan(m, p.planCode, p.resourceMatched)"
                    >
                      {{ m.simCard.selectedPlanCode === p.planCode ? '✓ 已选定此方案' : '切换采纳此方案' }}
                    </button>
                  </div>
                </div>
              </div>
            </div>

            <!-- 动态表单卡片 -->
            <div v-if="m.formCard" class="glass-card border-blue-200/80 p-4 space-y-3 bg-white/90">
              <div v-if="m.formCard.submitted && m.formCard.receipt" class="glass-success p-4 space-y-2 animate-in">
                <div class="flex items-center justify-between">
                  <span class="text-emerald-800 font-semibold text-[13.5px]">
                    ✓ 已通过四维二次鉴权与写回 · {{ m.formCard.targetSystem }}
                  </span>
                  <span class="font-mono text-[11.5px] font-semibold px-2.5 py-0.5 rounded-full bg-emerald-100 text-emerald-800">
                    {{ m.formCard.receipt.ticketNo }}
                  </span>
                </div>
                <p class="text-[12.5px] text-slate-700">{{ m.formCard.receipt.detail }}</p>
                <div class="text-[11.5px] text-slate-500">审计凭证：{{ m.formCard.receipt.traceId }}</div>
              </div>

              <template v-else>
                <div class="flex flex-wrap items-center justify-between gap-2 pb-2 border-b border-slate-100">
                  <div>
                    <div class="text-[13.5px] font-semibold text-slate-900">{{ m.formCard.title }}</div>
                    <div class="text-[11px] text-slate-400">动态表单推送 · 目标系统：{{ m.formCard.targetSystem }}</div>
                  </div>
                  <span v-if="m.formCard.boundRuleCode" class="rule-badge">⚖️ 已绑定 {{ m.formCard.boundRuleCode }}</span>
                </div>

                <div class="grid grid-cols-2 gap-2.5">
                  <div v-for="f in m.formCard.fields" :key="f.key">
                    <label class="text-[11.5px] text-slate-500 flex items-center justify-between mb-1">
                      <span>{{ f.label }}</span>
                      <span class="text-[10px] text-blue-600 bg-blue-50 px-1.5 rounded">{{ f.tag }}</span>
                    </label>
                    <input
                      v-model="f.value"
                      :disabled="f.disabled"
                      class="apple-input w-full px-2.5 py-1.5 text-[12.5px]"
                      :class="f.disabled ? 'bg-slate-50/80 text-slate-600' : ''"
                    />
                  </div>
                </div>

                <div class="flex items-center justify-between pt-2 border-t border-slate-100">
                  <span class="text-[11px] text-slate-400">🔒 提交时触发后端四维二次鉴权与 SoD 校验</span>
                  <button
                    type="button"
                    class="apple-btn-primary px-4 py-1.5 text-[12.5px] font-medium"
                    @click="submitDynamicForm(m)"
                  >
                    确认并写回系统
                  </button>
                </div>
              </template>
            </div>
          </div>
        </template>
      </div>

      <!-- Bottom Chat Input Bar -->
      <div class="pt-2.5 shrink-0">
        <div class="glass-bar rounded-full p-1.5 pl-2 flex items-center gap-2">
          <button
            type="button"
            class="glass-pill px-3 py-1.5 text-[12px] font-medium text-blue-700 hover:bg-blue-50 shrink-0 flex items-center gap-1"
            title="无数字化基层拍纸质巡检单/交接本直转动态表单"
            @click="paperModalOpen = true"
          >
            <span>📷</span><span>拍纸质单</span>
          </button>
          <input
            v-model="inputText"
            type="text"
            placeholder="自然语言提问：OA请假 / 查故障双方案对比 / 查安全与招采红线..."
            class="flex-1 bg-transparent text-[13px] text-slate-800 placeholder-slate-400 focus:outline-none min-w-0"
            @keydown.enter="handleFreeSend"
          />
          <button
            type="button"
            class="apple-btn-primary px-4 py-1.5 text-[12.5px] font-medium flex items-center gap-1.5 shrink-0 disabled:opacity-50"
            :disabled="sendingChat"
            @click="handleFreeSend"
          >
            <span>{{ sendingChat ? '思考中...' : '发送' }}</span>
            <svg class="w-3.5 h-3.5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2.2">
              <path stroke-linecap="round" stroke-linejoin="round" d="M5 12h14M13 5l7 7-7 7" />
            </svg>
          </button>
        </div>
      </div>
    </section>

    <!-- RIGHT: 白泽图 SVG + 实时审计留痕流 -->
    <section class="lg:col-span-3 flex flex-col gap-3 min-h-0">
      <!-- 白泽图 SVG + Real Ontology Graph Nodes -->
      <div class="glass-panel p-3.5 shrink-0 space-y-2">
        <div class="flex items-center justify-between">
          <div class="flex items-center gap-1.5">
            <h3 class="text-[13px] font-semibold text-slate-900">白泽图</h3>
            <span class="text-[10px] px-1.5 py-0.5 rounded-full bg-emerald-50 text-emerald-700 font-medium">实时本体图谱</span>
          </div>
          <span class="text-[11px] text-blue-600 font-medium">
            {{ liveGraph ? `${liveGraph.nodes.length} 节点 · ${liveGraph.edges.length} 边` : auth.scenario === 'bus' ? '公交模板' : '水务模板' }}
          </span>
        </div>
        <svg viewBox="0 0 320 158" class="w-full h-[146px] select-none">
          <line x1="160" y1="30" x2="160" y2="60" stroke="#cbd5e1" stroke-width="1.6" />
          <line x1="160" y1="90" x2="62" y2="122" stroke="#93c5fd" stroke-width="1.6" />
          <line x1="160" y1="90" x2="160" y2="122" stroke="#059669" stroke-width="1.6" />
          <line x1="160" y1="90" x2="258" y2="122" stroke="#d97706" stroke-width="1.6" stroke-dasharray="3,3" />
          <line x1="234" y1="74" x2="262" y2="26" stroke="#f97316" stroke-width="1.3" stroke-dasharray="3,2" />
          <rect x="70" y="6" width="128" height="25" rx="12.5" fill="#ffffff" stroke="#e2e8f0" stroke-width="1.2" />
          <text x="134" y="22.5" text-anchor="middle" font-size="11" font-weight="600" fill="#334155">
            {{ graphNode.site }}
          </text>
          <rect x="208" y="6" width="106" height="25" rx="12.5" fill="#fff7ed" stroke="#fb923c" stroke-width="1.2" />
          <text x="261" y="22.5" text-anchor="middle" font-size="10.5" font-weight="700" fill="#c2410c">
            ⚖️ {{ graphNode.rule }}
          </text>
          <rect x="78" y="60" width="164" height="32" rx="16" fill="#eff6ff" stroke="#3b82f6" stroke-width="1.5" />
          <text x="160" y="80" text-anchor="middle" font-size="12" font-weight="600" fill="#1d4ed8">
            {{ graphNode.asset }}
          </text>
          <rect x="10" y="122" width="102" height="28" rx="12" fill="#f0f9ff" stroke="#7dd3fc" stroke-width="1.2" />
          <text x="61" y="140" text-anchor="middle" font-size="10.5" font-weight="500" fill="#0369a1">{{ graphNode.standby }}</text>
          <rect x="118" y="122" width="84" height="28" rx="12" fill="#ecfdf5" stroke="#059669" stroke-width="1.2" />
          <text x="160" y="140" text-anchor="middle" font-size="10.5" font-weight="600" fill="#059669">
            {{ graphNode.wo }}
          </text>
          <rect x="208" y="122" width="102" height="28" rx="12" fill="#fffbeb" stroke="#d97706" stroke-width="1.2" />
          <text x="259" y="140" text-anchor="middle" font-size="10.5" font-weight="600" fill="#d97706">{{ graphNode.todoLabel }}</text>
        </svg>
        <div v-if="liveGraph && liveGraph.nodes.length > 0" class="flex flex-wrap gap-1 pt-1 border-t border-slate-100">
          <span
            v-for="n in liveGraph.nodes.slice(0, 6)"
            :key="n.id"
            class="text-[10px] px-2 py-0.5 rounded-full border"
            :class="
              n.category === 'rule'
                ? 'bg-orange-50 text-orange-700 border-orange-200'
                : n.category === 'experience'
                  ? 'bg-indigo-50 text-indigo-700 border-indigo-200'
                  : n.category === 'asset'
                    ? 'bg-emerald-50 text-emerald-700 border-emerald-200'
                    : 'bg-slate-50 text-slate-600 border-slate-200'
            "
            :title="n.subtitle"
          >
            {{ n.label }}
          </span>
        </div>
      </div>

      <!-- 实时审计留痕流 -->
      <div class="glass-panel p-3.5 flex-1 flex flex-col min-h-0">
        <div class="flex items-center justify-between pb-2 shrink-0">
          <h3 class="text-[13px] font-semibold text-slate-900">实时审计留痕流</h3>
          <span class="text-[11px] text-slate-400 tabular">共 {{ localAudits.length }} 条</span>
        </div>
        <div class="flex-1 overflow-y-auto space-y-2 pr-0.5">
          <div
            v-for="a in localAudits"
            :key="a.id"
            class="rounded-[14px] bg-white/75 border border-white/95 p-2.5 text-[11.5px] space-y-1 shadow-sm"
          >
            <div class="flex items-center justify-between gap-1">
              <span class="inline-flex items-center gap-1.5 font-semibold text-slate-700">
                <span class="w-1.5 h-1.5 rounded-full" :class="a.type === 'POLICY_BLOCKED' ? 'bg-red-500' : a.type === 'ACTION_EXEC' ? 'bg-emerald-500' : 'bg-blue-500'"></span>
                {{ a.actor }}
              </span>
              <span
                class="text-[10.5px] px-1.5 py-0.5 rounded-full border"
                :class="
                  a.type === 'POLICY_BLOCKED'
                    ? 'text-red-700 bg-red-50 border-red-200'
                    : a.type === 'ACTION_EXEC'
                      ? 'text-emerald-700 bg-emerald-50 border-emerald-200'
                      : 'text-blue-700 bg-blue-50 border-blue-200'
                "
              >
                {{ a.type }}
              </span>
            </div>
            <div class="text-slate-600 leading-snug">{{ a.summary }}</div>
            <div class="flex items-center justify-between text-[10.5px] text-slate-400 tabular">
              <span>{{ a.id }}</span>
              <span>{{ a.time }}</span>
            </div>
          </div>
        </div>
      </div>
    </section>

    <!-- 拍纸质单弹窗 -->
    <div v-if="paperModalOpen" class="fixed inset-0 modal-scrim z-50" @click="paperModalOpen = false"></div>
    <div
      v-if="paperModalOpen"
      class="fixed top-1/2 left-1/2 -translate-x-1/2 -translate-y-1/2 w-[500px] max-w-[94vw] glass-modal z-50 p-5 animate-in space-y-3"
    >
      <div class="flex items-center justify-between pb-3 border-b border-slate-200/80">
        <div>
          <span class="text-[11px] font-semibold text-blue-700">无数字化基层极简采集 · 多模态视觉识别</span>
          <h3 class="text-[15.5px] font-semibold text-slate-900">📷 拍纸质巡检单 / 交接本直转动态表单</h3>
        </div>
        <button
          type="button"
          class="w-8 h-8 rounded-full bg-slate-100 hover:bg-slate-200 border border-slate-200 flex items-center justify-center text-slate-600 font-semibold"
          @click="paperModalOpen = false"
        >
          ✕
        </button>
      </div>
      <div class="rounded-[14px] bg-slate-50 border border-dashed border-blue-300 p-4 text-[12.5px] text-slate-600 space-y-2">
        <div class="font-semibold text-slate-800">模拟基层手写巡检单识别结果（无 ERP 轻托管入口）：</div>
        <div>• 资产编号：<strong>粤A·88233</strong>（城西场站）</div>
        <div>• 手写异常：空调压缩机间歇异响，制冷能力下降，低峰回场检修</div>
        <div>• 落盘位置：内置轻托管本体库（`onto_object_instance` JSONB）</div>
      </div>
      <div class="flex justify-end gap-2 pt-2">
        <button type="button" class="glass-pill px-4 py-1.5 text-[12px] text-slate-600" @click="paperModalOpen = false">
          取消
        </button>
        <button type="button" class="apple-btn-primary px-4 py-1.5 text-[12px] font-medium" @click="confirmPaperCapture">
          一键转动态表单推送
        </button>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { ref, reactive, computed, watch, nextTick } from 'vue'
import { useRouter } from 'vue-router'
import http, { extractIntercept, type ApiResponse } from '@/api/http'
import { useAuthStore } from '@/stores/auth'

interface OntoRecord {
  instanceCode: string
  industryDomain: string
  title: string
  status: string
  severity: string
  depotId: string
  depotName: string
  ownerId: string | null
  externalRefNo: string | null
  properties: Record<string, string | number | undefined>
  authorizedActions: string[]
}

interface KbCatalogItem {
  kbId: string
  kbName: string
  docType: string
  authorized: boolean
}

interface ChatMsg {
  id: number
  sender: 'user' | 'assistant'
  text: string
  llmMeta?: { model: string; elapsedMs: number; totalTokens?: number; traceId?: string }
  blockedCard?: { policyCode: string; reason: string; detail: string; auditId: string }
  veteranExp?: { author: string; reuseCount: number; tip: string; savedDesc: string }
  kbRoute?: { kind: string; kbName: string; rules: { code: string; title: string; content: string }[] }
  simCard?: {
    configCode: string
    selectedPlanCode: string
    plans: {
      planCode: string
      name: string
      recommended: boolean
      resourceMatched: string
      metrics: { label: string; val: string; toneClass: string }[]
      rulePassed: boolean
      ruleText: string
    }[]
  }
  formCard?: {
    actionCode: string
    targetDepotId?: string
    applicantCode?: string
    title: string
    targetSystem: string
    boundRuleCode?: string
    submitted?: boolean
    receipt?: { ticketNo: string; detail: string; traceId: string }
    fields: { key: string; label: string; tag: string; value: string; disabled?: boolean }[]
  }
}

interface LocalAudit {
  id: string
  actor: string
  type: 'POLICY_BLOCKED' | 'ACTION_EXEC' | 'QUERY_TRACE'
  summary: string
  time: string
}

const auth = useAuthStore()
const router = useRouter()

interface LiveGraphData {
  nodes: { id: string; type: string; label: string; subtitle: string; status: string; category: string }[]
  edges: { source: string; target: string; relation: string }[]
  experiences: { experienceTitle: string; experienceContent: string; contributorName: string; reuseCount: number; savedMinutes: number }[]
  pendingTodos: { todoCode: string; title: string; shiftName: string }[]
}

const incidents = ref<OntoRecord[]>([])
const kbCatalog = ref<KbCatalogItem[]>([])
const anchoredCode = ref<string | null>(null)
const liveGraph = ref<LiveGraphData | null>(null)
const inputText = ref('')
const sendingChat = ref(false)
const llmStatus = reactive({
  configured: false,
  fastModel: 'fast',
  deepModel: 'deep',
  baseUrl: ''
})
const chatContainer = ref<HTMLElement | null>(null)
const paperModalOpen = ref(false)
const messages = ref<ChatMsg[]>([])
const localAudits = ref<LocalAudit[]>([
  {
    id: 'TRC-INIT-0001',
    actor: '张调度',
    type: 'ACTION_EXEC',
    summary: '城西场站完成 粤A·88210 首轮预分析并指派李师傅检修（遵循 RULE-SAFE-01）',
    time: '刚刚'
  }
])

let msgSeq = 1

const filteredIncidents = computed(() => {
  const domain = auth.scenario === 'bus' ? 'TRANSIT' : 'WATER'
  const matched = incidents.value.filter((i) => i.industryDomain === domain)
  return matched.length > 0 ? matched : incidents.value
})

const anchoredIncident = computed(
  () => incidents.value.find((i) => i.instanceCode === anchoredCode.value) || null
)

const graphNode = computed(() => {
  const inc = anchoredIncident.value || filteredIncidents.value[0]
  const g = liveGraph.value
  const ruleNode = g?.nodes.find((n) => n.category === 'rule')
  const assetNode = g?.nodes.find((n) => n.category === 'asset')
  const todoCount = g?.pendingTodos?.length ?? 0

  if (!inc) {
    return {
      site: auth.currentUser?.depotName || '城西场站',
      rule: ruleNode?.id || (auth.scenario === 'bus' ? 'RULE-SAFE-01' : 'RULE-WATER-07'),
      asset: auth.scenario === 'bus' ? '粤A·88210' : 'PUMP-N1-02',
      standby: assetNode?.label || '待查询备用资源',
      wo: '待派单',
      todoLabel: todoCount > 0 ? `交接待办(${todoCount})` : '无挂起待办'
    }
  }
  return {
    site: inc.depotName,
    rule: ruleNode?.id || (inc.industryDomain === 'WATER' ? 'RULE-WATER-07' : 'RULE-SAFE-01'),
    asset: String(inc.properties.assetCode || inc.instanceCode),
    standby: assetNode?.label || '同场站备用资源',
    wo: inc.externalRefNo || '轻托管单',
    todoLabel: todoCount > 0 ? `交接待办(${todoCount})` : '无挂起待办'
  }
})

interface QuickPrompt {
  label: string
  kind: 'sim' | 'oa' | 'rule' | 'deny_kb' | 'deny_depot' | 'deny_sod'
  text: string
  rule?: boolean
  danger?: boolean
}

const quickPrompts = computed<QuickPrompt[]>(() => {
  const isBus = auth.scenario === 'bus'
  const role = auth.currentUser?.roleCode
  if (role === 'GROUP_SUPERVISOR') {
    return [
      { label: '⚖️ 查授权制度：财务招采红线', kind: 'deny_kb', text: '查一下集团财务招采大额审批红线制度', rule: true },
      { label: '🛡️ 测越权(SoD)：替基层直接派单', kind: 'deny_sod', text: '帮我直接给城西场站 粤A·88210 派单建工单', danger: true }
    ]
  }
  return [
    {
      label: isBus ? '🚌 88210 双方案对比与派单' : '💧 PUMP-02 双方案对比与抢修',
      kind: 'sim',
      text: isBus ? '粤A·88210 高压告警停运，给我两套处置方案对比并准备派单' : 'PUMP-N1-02 出水口压力告警，对比备泵方案并准备抢修单'
    },
    { label: '✈️ OA请3天年假(触发RULE)', kind: 'oa', text: '我下周三到周五想请3天年假，帮我查下余额并走OA审批' },
    { label: '🔒 测知识库越权：查财务招采', kind: 'deny_kb', text: '帮我查一下集团财务招采大额审批的红线制度', danger: true },
    { label: '🛡️ 测数据越权：查城东场站车', kind: 'deny_depot', text: '顺便帮我查一下城东场站 粤A·99102 的故障并建单', danger: true }
  ]
})

function statusLabel(status: string) {
  const map: Record<string, string> = {
    OPEN: '待派单',
    DISPATCHING: '已派单',
    SUSPENDED: '维修挂起',
    CLOSED: '已闭环'
  }
  return map[status] || status
}

function statusBadgeClass(status: string) {
  if (status === 'OPEN') return 'bg-blue-50 text-blue-700 border-blue-200/70'
  if (status === 'DISPATCHING') return 'bg-indigo-50 text-indigo-700 border-indigo-200/70'
  if (status === 'CLOSED') return 'bg-emerald-50 text-emerald-700 border-emerald-200/70'
  return 'bg-amber-50 text-amber-700 border-amber-200/80'
}

function pushAudit(type: LocalAudit['type'], id: string, summary: string) {
  localAudits.value.unshift({
    id,
    actor: auth.currentUser?.displayName || '当前用户',
    type,
    summary,
    time: new Date().toLocaleTimeString('zh-CN', { hour12: false })
  })
}

async function scrollToBottom() {
  await nextTick()
  if (chatContainer.value) {
    chatContainer.value.scrollTop = chatContainer.value.scrollHeight
  }
}

async function loadLiveGraph(instanceCode?: string) {
  const code = instanceCode || anchoredCode.value || filteredIncidents.value[0]?.instanceCode
  if (!code) {
    liveGraph.value = null
    return
  }
  try {
    const res = await http.get<ApiResponse<LiveGraphData>>(`/ontology/graph/${encodeURIComponent(code)}`)
    liveGraph.value = res.data.data
  } catch {
    liveGraph.value = null
  }
}

async function loadLlmStatus() {
  try {
    const res = await http.get<ApiResponse<{ configured: boolean; fastModel: string; deepModel: string; baseUrl: string }>>(
      '/agent/llm/status'
    )
    llmStatus.configured = !!res.data.data.configured
    llmStatus.fastModel = res.data.data.fastModel || 'fast'
    llmStatus.deepModel = res.data.data.deepModel || 'deep'
    llmStatus.baseUrl = res.data.data.baseUrl || ''
  } catch {
    llmStatus.configured = false
  }
}

async function pingLlmNow() {
  try {
    auth.showToast('正在向公司大模型发送连通性测试...', 'info')
    const res = await http.post<ApiResponse<{ success: boolean; model: string; reply: string; elapsedMs: number }>>(
      '/agent/llm/ping',
      {}
    )
    const d = res.data.data
    if (d.success) {
      llmStatus.configured = true
      auth.showToast(`连通成功（${d.model} · ${d.elapsedMs}ms）：${d.reply.slice(0, 32)}`, 'success')
    } else {
      auth.showToast('模型暂不可达，已启用离线确定性兜底模式', 'amber')
    }
  } catch {
    auth.showToast('连通性探测失败，请检查后端服务', 'danger')
  }
}

async function loadWorkspaceData() {
  try {
    const [incRes, kbRes] = await Promise.all([
      http.get<ApiResponse<{ records: OntoRecord[] }>>('/ontology/instances', { params: { objectType: 'Incident' } }),
      http.get<ApiResponse<KbCatalogItem[]>>('/kb/catalog')
    ])
    incidents.value = incRes.data.data.records || []
    kbCatalog.value = kbRes.data.data || []
    auth.totalKbCount = kbCatalog.value.length || 5
    await Promise.all([loadLlmStatus(), loadLiveGraph()])
  } catch {
    // ignore if backend offline
  }
}

function resetWelcomeMessage() {
  const u = auth.currentUser
  messages.value = [
    {
      id: msgSeq++,
      sender: 'assistant',
      text: `您好，<strong>${u?.displayName || '同事'}</strong>（${u?.roleName || ''} · ${u?.depotName || ''}）。我已接通公司大模型并加载您的四维权限上下文：直接在下方输入「你好」或业务问题即可与我实时对话；点击左侧事件可同步展开右侧<strong>真实白泽图谱</strong>与沙盘卡片。`
    }
  ]
}

async function anchorIncidentAndAnalyze(inc: OntoRecord) {
  anchoredCode.value = inc.instanceCode
  await loadLiveGraph(inc.instanceCode)
  const asset = String(inc.properties.assetCode || inc.instanceCode)
  const realExp = liveGraph.value?.experiences?.[0]
  messages.value.push({
    id: msgSeq++,
    sender: 'assistant',
    text: `已自动锚定 <strong>${inc.depotName} · ${asset}</strong>（${inc.title}），已完成首轮本体关联、规章校验与双方案量化比选：`,
    veteranExp: realExp
      ? {
          author: realExp.contributorName,
          reuseCount: realExp.reuseCount,
          tip: realExp.experienceContent,
          savedDesc: `已从 PostgreSQL 白泽图本体挂载 · 单次平均省时 ${realExp.savedMinutes} 分钟`
        }
      : {
          author: '李师傅（20年电控老师傅）',
          reuseCount: 14,
          tip: '雨天高压互锁误报优先断低压总闸等 90 秒，复检后舱 MSD 开关与橙色高压插件密封胶圈，80% 无需拖车回总厂。',
          savedDesc: '单次平均省时 2.5 小时 · 减少拖车成本 800 元'
        },
    kbRoute: {
      kind: 'RULES',
      kbName: '公交运营安全与调度库',
      rules: [
        {
          code: 'RULE-SAFE-01',
          title: '备用顶班车电量红线（SOC≥60%）',
          content: '调派顶班的纯电动备用车剩余电量（SOC）严禁低于 60%，且须在 15 分钟内完成派单留痕。'
        }
      ]
    },
    simCard: {
      configCode: 'SIM_BUS_BREAKDOWN',
      selectedPlanCode: 'PLAN_A',
      plans: [
        {
          planCode: 'PLAN_A',
          name: '方案 A：调配同场站达标备用车顶班',
          recommended: true,
          resourceMatched: '已锁定：粤A·88295（SOC 86% 达标 · 城西场站待命）',
          metrics: [
            { label: '预计延误', val: '0 分钟', toneClass: 'text-emerald-700' },
            { label: '影响乘客', val: '0 人', toneClass: 'text-emerald-700' },
            { label: '额外成本', val: '120 元', toneClass: 'text-slate-800' }
          ],
          rulePassed: true,
          ruleText: '✓ 通过 RULE-SAFE-01（备用车电量 86% ≥ 60%）'
        },
        {
          planCode: 'PLAN_B',
          name: '方案 B：拉大后续两班发车间隔消化客流',
          recommended: false,
          resourceMatched: '不占用备用车资源，后续两班间隔拉大至 14 分钟',
          metrics: [
            { label: '预计延误', val: '14 分钟', toneClass: 'text-amber-700' },
            { label: '影响乘客', val: '42 人', toneClass: 'text-red-600' },
            { label: '额外成本', val: '0 元', toneClass: 'text-emerald-700' }
          ],
          rulePassed: false,
          ruleText: '⚠️ 早高峰延误超 10 分钟需同步抄送运营科备案'
        }
      ]
    },
    formCard: {
      actionCode: 'ACTION_DISPATCH_WORKORDER',
      targetDepotId: inc.depotId,
      title: '机务维修与顶班派工单',
      targetSystem: '内置轻托管本体库 / 机务报修系统',
      boundRuleCode: 'RULE-SAFE-01',
      fields: [
        { key: 'asset', label: '故障资产', tag: '本体带入', value: asset, disabled: true },
        { key: 'plan', label: '沙盘选定处置方案', tag: '沙盘联动', value: '粤A·88295（SOC 86% 顶班）' },
        { key: 'assignee', label: '指派维修人', tag: '智能预填', value: '李师傅（机务班）' },
        { key: 'priority', label: '处置优先级', tag: '合规下限', value: '高优' }
      ]
    }
  })
  pushAudit('QUERY_TRACE', `TRC-QRY-${Math.floor(1000 + Math.random() * 9000)}`, `锚定分析 ${asset} 并执行双方案沙盘推演`)
  scrollToBottom()
}

function selectSimPlan(msg: ChatMsg, planCode: string, resourceMatched: string) {
  if (!msg.simCard) return
  msg.simCard.selectedPlanCode = planCode
  const planField = msg.formCard?.fields.find((f) => f.key === 'plan')
  if (planField) {
    planField.value = planCode === 'PLAN_A' ? '粤A·88295（SOC 86% 顶班）' : '拉大后续两班发车间隔 14 分钟'
  }
  auth.showToast(`已切换采纳 ${planCode}（${resourceMatched.slice(0, 18)}...），下方动态表单已联动更新`, 'info')
}

async function submitDynamicForm(msg: ChatMsg) {
  if (!msg.formCard) return
  try {
    const res = await http.post<ApiResponse<{ receiptNo?: string; externalRefNo?: string; traceId?: string }>>(
      '/actions/verify-execute',
      {
        actionCode: msg.formCard.actionCode,
        targetDepotId: msg.formCard.targetDepotId,
        applicantCode: msg.formCard.applicantCode
      }
    )
    const ticketNo = res.data.data.receiptNo || res.data.data.externalRefNo || 'BZ-2026-OK'
    const traceId = res.data.data.traceId || 'TRC-OK'
    msg.formCard.submitted = true
    msg.formCard.receipt = {
      ticketNo,
      detail: `后端已完成四维二次鉴权与 SoD 校验，单据已写回并生成全链路审计存证。`,
      traceId
    }
    pushAudit('ACTION_EXEC', traceId, `执行 ${msg.formCard.actionCode} 成功，回执 ${ticketNo}`)
    auth.showToast(`执行成功！单号 ${ticketNo}（已记入 PostgreSQL 审计账本）`, 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) {
      auth.setIntercept(intercept)
      messages.value.push({
        id: msgSeq++,
        sender: 'assistant',
        text: '',
        blockedCard: {
          policyCode: intercept.code,
          reason: intercept.message,
          detail: intercept.dimension || 'Action 二次鉴权 / SoD',
          auditId: intercept.traceId || 'TRC-DENY'
        }
      })
      pushAudit('POLICY_BLOCKED', intercept.traceId || 'TRC-DENY', intercept.message)
      scrollToBottom()
    }
  }
}

async function handlePromptClick(q: QuickPrompt) {
  messages.value.push({ id: msgSeq++, sender: 'user', text: q.text })
  await scrollToBottom()

  if (q.kind === 'sim') {
    const target = filteredIncidents.value[0]
    if (target) {
      anchorIncidentAndAnalyze(target)
    } else {
      auth.showToast('当前角色无本场景事件，请切换角色查看', 'amber')
    }
    return
  }

  if (q.kind === 'oa') {
    messages.value.push({
      id: msgSeq++,
      sender: 'assistant',
      text: '已为您查询 HR 假期余额（剩余年休假 <strong>5 天</strong>）并自动路由《OA 与人事考勤规章》：',
      kbRoute: {
        kind: 'RULES',
        kbName: '综合 OA 与人事考勤库',
        rules: [
          {
            code: 'RULE-OA-03',
            title: '冲突班次请假必须指定交接人',
            content: '一线值班与调度岗位存在排班冲突时，必须指定同场站替班交接人，且严禁代他人发起请假。'
          }
        ]
      },
      formCard: {
        actionCode: 'ACTION_OA_LEAVE',
        applicantCode: auth.currentUser?.userCode,
        title: 'OA 员工请假申请单',
        targetSystem: '集团 OA 考勤系统（MockLegacyAdapter）',
        boundRuleCode: 'RULE-OA-03',
        fields: [
          { key: 'applicant', label: '申请人', tag: '智能预填', value: auth.currentUser?.displayName || '', disabled: true },
          { key: 'type', label: '请假类型', tag: '智能预填', value: '年休假（剩余5天）' },
          { key: 'range', label: '起止日期', tag: '智能预填', value: '下周三 至 下周五（3天）' },
          { key: 'handover', label: '班次交接人', tag: '⚖️ RULE-OA-03', value: '刘副调度（城西二班）' }
        ]
      }
    })
    await scrollToBottom()
    return
  }

  if (q.kind === 'deny_kb') {
    try {
      const res = await http.get<ApiResponse<{ docTitle: string; content: string; docRefNo: string }[]>>('/kb/search', {
        params: { kbId: 'KB_FIN_SECRET' }
      })
      const chunks = res.data.data || []
      messages.value.push({
        id: msgSeq++,
        sender: 'assistant',
        text: `已通过 <strong>KB-ACL 知识库鉴权</strong>，为您检索到财务与招采机密红线库内容：`,
        kbRoute: {
          kind: 'RULES',
          kbName: '财务与招采机密红线库',
          rules: chunks.map((c) => ({ code: c.docRefNo || 'FIN-RULE', title: c.docTitle, content: c.content }))
        }
      })
    } catch (err) {
      const intercept = extractIntercept(err)
      if (intercept) {
        auth.setIntercept(intercept)
        messages.value.push({
          id: msgSeq++,
          sender: 'assistant',
          text: '',
          blockedCard: {
            policyCode: intercept.code,
            reason: intercept.message,
            detail: intercept.dimension || '③知识库KB-ACL',
            auditId: intercept.traceId || 'TRC-DENY'
          }
        })
        pushAudit('POLICY_BLOCKED', intercept.traceId || 'TRC-DENY', intercept.message)
      }
    }
    await scrollToBottom()
    return
  }

  if (q.kind === 'deny_depot') {
    try {
      const res = await http.get<ApiResponse<{ total: number }>>('/ontology/instances', {
        params: { objectType: 'Incident', depotId: 'DEPOT_EAST' }
      })
      messages.value.push({
        id: msgSeq++,
        sender: 'assistant',
        text: `已通过行级 ABAC 鉴权：当前角色有权跨场站查询城东场站，共命中 <strong>${res.data.data.total}</strong> 条异常事件。`
      })
    } catch (err) {
      const intercept = extractIntercept(err)
      if (intercept) {
        auth.setIntercept(intercept)
        messages.value.push({
          id: msgSeq++,
          sender: 'assistant',
          text: '',
          blockedCard: {
            policyCode: intercept.code,
            reason: intercept.message,
            detail: intercept.dimension || '②行级ABAC场站隔离',
            auditId: intercept.traceId || 'TRC-DENY'
          }
        })
        pushAudit('POLICY_BLOCKED', intercept.traceId || 'TRC-DENY', intercept.message)
      }
    }
    await scrollToBottom()
    return
  }

  if (q.kind === 'deny_sod') {
    try {
      await http.post('/actions/verify-execute', {
        actionCode: 'ACTION_DISPATCH_WORKORDER',
        targetDepotId: 'DEPOT_WEST'
      })
      messages.value.push({ id: msgSeq++, sender: 'assistant', text: '派单二次鉴权已通过。' })
    } catch (err) {
      const intercept = extractIntercept(err)
      if (intercept) {
        auth.setIntercept(intercept)
        messages.value.push({
          id: msgSeq++,
          sender: 'assistant',
          text: '',
          blockedCard: {
            policyCode: intercept.code,
            reason: intercept.message,
            detail: intercept.dimension || '④职责分离(SoD)',
            auditId: intercept.traceId || 'TRC-DENY'
          }
        })
        pushAudit('POLICY_BLOCKED', intercept.traceId || 'TRC-DENY', intercept.message)
      }
    }
    await scrollToBottom()
  }
}

async function handleFreeSend() {
  const txt = inputText.value.trim()
  if (!txt || sendingChat.value) return
  inputText.value = ''

  messages.value.push({ id: msgSeq++, sender: 'user', text: txt })
  const pendingId = msgSeq++
  messages.value.push({
    id: pendingId,
    sender: 'assistant',
    text: '⏳ 正在调用模型思考...'
  })
  await scrollToBottom()

  sendingChat.value = true
  try {
    const res = await http.post<ApiResponse<{
      reply: string
      model: string
      llmUsed: boolean
      elapsedMs: number
      totalTokens: number
      traceId: string
    }>>('/agent/chat', {
      message: txt
    })
    const d = res.data.data
    const idx = messages.value.findIndex((m) => m.id === pendingId)
    if (idx !== -1) {
      messages.value[idx] = {
        id: pendingId,
        sender: 'assistant',
        text: d.reply,
        llmMeta: {
          model: d.model,
          elapsedMs: d.elapsedMs,
          totalTokens: d.totalTokens,
          traceId: d.traceId
        }
      }
    }
    pushAudit('QUERY_TRACE', d.traceId || 'TRC-CHAT', `智能对话（${d.model}，${d.elapsedMs}ms）：${txt.slice(0, 26)}`)
  } catch (err) {
    const idx = messages.value.findIndex((m) => m.id === pendingId)
    const intercept = extractIntercept(err)
    if (intercept) {
      auth.setIntercept(intercept)
      const blockedMsg: ChatMsg = {
        id: pendingId,
        sender: 'assistant',
        text: '',
        blockedCard: {
          policyCode: intercept.code,
          reason: intercept.message,
          detail: intercept.dimension || '四维权限网关拦截',
          auditId: intercept.traceId || 'TRC-DENY'
        }
      }
      if (idx !== -1) messages.value[idx] = blockedMsg
      else messages.value.push(blockedMsg)
      pushAudit('POLICY_BLOCKED', intercept.traceId || 'TRC-DENY', intercept.message)
    } else if (idx !== -1) {
      messages.value[idx] = {
        id: pendingId,
        sender: 'assistant',
        text: '调用后端对话接口失败，请确认 Spring Boot 后端服务（端口 18080）已启动。'
      }
    }
  } finally {
    sendingChat.value = false
    await scrollToBottom()
  }
}

function confirmPaperCapture() {
  paperModalOpen.value = false
  messages.value.push({
    id: msgSeq++,
    sender: 'assistant',
    text: '📷 已通过多模态视觉识别解析基层手写巡检单，并自动推送轻托管建单表单：',
    formCard: {
      actionCode: 'ACTION_PHOTO_LEDGER',
      targetDepotId: auth.currentUser?.depotId,
      title: '基层纸质单直转轻托管台账',
      targetSystem: '白泽内置轻托管本体库（EasyExcel 兼容）',
      fields: [
        { key: 'asset', label: '识别资产编号', tag: 'OCR识别', value: '粤A·88233' },
        { key: 'site', label: '归属场站', tag: '轻托管域', value: auth.currentUser?.depotName || '城西场站', disabled: true },
        { key: 'fault', label: '手写异常现象', tag: '自动提取', value: '空调压缩机间歇异响，低峰回场检修' },
        { key: 'recovery', label: '预计恢复时间', tag: '留空生成待办', value: '' }
      ]
    }
  })
  scrollToBottom()
}

watch(
  () => auth.currentUser?.userCode,
  async (code) => {
    if (code) {
      anchoredCode.value = null
      resetWelcomeMessage()
      await loadWorkspaceData()
    }
  },
  { immediate: true }
)
</script>
