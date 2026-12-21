<template>
  <div class="flex flex-col gap-3 flex-1 min-h-0">
    <!-- Top Header + Underline Tabs (DESIGN.md Crisp Enterprise Precision) -->
    <div class="bz-surface px-5 pt-4 pb-0 shrink-0">
      <div class="flex flex-wrap items-center justify-between gap-3 pb-3">
        <div class="flex items-center gap-3 min-w-0">
          <h2 class="text-[16px] font-semibold text-slate-900 tracking-[-0.015em] whitespace-nowrap">知识库与规章</h2>
          <span class="bz-tag bz-tag-status-ok tabular">
            已授权 {{ authorizedCount }}/{{ spaces.length }}
          </span>
        </div>

        <div class="flex items-center gap-2 shrink-0">
          <button type="button" class="bz-btn-secondary h-8 px-3 text-[12px]" :disabled="loading" @click="reloadAll">
            刷新
          </button>
          <button
            v-if="canManage && activeTab === 'spaces'"
            type="button"
            class="bz-btn-secondary h-8 px-3 text-[12px]"
            @click="openUploadModal('AI')"
          >
            智能上传
          </button>
          <button
            v-if="canManage && activeTab === 'spaces'"
            type="button"
            class="bz-btn-primary h-8 px-3.5 text-[12px]"
            @click="openCreateSpace"
          >
            + 新建知识库
          </button>
          <button
            v-else-if="canManage && activeTab === 'rules'"
            type="button"
            class="bz-btn-primary h-8 px-3.5 text-[12px]"
            @click="openCreateRule()"
          >
            + 新建规章
          </button>
          <button
            v-else-if="activeTab !== 'routing'"
            type="button"
            class="bz-btn-primary h-8 px-3.5 text-[12px]"
            @click="activeTab = 'routing'"
          >
            路由试算
          </button>
        </div>
      </div>

      <div class="flex items-center gap-6 border-t border-slate-100 overflow-x-auto overflow-y-hidden">
        <button type="button" class="bz-tab-btn" :class="{ active: activeTab === 'spaces' }" @click="activeTab = 'spaces'">
          <span>分类知识库</span>
          <span class="bz-tag tabular text-[10.5px]">{{ spaces.length }}</span>
        </button>
        <button type="button" class="bz-tab-btn" :class="{ active: activeTab === 'rules' }" @click="activeTab = 'rules'">
          <span>强制规章</span>
          <span class="bz-tag tabular text-[10.5px]">{{ activeRuleCount }}</span>
        </button>
        <button type="button" class="bz-tab-btn" :class="{ active: activeTab === 'routing' }" @click="activeTab = 'routing'">
          <span>路由试算</span>
        </button>
      </div>
    </div>

    <!-- =================================================================
         TAB 1: 分类知识库（主从分栏：左侧知识库清单 + 右侧文档/规章工作区）
         ================================================================= -->
    <div v-if="activeTab === 'spaces'" class="flex-1 min-h-0 flex gap-3 overflow-hidden">
      <!-- Left Master List -->
      <aside class="w-[310px] shrink-0 bz-surface flex flex-col min-h-0 overflow-hidden">
        <div class="p-3 border-b border-slate-200 space-y-2 shrink-0">
          <input
            v-model="spaceFilter.keyword"
            type="text"
            placeholder="搜索知识库名称、编码或场景..."
            class="bz-input w-full h-8 px-2.5 text-[12px]"
          />
          <div class="flex items-center gap-1.5">
            <select v-model="spaceFilter.domain" class="bz-input h-7 px-2 text-[11.5px] flex-1 min-w-0">
              <option value="ALL">全部行业域</option>
              <option v-for="d in auth.industryDomains" :key="d.domainCode" :value="d.domainCode">
                {{ d.domainName }}
              </option>
            </select>
            <div class="bz-segmented shrink-0 text-[11px]">
              <button
                type="button"
                class="bz-seg-btn px-2 py-0.5"
                :class="{ active: spaceFilter.docType === 'ALL' }"
                @click="spaceFilter.docType = 'ALL'"
              >
                全部
              </button>
              <button
                type="button"
                class="bz-seg-btn px-2 py-0.5"
                :class="{ active: spaceFilter.docType === 'RULES' }"
                @click="spaceFilter.docType = 'RULES'"
              >
                规章
              </button>
              <button
                type="button"
                class="bz-seg-btn px-2 py-0.5"
                :class="{ active: spaceFilter.docType === 'SOP' }"
                @click="spaceFilter.docType = 'SOP'"
              >
                手册
              </button>
            </div>
          </div>
        </div>

        <div class="flex-1 overflow-y-auto p-2 space-y-1.5">
          <div v-if="filteredSpaces.length === 0" class="py-10 text-center text-[12px] text-slate-400">
            无匹配知识库
          </div>

          <button
            v-for="kb in filteredSpaces"
            :key="kb.kbId"
            type="button"
            class="w-full text-left p-2.5 rounded-[10px] border transition flex flex-col gap-1.5"
            :class="
              selectedKbId === kb.kbId
                ? 'bg-[#EFF6FF] border-[#BFDBFE] shadow-[inset_2px_0_0_0_#1D4ED8]'
                : 'bg-white border-slate-200/80 hover:border-slate-300 hover:bg-slate-50/70'
            "
            @click="selectKb(kb.kbId)"
          >
            <div class="flex items-start justify-between gap-2">
              <span class="text-[13px] font-semibold text-slate-900 truncate min-w-0" :title="kb.kbName">
                {{ kb.kbName }}
              </span>
              <span
                class="w-2 h-2 rounded-full mt-1.5 shrink-0"
                :class="kb.authorized ? 'bg-emerald-500' : 'bg-red-500'"
                :title="kb.authorized ? '当前岗位已授权' : '当前岗位未授权（KB-ACL 隔离）'"
              ></span>
            </div>

            <div class="flex items-center justify-between gap-2 text-[11px] text-slate-500">
              <span class="font-mono truncate min-w-0" :title="kb.kbId">{{ kb.kbId }}</span>
              <span class="tabular whitespace-nowrap shrink-0">
                {{ kb.chunkCount }} 篇 · {{ kb.ruleCount }} 规章
              </span>
            </div>

            <div class="flex items-center gap-1.5">
              <span :class="kb.docType === 'RULES' ? 'bz-tag bz-tag-status-danger' : 'bz-tag'">
                {{ kb.docType === 'RULES' ? '强制规章' : '技术手册' }}
              </span>
              <span v-if="kb.securityLevel === 'CONFIDENTIAL'" class="bz-tag bz-tag-status-warn">
                机密
              </span>
              <span v-else class="bz-tag">
                {{ domainLabel(kb.industryDomain) }}
              </span>
            </div>
          </button>
        </div>
      </aside>

      <!-- Right Selected KB Workspace -->
      <section class="flex-1 min-w-0 bz-surface flex flex-col min-h-0 overflow-hidden">
        <div v-if="!selectedKb" class="flex-1 flex items-center justify-center text-[13px] text-slate-400">
          请从左侧选择一个业务分类知识库
        </div>

        <template v-else>
          <!-- Detail Header -->
          <div class="px-5 py-3.5 border-b border-slate-200 shrink-0 space-y-2.5">
            <div class="flex items-center justify-between gap-3">
              <div class="min-w-0">
                <div class="flex items-center gap-2 min-w-0">
                  <h3 class="text-[15px] font-semibold text-slate-900 truncate" :title="selectedKb.kbName">
                    {{ selectedKb.kbName }}
                  </h3>
                  <span :class="selectedKb.authorized ? 'bz-tag bz-tag-status-ok' : 'bz-tag bz-tag-status-danger'">
                    {{ selectedKb.authorized ? '已授权' : '未授权' }}
                  </span>
                  <span v-if="selectedKb.securityLevel === 'CONFIDENTIAL'" class="bz-tag bz-tag-status-warn">
                    机密
                  </span>
                </div>
                <div class="flex flex-wrap items-center gap-x-3 gap-y-1 mt-1 text-[11.5px] text-slate-500">
                  <span class="font-mono text-slate-600">{{ selectedKb.kbId }}</span>
                  <span>行业域：{{ domainLabel(selectedKb.industryDomain) }}</span>
                  <span>归属：{{ deptLabel(selectedKb.ownerDeptCode) }}</span>
                  <span class="tabular">授权角色：{{ selectedKb.authorizedRoleCodes.length }} 个</span>
                </div>
              </div>

              <!-- Toolbar Actions (<= 3 direct controls per DESIGN.md) -->
              <div class="flex items-center gap-2 shrink-0 relative">
                <template v-if="canManage">
                  <button type="button" class="bz-btn-secondary h-8 px-3 text-[12px]" @click="openUploadModal('AI', selectedKb.kbId)">
                    上传导入
                  </button>
                  <button type="button" class="bz-btn-primary h-8 px-3 text-[12px]" @click="openCreateChunk">
                    + 新增文档
                  </button>
                  <div class="relative">
                    <button
                      type="button"
                      class="bz-btn-secondary h-8 px-2.5 text-[12px]"
                      @click="kbMoreOpen = !kbMoreOpen"
                    >
                      更多 ▾
                    </button>
                    <div
                      v-if="kbMoreOpen"
                      class="absolute right-0 mt-1.5 w-36 bg-white border border-slate-200 rounded-lg shadow-lg py-1 z-30 text-[12px]"
                    >
                      <button
                        type="button"
                        class="w-full text-left px-3 py-1.5 hover:bg-slate-50 text-slate-700"
                        @click="kbMoreOpen = false; openEditSpace(selectedKb)"
                      >
                        编辑知识库
                      </button>
                      <button
                        type="button"
                        class="w-full text-left px-3 py-1.5 hover:bg-slate-50 text-slate-700"
                        @click="kbMoreOpen = false; openRoleModal(selectedKb)"
                      >
                        角色授权 (ACL)
                      </button>
                      <button
                        type="button"
                        class="w-full text-left px-3 py-1.5 hover:bg-slate-50 text-slate-700"
                        @click="kbMoreOpen = false; testSearchKb(selectedKb.kbId)"
                      >
                        检索权限验真
                      </button>
                      <div class="my-1 border-t border-slate-100"></div>
                      <button
                        type="button"
                        class="w-full text-left px-3 py-1.5 hover:bg-red-50 text-red-700"
                        @click="kbMoreOpen = false; handleDeleteSpace(selectedKb)"
                      >
                        删除知识库
                      </button>
                    </div>
                  </div>
                </template>
                <template v-else>
                  <button
                    type="button"
                    :class="selectedKb.authorized ? 'bz-btn-secondary h-8 px-3 text-[12px]' : 'bz-btn-danger h-8 px-3 text-[12px]'"
                    @click="testSearchKb(selectedKb.kbId)"
                  >
                    {{ selectedKb.authorized ? '检索权限验真' : '测试越权拦截' }}
                  </button>
                </template>
              </div>
            </div>

            <!-- Concise Scene Routing Metadata Strip -->
            <div class="rounded-lg bg-[#F8FAFC] border border-slate-200/80 px-3 py-2 text-[12px] text-slate-600 flex items-start justify-between gap-3">
              <div class="min-w-0">
                <span class="text-[11px] font-semibold text-blue-700 mr-1.5">AI 路由场景</span>
                <span>{{ selectedKb.sceneDescription || '未配置适用场景说明' }}</span>
              </div>
              <div v-if="selectedKb.tags.length" class="flex items-center gap-1 shrink-0">
                <span v-for="tag in selectedKb.tags.slice(0, 3)" :key="tag" class="bz-tag">
                  {{ tag }}
                </span>
              </div>
            </div>
          </div>

          <!-- Unauthorized KB-ACL Isolation State -->
          <div v-if="!selectedKb.authorized" class="flex-1 flex items-center justify-center p-8">
            <div class="max-w-md w-full bz-card p-6 text-center space-y-3 border-dashed border-slate-300">
              <div class="w-10 h-10 mx-auto rounded-lg bg-red-50 border border-red-200 text-red-700 flex items-center justify-center">
                <svg class="w-5 h-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="2">
                  <path stroke-linecap="round" stroke-linejoin="round" d="M12 15v2m-6 4h12a2 2 0 002-2v-6a2 2 0 00-2-2H6a2 2 0 00-2 2v6a2 2 0 002 2zm10-10V7a4 4 0 00-8 0v4h8z" />
                </svg>
              </div>
              <div class="text-[14px] font-semibold text-slate-900">
                当前角色（{{ auth.currentUser?.roleName }}）无权查阅该库正文
              </div>
              <div class="text-[12px] text-slate-500">
                已授权角色：{{ formatRoleNames(selectedKb.authorizedRoleCodes) || '仅超级管理员' }}
              </div>
              <div class="pt-1 flex items-center justify-center gap-2">
                <button
                  type="button"
                  class="bz-btn-danger h-8 px-3.5 text-[12px]"
                  @click="testSearchKb(selectedKb.kbId)"
                >
                  测试越权检索拦截 (403)
                </button>
              </div>
            </div>
          </div>

          <!-- Authorized Content Area -->
          <template v-else>
            <!-- Inner Sub-Toolbar -->
            <div class="px-5 py-2.5 border-b border-slate-100 flex flex-wrap items-center justify-between gap-2 shrink-0 bg-[#FAFBFD]">
              <div class="bz-segmented text-[12px]">
                <button
                  type="button"
                  class="bz-seg-btn px-3 py-1"
                  :class="{ active: kbInnerTab === 'chunks' }"
                  @click="kbInnerTab = 'chunks'"
                >
                  文档切片 <span class="tabular text-[11px] opacity-75">{{ chunks.length }}</span>
                </button>
                <button
                  type="button"
                  class="bz-seg-btn px-3 py-1"
                  :class="{ active: kbInnerTab === 'rules' }"
                  @click="kbInnerTab = 'rules'"
                >
                  关联规章 <span class="tabular text-[11px] opacity-75">{{ selectedKbRules.length }}</span>
                </button>
              </div>

              <div v-if="kbInnerTab === 'chunks'" class="flex items-center gap-2">
                <input
                  v-model="chunkKeyword"
                  type="text"
                  placeholder="检索标题、文号、条款正文..."
                  class="bz-input h-7 px-2.5 text-[12px] w-56"
                  @keyup.enter="loadChunksForSelected"
                />
                <button type="button" class="bz-btn-secondary h-7 px-2.5 text-[11.5px]" @click="loadChunksForSelected">
                  搜索
                </button>
              </div>
              <button
                v-else-if="canManage"
                type="button"
                class="bz-btn-secondary h-7 px-2.5 text-[11.5px]"
                @click="openCreateRule({ kbId: selectedKb.kbId })"
              >
                + 新增本库规章
              </button>
            </div>

            <!-- Chunks List -->
            <div v-if="kbInnerTab === 'chunks'" class="flex-1 overflow-y-auto p-4 space-y-2.5">
              <div v-if="chunksLoading" class="py-10 text-center text-[12px] text-slate-400">正在加载文档切片...</div>
              <div v-else-if="chunks.length === 0" class="py-12 text-center space-y-2">
                <div class="text-[13px] text-slate-500">该知识库暂无匹配文档切片</div>
                <button v-if="canManage" type="button" class="bz-btn-secondary h-8 px-3 text-[12px]" @click="openCreateChunk">
                  新增首篇文档
                </button>
              </div>

              <article
                v-for="chunk in chunks"
                :key="chunk.chunkCode"
                class="bz-card p-3.5 space-y-2 hover:border-slate-300"
              >
                <div class="flex items-start justify-between gap-3">
                  <div class="min-w-0">
                    <div class="flex items-center gap-2 min-w-0">
                      <h4 class="text-[13.5px] font-semibold text-slate-900 truncate" :title="chunk.docTitle">
                        {{ chunk.docTitle }}
                      </h4>
                      <span v-if="chunk.docRefNo" class="bz-tag font-mono shrink-0">{{ chunk.docRefNo }}</span>
                    </div>
                    <div class="flex flex-wrap items-center gap-x-3 gap-y-0.5 mt-0.5 text-[11px] text-slate-500">
                      <BusinessLink label="资料详情" :info="{title:chunk.docTitle,kind:chunk.kbName,description:chunk.content,source:chunk.docRefNo,code:chunk.chunkCode}"/>
                      <span v-if="chunk.effectiveDate">生效：{{ chunk.effectiveDate }}</span>
                      <span v-if="chunk.sourceFileName" class="truncate max-w-[260px]" :title="chunk.sourceFileName">
                        来源：{{ chunk.sourceFileName }}
                      </span>
                    </div>
                  </div>

                  <div class="flex items-center gap-1 shrink-0">
                    <button
                      v-if="canManage"
                      type="button"
                      class="bz-btn-ghost h-7 px-2 text-[11.5px] text-blue-700"
                      title="以该条款为原文快速编译 SpEL 强制规章"
                      @click="compileChunkToRule(chunk)"
                    >
                      编译规章
                    </button>
                    <button
                      v-if="canManage"
                      type="button"
                      class="bz-btn-ghost h-7 px-2 text-[11.5px]"
                      @click="openEditChunk(chunk)"
                    >
                      编辑
                    </button>
                    <button
                      v-if="canManage"
                      type="button"
                      class="bz-btn-ghost h-7 px-2 text-[11.5px] text-red-700 hover:bg-red-50"
                      @click="handleDeleteChunk(chunk)"
                    >
                      删除
                    </button>
                  </div>
                </div>

                <p class="text-[12.5px] text-slate-700 leading-relaxed whitespace-pre-line">
                  {{ chunk.content }}
                </p>
              </article>
            </div>

            <!-- Bound Rules Sub-Tab -->
            <div v-else class="flex-1 overflow-y-auto p-4 space-y-2.5">
              <div v-if="selectedKbRules.length === 0" class="py-12 text-center text-[12.5px] text-slate-400">
                该知识库暂未绑定可执行 SpEL 强制规章
              </div>

              <div
                v-for="r in selectedKbRules"
                :key="r.ruleCode"
                class="bz-card p-3.5 cursor-pointer hover:border-blue-300 transition space-y-1.5"
                @click="jumpToRuleInspector(r)"
              >
                <div class="flex items-center justify-between gap-2">
                  <div class="flex items-center gap-2 min-w-0">
                    <BusinessLink label="规章说明" :info="ruleInfo(r)"/>
                    <span class="text-[13.5px] font-semibold text-slate-900 truncate">{{ r.ruleName }}</span>
                  </div>
                  <span
                    :class="r.enforcementLevel === 'HARD_BLOCK' ? 'bz-tag bz-tag-status-danger' : 'bz-tag bz-tag-status-warn'"
                    class="shrink-0"
                  >
                    {{ r.enforcementLevel === 'HARD_BLOCK' ? '红线阻断' : '预警确认' }}
                  </span>
                </div>
                <div class="text-[12px] text-slate-600 line-clamp-2">{{ r.originalText }}</div>
                <div class="flex items-center justify-between text-[11px] text-slate-500 pt-1 border-t border-slate-100">
                  <span class="font-mono truncate">{{ r.spelExpression }}</span>
                  <span class="text-blue-700 font-medium whitespace-nowrap ml-2">打开沙箱 →</span>
                </div>
              </div>
            </div>
          </template>
        </template>
      </section>
    </div>

    <!-- =================================================================
         TAB 2: 强制规章 Rules（表格式台账 + 可折叠右侧 SpEL 沙箱检查器）
         ================================================================= -->
    <div v-else-if="activeTab === 'rules'" class="flex-1 min-h-0 flex gap-3 overflow-hidden">
      <!-- Left Rules Table -->
      <section class="flex-1 min-w-0 bz-surface flex flex-col min-h-0 overflow-hidden">
        <!-- Toolbar -->
        <div class="p-3 border-b border-slate-200 flex flex-wrap items-center justify-between gap-2 shrink-0">
          <div class="flex flex-wrap items-center gap-2 flex-1 min-w-0">
            <input
              v-model="ruleFilter.keyword"
              type="text"
              placeholder="搜索规章编码、名称、文号..."
              class="bz-input h-8 px-2.5 text-[12px] w-52"
            />
            <select v-model="ruleFilter.kbId" class="bz-input h-8 px-2 text-[12px] max-w-[180px]">
              <option value="ALL">全部知识库</option>
              <option v-for="kb in spaces" :key="kb.kbId" :value="kb.kbId">{{ kb.kbName }}</option>
            </select>
            <select v-model="ruleFilter.level" class="bz-input h-8 px-2 text-[12px]">
              <option value="ALL">全部级别</option>
              <option value="HARD_BLOCK">红线阻断</option>
              <option value="WARN_CONFIRM">预警确认</option>
            </select>
            <label v-if="canManage" class="inline-flex items-center gap-1.5 text-[12px] text-slate-600 whitespace-nowrap cursor-pointer">
              <input v-model="ruleFilter.includeInactive" type="checkbox" class="rounded border-slate-300" @change="loadRules" />
              含已停用
            </label>
          </div>

          <button
            type="button"
            class="bz-btn-ghost h-8 px-2.5 text-[12px] shrink-0"
            @click="ruleInspectorOpen = !ruleInspectorOpen"
          >
            {{ ruleInspectorOpen ? '收起沙箱' : '展开沙箱' }}
          </button>
        </div>

        <!-- Anti-squeeze Table (<= 4 cols when inspector open, 5 cols full width) -->
        <div class="flex-1 overflow-y-auto">
          <table class="w-full table-fixed border-collapse text-left">
            <thead class="sticky top-0 z-10 bg-[#F8FAFC] border-b border-slate-200 text-[11.5px] font-semibold text-slate-500">
              <tr>
                <th class="py-2.5 px-4 w-[42%]">规章编号与名称</th>
                <th class="py-2.5 px-3 w-[24%]">所属知识库</th>
                <th v-if="!ruleInspectorOpen" class="py-2.5 px-3 w-[18%]">绑定动作</th>
                <th class="py-2.5 px-3 w-[16%]">级别与状态</th>
                <th class="py-2.5 px-3 w-[18%] text-right">操作</th>
              </tr>
            </thead>
            <tbody class="divide-y divide-slate-100 text-[12.5px]">
              <tr v-if="filteredRules.length === 0">
                <td :colspan="ruleInspectorOpen ? 4 : 5" class="py-12 text-center text-slate-400">
                  暂无匹配的强制规章
                </td>
              </tr>
              <tr
                v-for="r in filteredRules"
                :key="r.ruleCode"
                class="cursor-pointer transition"
                :class="
                  selectedRuleCode === r.ruleCode
                    ? 'bg-[#EFF6FF] shadow-[inset_2px_0_0_0_#1D4ED8]'
                    : 'hover:bg-[#F8FAFC]'
                "
                @click="selectRule(r)"
              >
                <td class="py-3 px-4 min-w-0">
                  <div class="flex items-center gap-1.5 min-w-0">
                    <BusinessLink label="规章说明" :info="ruleInfo(r)"/>
                    <span class="text-[11px] text-slate-400 tabular shrink-0">v{{ r.ruleVersion || 1 }}</span>
                  </div>
                  <div class="text-[13px] font-medium text-slate-900 truncate mt-0.5" :title="r.ruleName">
                    {{ r.ruleName }}
                  </div>
                </td>

                <td class="py-3 px-3 min-w-0">
                  <div class="text-[12.5px] text-slate-700 truncate" :title="r.kbName">{{ r.kbName }}</div>
                  <div class="text-[11px] text-slate-400 truncate mt-0.5" :title="r.docRefNo">{{ r.docRefNo }}</div>
                </td>

                <td v-if="!ruleInspectorOpen" class="py-3 px-3 min-w-0">
                  <div class="text-[11.5px] text-slate-600 truncate">
                    <BusinessLink v-if="r.boundActionCode" :info="actionInfo(r)"/><span v-else>通用</span>
                  </div>
                  <div class="text-[11px] text-slate-400 truncate mt-0.5">{{ r.targetObjectType==='Incident'?'异常事件':r.targetObjectType||'通用' }}</div>
                </td>

                <td class="py-3 px-3 whitespace-nowrap">
                  <div class="flex items-center gap-1.5">
                    <span
                      :class="r.enforcementLevel === 'HARD_BLOCK' ? 'bz-tag bz-tag-status-danger' : 'bz-tag bz-tag-status-warn'"
                    >
                      {{ r.enforcementLevel === 'HARD_BLOCK' ? '红线阻断' : '预警确认' }}
                    </span>
                    <span
                      class="w-2 h-2 rounded-full shrink-0"
                      :class="r.status === 'ACTIVE' ? 'bg-emerald-500' : 'bg-slate-300'"
                      :title="r.status === 'ACTIVE' ? '生效中' : '已停用'"
                    ></span>
                  </div>
                </td>

                <td class="py-3 px-3 text-right whitespace-nowrap" @click.stop>
                  <button
                    type="button"
                    class="bz-btn-ghost h-7 px-2 text-[11.5px] text-blue-700"
                    @click="selectRule(r); ruleInspectorOpen = true"
                  >
                    沙箱
                  </button>
                  <button
                    v-if="canManage"
                    type="button"
                    class="bz-btn-ghost h-7 px-2 text-[11.5px]"
                    @click="openEditRule(r)"
                  >
                    编辑
                  </button>
                </td>
              </tr>
            </tbody>
          </table>
        </div>
      </section>

      <!-- Right Collapsible SpEL Sandbox Inspector (fixed width 396px, single-column form) -->
      <aside
        v-if="ruleInspectorOpen"
        class="w-[396px] shrink-0 bz-surface flex flex-col min-h-0 overflow-hidden"
      >
        <div v-if="!selectedRule" class="flex-1 flex items-center justify-center p-6 text-[12.5px] text-slate-400">
          点击左侧规章查看原文与 SpEL 沙箱
        </div>

        <template v-else>
          <div class="px-4 py-3 border-b border-slate-200 flex items-start justify-between gap-2 shrink-0">
            <div class="min-w-0">
              <div class="flex items-center gap-1.5">
                <BusinessLink label="规章说明" :info="ruleInfo(selectedRule)"/>
                <span class="bz-tag tabular">v{{ selectedRule.ruleVersion || 1 }}</span>
                <span :class="selectedRule.status === 'ACTIVE' ? 'bz-tag bz-tag-status-ok' : 'bz-tag'">
                  {{ selectedRule.status === 'ACTIVE' ? '生效' : '停用' }}
                </span>
              </div>
              <h3 class="text-[14px] font-semibold text-slate-900 mt-1 leading-snug">
                {{ selectedRule.ruleName }}
              </h3>
            </div>

            <div v-if="canManage" class="flex items-center gap-1 shrink-0">
              <button v-if="selectedRule.hasPrevious" type="button" class="bz-btn-ghost h-7 px-2 text-[11.5px]" @click="restoreRule(selectedRule)">恢复上一版</button>
              <button type="button" class="bz-btn-ghost h-7 px-2 text-[11.5px]" @click="toggleRuleStatus(selectedRule)">
                {{ selectedRule.status === 'ACTIVE' ? '停用' : '启用' }}
              </button>
              <button type="button" class="bz-btn-ghost h-7 px-2 text-[11.5px] text-red-700" @click="handleDeleteRule(selectedRule)">
                删除
              </button>
            </div>
          </div>

          <div class="flex-1 overflow-y-auto p-4 space-y-3.5 text-[12.5px]">
            <!-- Red-header Source Clause -->
            <div class="rounded-lg bg-[#FFF7ED] border border-[#FED7AA] p-3 space-y-1">
              <div class="text-[11px] font-semibold text-[#C2410C]">{{ selectedRule.docRefNo }}</div>
              <p class="text-[12.5px] text-slate-800 leading-relaxed">{{ selectedRule.originalText }}</p>
            </div>

            <!-- SpEL Expression -->
            <div class="space-y-1">
              <div class="flex items-center justify-between text-[11.5px] font-semibold text-slate-700">
                <span>SpEL 沙箱表达式</span>
                <BusinessLink v-if="selectedRule.boundActionCode" :info="actionInfo(selectedRule)"/><span v-else>通用</span>
              </div>
              <pre class="rounded-lg bg-slate-900 text-amber-200 p-3 font-mono text-[11.5px] whitespace-pre-wrap break-all">{{ selectedRule.spelExpression }}</pre>
            </div>

            <!-- Violation Message -->
            <div class="rounded-lg bg-slate-50 border border-slate-200 px-3 py-2 text-[12px] text-slate-700">
              <span class="text-[11px] font-semibold text-slate-500 block mb-0.5">拦回提示</span>
              <BusinessText :text="selectedRule.violationMessage" :names="{[selectedRule.ruleCode]:ruleInfo(selectedRule)}"/>
            </div>

            <!-- Interactive Sandbox Tester (Single-column) -->
            <div class="pt-2 border-t border-slate-200 space-y-2">
              <div class="flex items-center justify-between">
                <span class="text-[12px] font-semibold text-slate-800">在线 SpEL 沙箱试算</span>
                <span class="text-[11px] text-slate-400">自动注入 #user</span>
              </div>
              <textarea
                v-model="sandboxJson"
                rows="4"
                class="bz-input w-full p-2.5 font-mono text-[11.5px]"
                placeholder='{"backupVehicleSoc": 52}'
              ></textarea>
              <div class="flex items-center gap-2">
                <button
                  type="button"
                  class="bz-btn-primary h-8 px-3 text-[12px] flex-1"
                  :disabled="sandboxRunning || !selectedRule.kbAuthorized && !canManage"
                  @click="runSandboxTest"
                >
                  {{ sandboxRunning ? '试算中...' : '执行沙箱试算' }}
                </button>
                <button
                  type="button"
                  class="bz-btn-secondary h-8 px-3 text-[12px]"
                  :disabled="impactRunning || !selectedRule.kbAuthorized && !canManage"
                  @click="runImpactScan"
                >
                  {{ impactRunning ? '扫描中...' : '影响面扫描' }}
                </button>
              </div>

              <!-- Sandbox Result -->
              <div
                v-if="sandboxResult"
                class="rounded-lg p-2.5 border text-[12px] space-y-1"
                :class="
                  !sandboxResult.valid
                    ? 'bg-red-50 border-red-200 text-red-800'
                    : sandboxResult.triggered
                      ? 'bg-amber-50 border-amber-200 text-amber-900'
                      : 'bg-emerald-50 border-emerald-200 text-emerald-800'
                "
              >
                <div class="flex items-center justify-between font-semibold">
                  <span>{{ !sandboxResult.valid ? '语法拒绝' : sandboxResult.triggered ? '命中红线 (true)' : '校验放行 (false)' }}</span>
                  <span class="tabular text-[11px] font-normal">{{ sandboxResult.elapsedMs }} ms</span>
                </div>
                <div class="text-[11.5px]">{{ sandboxResult.message }}</div>
              </div>

              <!-- Impact Scan Result -->
              <div v-if="impactResult" class="rounded-lg bg-slate-50 border border-slate-200 p-2.5 text-[12px] space-y-1.5">
                <div class="flex items-center justify-between font-semibold text-slate-800">
                  <span>在途工单影响面</span>
                  <span class="tabular text-[11px] text-slate-500">
                    扫描 {{ impactResult.scannedOpenTickets }} 单 · 命中 {{ impactResult.hitCount }} 单 · {{ impactResult.elapsedMs }}ms
                  </span>
                </div>
                <div v-if="impactResult.affectedInstances?.length" class="space-y-1">
                  <div
                    v-for="item in impactResult.affectedInstances"
                    :key="item.instanceCode"
                    class="rounded-md bg-white border border-slate-200 px-2.5 py-1.5 text-[11.5px]"
                  >
                    <div class="flex items-center justify-between gap-2">
                      <BusinessLink label="关联事件" :info="{title:item.title,kind:'影响范围',code:item.instanceCode,description:item.depotName}"/>
                      <span class="text-slate-500">{{ item.depotName }}</span>
                    </div>
                    <div class="text-slate-600 truncate">{{ item.title }}</div>
                  </div>
                </div>
                <div v-else class="text-[11.5px] text-slate-500">当前在途未闭环事件无新增命中项</div>
              </div>
            </div>
          </div>
        </template>
      </aside>
    </div>

    <!-- =================================================================
         TAB 3: 智能体路由与 KB-ACL 隔离试算（大模型语义路由 + 流式思考过程）
         ================================================================= -->
    <div v-else class="flex-1 min-h-0 flex flex-col gap-3 overflow-hidden">
      <div class="bz-surface p-4 shrink-0 space-y-2.5">
        <div class="flex items-center gap-2 flex-wrap">
          <input
            v-model="routeQuery"
            type="text"
            placeholder="输入一线自然语言问题，由大模型实时推理知识库路由并校验 KB-ACL 权限隔离..."
            class="bz-input h-9 px-3 text-[13px] flex-1 min-w-0"
            :disabled="routeLoading"
            @keyup.enter="runRouteTest"
          />

          <ModelPicker :disabled="routeLoading"/>

          <button
            v-if="!routeLoading"
            type="button"
            class="bz-btn-primary h-9 px-4 text-[12.5px] shrink-0"
            @click="runRouteTest"
          >
            开始路由试算
          </button>
          <button
            v-else
            type="button"
            class="bz-btn-secondary h-9 px-4 text-[12.5px] shrink-0"
            @click="cancelRouteStream"
          >
            取消试算
          </button>
        </div>

        <div class="flex flex-wrap items-center gap-1.5">
          <span class="text-[11.5px] text-slate-500 mr-1">快捷样例：</span>
          <button
            v-for="sample in routeSamples"
            :key="sample"
            type="button"
            class="bz-btn-secondary h-7 px-2.5 text-[11.5px]"
            :disabled="routeLoading"
            @click="routeQuery = sample; runRouteTest()"
          >
            {{ sample }}
          </button>
        </div>
      </div>

      <!-- Live LLM Route Streaming Thinking Process -->
      <div v-if="routeLoading" class="flex-1 min-h-0 bz-surface p-4 overflow-y-auto space-y-3">
        <ThinkingProcessPanel
          :running="true"
          :stage="routeStreamStage"
          :stage-label="routeStreamStageLabel"
          :stages="routeStages"
          :reasoning="routeStreamReasoning"
          :model="models.label"
          :elapsed-sec="routeElapsedSec"
          :cancellable="true"
          @cancel="cancelRouteStream"
        />
      </div>

      <div v-else-if="!routeResult" class="flex-1 bz-surface flex items-center justify-center text-[13px] text-slate-400">
        输入问句或点击快捷样例，由大模型实时验证当前身份（{{ auth.currentUser?.displayName }} · {{ auth.currentUser?.roleName }}）的知识库路由与权限拦截
      </div>

      <div v-else class="flex-1 min-h-0 flex flex-col gap-3 overflow-hidden">
        <!-- Completed Collapsible Thinking Process + AI Intent/Answer Strip -->
        <div class="shrink-0 space-y-2">
          <ThinkingProcessPanel
            v-if="routeResult.reasoningContent || routeResult.llmUsed"
            :running="false"
            :reasoning="routeResult.reasoningContent || ''"
            :model="routeResult.model || models.label"
            :elapsed-ms="routeResult.elapsedMs"
            :cancellable="false"
          />

          <div
            v-if="!routeResult.llmUsed && routeResult.llmError"
            class="rounded-lg border border-amber-200 bg-amber-50/90 px-3 py-2 text-[11.5px] text-amber-800 flex items-start gap-2"
          >
            <span class="font-semibold shrink-0">降级提示：</span>
            <span class="min-w-0 break-words">{{ routeResult.llmError }}</span>
          </div>

          <div
            v-if="routeResult.intentSummary || routeResult.suggestedAnswer"
            class="bz-surface px-4 py-3 space-y-1.5"
          >
            <div class="flex flex-wrap items-center justify-between gap-2">
              <div class="flex items-center gap-2 min-w-0">
                <span class="text-[11px] font-semibold text-blue-700 bg-blue-50 border border-blue-200 px-1.5 py-0.5 rounded shrink-0">
                  AI 路由研判
                </span>
                <span v-if="routeResult.intentSummary" class="text-[12.5px] font-medium text-slate-900 truncate">
                  {{ routeResult.intentSummary }}
                </span>
              </div>
              <div v-if="routeResult.extractedTerms?.length" class="flex items-center gap-1 shrink-0">
                <span v-for="t in routeResult.extractedTerms.slice(0, 4)" :key="t" class="bz-tag text-[10.5px]">
                  {{ t }}
                </span>
              </div>
            </div>
            <p v-if="routeResult.suggestedAnswer" class="text-[12.5px] text-slate-700 leading-relaxed">
              {{ routeResult.suggestedAnswer }}
            </p>
          </div>
        </div>

        <div class="flex-1 min-h-0 grid grid-cols-1 lg:grid-cols-12 gap-3 overflow-hidden">
          <!-- Left: Authorized Routed KBs & Rules -->
          <div class="lg:col-span-8 bz-surface flex flex-col min-h-0 overflow-hidden">
            <div class="px-4 py-3 border-b border-slate-200 flex items-center justify-between shrink-0">
              <span class="text-[13.5px] font-semibold text-slate-900">已授权命中结果</span>
              <span class="text-[11.5px] text-slate-500 tabular">
                命中 {{ routeResult.routedKbs.length }} 库 · {{ routeResult.matchedRules.length }} 条规章 · {{ routeResult.elapsedMs }} ms
              </span>
            </div>

            <div class="flex-1 overflow-y-auto p-4 space-y-3">
              <div v-if="routeResult.routedKbs.length === 0" class="py-8 text-center text-[12.5px] text-slate-400">
                当前授权范围内未命中相关知识库切片
              </div>

              <div v-for="kb in routeResult.routedKbs" :key="kb.kbId" class="bz-card p-3.5 space-y-2.5">
                <div class="flex items-center justify-between gap-2">
                  <div class="flex items-center gap-2 min-w-0">
                    <span class="text-[13.5px] font-semibold text-slate-900 truncate">{{ kb.kbName }}</span>
                    <span class="bz-tag font-mono">{{ kb.kbId }}</span>
                  </div>
                  <span class="bz-tag bz-tag-status-ok tabular">相关度 {{ kb.score }}</span>
                </div>

                <div v-if="kb.routeReason" class="text-[12px] text-slate-600 bg-blue-50/50 border border-blue-100 rounded-md px-2.5 py-1.5">
                  <span class="font-medium text-blue-800">路由依据：</span>{{ kb.routeReason }}
                </div>

                <div v-if="kb.matchedChunks?.length" class="space-y-2">
                  <div
                    v-for="ch in kb.matchedChunks"
                    :key="ch.chunkCode"
                    class="rounded-lg bg-[#F8FAFC] border border-slate-200/80 p-2.5 space-y-1"
                  >
                    <div class="flex items-center justify-between gap-2">
                      <span class="text-[12.5px] font-semibold text-slate-800">{{ ch.docTitle }}</span>
                      <span v-if="ch.docRefNo" class="text-[11px] font-mono text-slate-500 shrink-0">{{ ch.docRefNo }}</span>
                    </div>
                    <p class="text-[12px] text-slate-600 line-clamp-3">{{ ch.content }}</p>
                  </div>
                </div>
              </div>

              <div v-if="routeResult.matchedRules.length > 0" class="pt-2 border-t border-slate-200 space-y-2">
                <div class="text-[12.5px] font-semibold text-slate-800">自动挂载的强制规章 Rules</div>
                <div
                  v-for="r in routeResult.matchedRules"
                  :key="r.ruleCode"
                  class="rounded-lg bg-[#FFF7ED] border border-[#FED7AA] p-3 flex items-start justify-between gap-3 cursor-pointer"
                  @click="jumpToRuleByCode(r.ruleCode)"
                >
                  <div class="min-w-0 space-y-1">
                    <div class="flex items-center gap-2">
                      <BusinessLink label="规章说明" :info="ruleInfo(r)"/>
                      <span class="text-[13px] font-semibold text-slate-900">{{ r.ruleName }}</span>
                    </div>
                    <div class="text-[12px] text-slate-700">{{ r.originalText }}</div>
                  </div>
                  <span class="text-[11.5px] text-blue-700 whitespace-nowrap shrink-0">试算 →</span>
                </div>
              </div>
            </div>
          </div>

          <!-- Right: KB-ACL Blocked KBs -->
          <div class="lg:col-span-4 bz-surface flex flex-col min-h-0 overflow-hidden">
            <div class="px-4 py-3 border-b border-slate-200 flex items-center justify-between shrink-0">
              <span class="text-[13.5px] font-semibold text-slate-900">KB-ACL 拦截隔离</span>
              <span class="bz-tag bz-tag-status-danger tabular">{{ routeResult.blockedKbs.length }}</span>
            </div>

            <div class="flex-1 overflow-y-auto p-4 space-y-2.5">
              <div v-if="routeResult.blockedKbs.length === 0" class="py-10 text-center text-[12px] text-slate-400">
                本次问句未触及未授权机密知识库
              </div>

              <div
                v-for="bk in routeResult.blockedKbs"
                :key="bk.kbId"
                class="rounded-lg bg-red-50/70 border border-red-200 p-3.5 space-y-2"
              >
                <div class="flex items-center justify-between gap-2">
                  <span class="text-[13px] font-semibold text-red-900">{{ bk.kbName }}</span>
                  <span class="bz-tag bz-tag-status-danger">{{ bk.securityLevel }}</span>
                </div>
                <div class="text-[11.5px] text-red-800 leading-relaxed">{{ bk.blockReason }}</div>
                <button
                  type="button"
                  class="bz-btn-danger h-7 px-2.5 text-[11.5px] w-full"
                  @click="testSearchKb(bk.kbId)"
                >
                  触发后端 403 红牌验真
                </button>
              </div>
            </div>
          </div>
        </div>
      </div>
    </div>

    <!-- =================================================================
         MODAL 1: 新建 / 编辑知识库
         ================================================================= -->
    <div v-if="spaceModal.open" class="fixed inset-0 modal-scrim z-50 flex items-center justify-center p-4">
      <div class="glass-modal w-full max-w-xl max-h-[88vh] flex flex-col overflow-hidden animate-in">
        <div class="px-5 py-3.5 border-b border-slate-200 flex items-center justify-between">
          <h3 class="text-[15px] font-semibold text-slate-900">
            {{ spaceModal.editing ? '编辑知识库' : '新建知识库' }}
          </h3>
          <button type="button" class="bz-btn-ghost w-8 h-8" @click="spaceModal.open = false">✕</button>
        </div>

        <div class="p-5 overflow-y-auto space-y-3.5 text-[12.5px]">
          <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <label class="space-y-1 block">
              <span class="text-[12px] font-medium text-slate-700">知识库编码 *</span>
              <input
                v-model="spaceModal.form.kbId"
                :disabled="spaceModal.editing"
                type="text"
                placeholder="如 KB_DISPATCH_SOP"
                class="bz-input w-full h-9 px-3 font-mono text-[12px]"
              />
            </label>
            <label class="space-y-1 block">
              <span class="text-[12px] font-medium text-slate-700">知识库名称 *</span>
              <input
                v-model="spaceModal.form.kbName"
                type="text"
                placeholder="如 场站调度操作规范库"
                class="bz-input w-full h-9 px-3 text-[12.5px]"
              />
            </label>
          </div>

          <div class="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <label class="space-y-1 block">
              <span class="text-[12px] font-medium text-slate-700">行业域</span>
              <select v-model="spaceModal.form.industryDomain" class="bz-input w-full h-9 px-2.5 text-[12px]">
                <option v-for="d in auth.industryDomains" :key="d.domainCode" :value="d.domainCode">
                  {{ d.domainName }}
                </option>
              </select>
            </label>
            <label class="space-y-1 block">
              <span class="text-[12px] font-medium text-slate-700">知识类型</span>
              <select v-model="spaceModal.form.docType" class="bz-input w-full h-9 px-2.5 text-[12px]">
                <option value="RULES">强制规章 (RULES)</option>
                <option value="SOP">参考手册 (SOP)</option>
              </select>
            </label>
            <label class="space-y-1 block">
              <span class="text-[12px] font-medium text-slate-700">密级</span>
              <select v-model="spaceModal.form.securityLevel" class="bz-input w-full h-9 px-2.5 text-[12px]">
                <option value="PUBLIC">公开 (PUBLIC)</option>
                <option value="INTERNAL">内部 (INTERNAL)</option>
                <option value="CONFIDENTIAL">机密 (CONFIDENTIAL)</option>
              </select>
            </label>
          </div>

          <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <label class="space-y-1 block">
              <span class="text-[12px] font-medium text-slate-700">归属管理部门</span>
              <select v-model="spaceModal.form.ownerDeptCode" class="bz-input w-full h-9 px-2.5 text-[12px]">
                <option v-for="dept in deptOptions" :key="dept.deptCode" :value="dept.deptCode">
                  {{ dept.deptName }}
                </option>
              </select>
            </label>
            <label class="space-y-1 block">
              <span class="text-[12px] font-medium text-slate-700">路由标签（逗号分隔）</span>
              <input
                v-model="spaceModal.form.tagsText"
                type="text"
                placeholder="如 应急调度, 安全红线"
                class="bz-input w-full h-9 px-3 text-[12px]"
              />
            </label>
          </div>

          <label class="space-y-1 block">
            <span class="text-[12px] font-medium text-slate-700">智能体自主路由适用场景说明</span>
            <textarea
              v-model="spaceModal.form.sceneDescription"
              rows="2"
              placeholder="清晰说明员工询问哪些业务场景时，智能体应自动路由检索本库..."
              class="bz-input w-full p-2.5 text-[12.5px]"
            ></textarea>
          </label>

          <div class="space-y-1.5 pt-1">
            <span class="text-[12px] font-medium text-slate-700 block">授权访问角色（同步至 IAM KB-ACL）</span>
            <div class="grid grid-cols-2 gap-2">
              <label
                v-for="r in auth.systemRoles"
                :key="r.roleCode"
                class="flex items-center gap-2 px-2.5 py-2 rounded-lg border border-slate-200 hover:bg-slate-50 cursor-pointer"
              >
                <input
                  v-model="spaceModal.form.authorizedRoleCodes"
                  type="checkbox"
                  :value="r.roleCode"
                  :disabled="r.roleCode === 'CONFIG_ADMIN'"
                  class="rounded border-slate-300"
                />
                <span class="text-[12px] text-slate-800 truncate">{{ r.roleName }}</span>
              </label>
            </div>
          </div>
        </div>

        <div class="px-5 py-3 border-t border-slate-200 flex items-center justify-end gap-2 bg-[#FAFBFD]">
          <button type="button" class="bz-btn-secondary h-9 px-4 text-[12.5px]" @click="spaceModal.open = false">
            取消
          </button>
          <button type="button" class="bz-btn-primary h-9 px-4 text-[12.5px]" :disabled="saving" @click="saveSpace">
            {{ saving ? '保存中...' : '保存知识库' }}
          </button>
        </div>
      </div>
    </div>

    <!-- =================================================================
         MODAL 2: 知识库角色授权（KB-ACL 快捷同步）
         ================================================================= -->
    <div v-if="roleModal.open" class="fixed inset-0 modal-scrim z-50 flex items-center justify-center p-4">
      <div class="glass-modal w-full max-w-md flex flex-col overflow-hidden animate-in">
        <div class="px-5 py-3.5 border-b border-slate-200 flex items-center justify-between">
          <h3 class="text-[15px] font-semibold text-slate-900">角色授权 · {{ roleModal.kbName }}</h3>
          <button type="button" class="bz-btn-ghost w-8 h-8" @click="roleModal.open = false">✕</button>
        </div>
        <div class="p-5 space-y-2.5">
          <label
            v-for="r in auth.systemRoles"
            :key="r.roleCode"
            class="flex items-center justify-between gap-3 px-3 py-2.5 rounded-lg border border-slate-200 hover:bg-slate-50 cursor-pointer"
          >
            <div class="flex items-center gap-2.5 min-w-0">
              <input
                v-model="roleModal.roleCodes"
                type="checkbox"
                :value="r.roleCode"
                :disabled="r.roleCode === 'CONFIG_ADMIN'"
                class="rounded border-slate-300"
              />
              <div class="min-w-0">
                <div class="text-[13px] font-medium text-slate-900 truncate">{{ r.roleName }}</div>
                <div class="text-[11px] font-mono text-slate-400">{{ r.roleCode }}</div>
              </div>
            </div>
            <span v-if="r.roleCode === 'CONFIG_ADMIN'" class="bz-tag">全库默认</span>
          </label>
        </div>
        <div class="px-5 py-3 border-t border-slate-200 flex items-center justify-end gap-2 bg-[#FAFBFD]">
          <button type="button" class="bz-btn-secondary h-9 px-4 text-[12.5px]" @click="roleModal.open = false">取消</button>
          <button type="button" class="bz-btn-primary h-9 px-4 text-[12.5px]" :disabled="saving" @click="saveRoleAcl">
            {{ saving ? '同步中...' : '保存授权' }}
          </button>
        </div>
      </div>
    </div>

    <!-- =================================================================
         MODAL 3: 新增 / 编辑文档切片
         ================================================================= -->
    <div v-if="chunkModal.open" class="fixed inset-0 modal-scrim z-50 flex items-center justify-center p-4">
      <div class="glass-modal w-full max-w-xl max-h-[88vh] flex flex-col overflow-hidden animate-in">
        <div class="px-5 py-3.5 border-b border-slate-200 flex items-center justify-between">
          <h3 class="text-[15px] font-semibold text-slate-900">
            {{ chunkModal.editing ? '编辑文档切片' : '新增文档切片' }}
          </h3>
          <button type="button" class="bz-btn-ghost w-8 h-8" @click="chunkModal.open = false">✕</button>
        </div>
        <div class="p-5 overflow-y-auto space-y-3.5 text-[12.5px]">
          <label class="space-y-1 block">
            <span class="text-[12px] font-medium text-slate-700">文档 / 条款标题 *</span>
            <input v-model="chunkModal.form.docTitle" type="text" class="bz-input w-full h-9 px-3 text-[12.5px]" />
          </label>
          <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <label class="space-y-1 block">
              <span class="text-[12px] font-medium text-slate-700">红头文件文号</span>
              <input v-model="chunkModal.form.docRefNo" type="text" placeholder="如 交集安字〔2026〕12号" class="bz-input w-full h-9 px-3 text-[12px]" />
            </label>
            <label class="space-y-1 block">
              <span class="text-[12px] font-medium text-slate-700">生效日期</span>
              <input v-model="chunkModal.form.effectiveDate" type="date" class="bz-input w-full h-9 px-3 text-[12px]" />
            </label>
          </div>
          <label class="space-y-1 block">
            <span class="text-[12px] font-medium text-slate-700">标签（逗号分隔）</span>
            <input v-model="chunkModal.form.tagsText" type="text" placeholder="如 高压安全, 绝缘测试" class="bz-input w-full h-9 px-3 text-[12px]" />
          </label>
          <label class="space-y-1 block">
            <span class="text-[12px] font-medium text-slate-700">制度条款 / 操作规程正文 *</span>
            <textarea v-model="chunkModal.form.content" rows="7" class="bz-input w-full p-3 text-[12.5px] leading-relaxed"></textarea>
          </label>
        </div>
        <div class="px-5 py-3 border-t border-slate-200 flex items-center justify-end gap-2 bg-[#FAFBFD]">
          <button type="button" class="bz-btn-secondary h-9 px-4 text-[12.5px]" @click="chunkModal.open = false">取消</button>
          <button type="button" class="bz-btn-primary h-9 px-4 text-[12.5px]" :disabled="saving" @click="saveChunk">
            {{ saving ? '保存中...' : '保存文档' }}
          </button>
        </div>
      </div>
    </div>

    <!-- =================================================================
         MODAL 4: 制度文件上传导入（可选 AI 自动分类 + 思考过程 + 用户确认保存 / 手动指定库）
         ================================================================= -->
    <div v-if="uploadModal.open" class="fixed inset-0 modal-scrim z-50 flex items-center justify-center p-4">
      <div class="glass-modal w-full max-w-2xl max-h-[90vh] flex flex-col overflow-hidden animate-in">
        <div class="px-5 py-3.5 border-b border-slate-200 flex items-center justify-between gap-3 shrink-0">
          <div class="flex items-center gap-2.5 min-w-0">
            <h3 class="text-[15px] font-semibold text-slate-900 truncate">上传制度文件导入</h3>
            <span v-if="uploadModal.mode === 'AI'" class="bz-tag text-[11px]">大模型自动分类</span>
          </div>
          <button type="button" class="bz-btn-ghost w-8 h-8 shrink-0" @click="closeUploadModal">✕</button>
        </div>

        <div class="p-5 overflow-y-auto space-y-4 text-[12.5px]">
          <!-- Classification Mode Switch + Model Switcher -->
          <div class="flex flex-wrap items-center justify-between gap-2">
            <div class="bz-segmented text-[12px]">
              <button
                type="button"
                class="bz-seg-btn px-3 py-1"
                :class="{ active: uploadModal.mode === 'AI' }"
                :disabled="uploadModal.classifying"
                @click="uploadModal.mode = 'AI'"
              >
                AI 自动分类（需确认保存）
              </button>
              <button
                type="button"
                class="bz-seg-btn px-3 py-1"
                :class="{ active: uploadModal.mode === 'MANUAL' }"
                :disabled="uploadModal.classifying"
                @click="uploadModal.mode = 'MANUAL'"
              >
                手动指定知识库
              </button>
            </div>

            <ModelPicker v-if="uploadModal.mode === 'AI'" :disabled="uploadModal.classifying"/>
          </div>

          <!-- File Picker -->
          <div class="rounded-lg border border-dashed border-slate-300 bg-[#F8FAFC] p-4 text-center space-y-2">
            <input
              type="file"
              accept=".pdf,.docx,.txt,.md,.markdown,.xlsx,.xls,.csv"
              :disabled="uploadModal.classifying"
              class="block w-full text-[12px] text-slate-600 file:mr-3 file:py-1.5 file:px-3 file:rounded-lg file:border file:border-slate-300 file:bg-white file:text-slate-700 file:font-medium hover:file:bg-slate-50"
              @change="onUploadFileChange"
            />
            <div class="text-[11px] text-slate-500">支持 PDF、Word (.docx)、Markdown、TXT 与 Excel 表格</div>
          </div>

          <!-- MANUAL MODE FORM -->
          <template v-if="uploadModal.mode === 'MANUAL'">
            <label class="space-y-1 block">
              <span class="text-[12px] font-medium text-slate-700">导入目标知识库 *</span>
              <select v-model="uploadModal.manualKbId" class="bz-input w-full h-9 px-2.5 text-[12px]">
                <option v-for="kb in spaces" :key="kb.kbId" :value="kb.kbId">
                  {{ kb.kbName }} ({{ kb.kbId }})
                </option>
              </select>
            </label>
            <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
              <label class="space-y-1 block">
                <span class="text-[12px] font-medium text-slate-700">红头文件文号</span>
                <input v-model="uploadModal.docRefNo" type="text" placeholder="选填，如 交集发〔2026〕19号" class="bz-input w-full h-9 px-3 text-[12px]" />
              </label>
              <label class="space-y-1 block">
                <span class="text-[12px] font-medium text-slate-700">生效日期</span>
                <input v-model="uploadModal.effectiveDate" type="date" class="bz-input w-full h-9 px-3 text-[12px]" />
              </label>
            </div>
            <label class="inline-flex items-center gap-2 cursor-pointer text-[12px] text-slate-700">
              <input v-model="uploadModal.autoSplit" type="checkbox" class="rounded border-slate-300" />
              按条款标题自动切分为多个文档切片
            </label>
          </template>

          <!-- AI AUTO-CLASSIFY MODE -->
          <template v-else>
            <!-- Live Thinking Process while classifying -->
            <ThinkingProcessPanel
              v-if="uploadModal.classifying"
              :running="true"
              :stage="uploadModal.streamStage"
              :stage-label="uploadModal.streamStageLabel"
              :stages="uploadClassifyStages"
              :reasoning="uploadModal.streamReasoning"
              :model="models.label"
              :elapsed-sec="uploadModal.elapsedSec"
              :cancellable="true"
              @cancel="cancelUploadClassifyStream"
            />

            <!-- Classification Result Review & User Confirmation Form -->
            <div v-else-if="uploadModal.classifyResult" class="space-y-3.5">
              <!-- Completed Collapsible Thinking Process -->
              <ThinkingProcessPanel
                v-if="uploadModal.classifyResult.reasoningContent || uploadModal.classifyResult.llmUsed"
                :running="false"
                :reasoning="uploadModal.classifyResult.reasoningContent || ''"
                :model="uploadModal.classifyResult.model || models.label"
                :elapsed-ms="uploadModal.classifyResult.elapsedMs"
                :cancellable="false"
              />

              <div
                v-if="!uploadModal.classifyResult.llmUsed && uploadModal.classifyResult.llmError"
                class="rounded-lg border border-amber-200 bg-amber-50/90 px-3 py-2 text-[11.5px] text-amber-800"
              >
                <span class="font-semibold">降级提示：</span>{{ uploadModal.classifyResult.llmError }}
              </div>

              <!-- AI Classification Summary Card -->
              <div class="rounded-lg border border-blue-200 bg-[#EFF6FF]/60 p-3.5 space-y-2">
                <div class="flex flex-wrap items-center justify-between gap-2">
                  <div class="flex items-center gap-2">
                    <span class="text-[11px] font-semibold text-blue-700 bg-white border border-blue-200 px-1.5 py-0.5 rounded">
                      {{ uploadModal.classifyResult.matchMode === 'CREATE_NEW' ? '建议新建知识库' : '推荐归入已有库' }}
                    </span>
                    <span class="text-[13px] font-semibold text-slate-900">
                      {{ uploadModal.classifyResult.targetKbName }}
                    </span>
                  </div>
                  <div class="flex items-center gap-1.5 text-[11px]">
                    <span class="bz-tag bz-tag-status-ok tabular">置信度 {{ uploadModal.classifyResult.confidence }}%</span>
                    <span class="bz-tag tabular">{{ uploadModal.classifyResult.charCount }} 字 · 预计 {{ uploadModal.classifyResult.estimatedChunkCount }} 切片</span>
                  </div>
                </div>
                <p class="text-[12px] text-slate-700 leading-relaxed">{{ uploadModal.classifyResult.reason }}</p>
                <p v-if="uploadModal.classifyResult.summary" class="text-[11.5px] text-slate-500">
                  文档摘要：{{ uploadModal.classifyResult.summary }}
                </p>
              </div>

              <!-- User Confirmation / Override Destination -->
              <div class="rounded-lg border border-slate-200 bg-white p-3.5 space-y-3">
                <div class="flex items-center justify-between gap-2">
                  <span class="text-[12px] font-semibold text-slate-800">请核对并确认最终归类目标</span>
                  <div class="bz-segmented text-[11.5px]">
                    <button
                      type="button"
                      class="bz-seg-btn px-2.5 py-0.5"
                      :class="{ active: !uploadModal.confirmCreateNew }"
                      @click="uploadModal.confirmCreateNew = false"
                    >
                      归入已有知识库
                    </button>
                    <button
                      type="button"
                      class="bz-seg-btn px-2.5 py-0.5"
                      :class="{ active: uploadModal.confirmCreateNew }"
                      @click="uploadModal.confirmCreateNew = true"
                    >
                      新建知识库并导入
                    </button>
                  </div>
                </div>

                <!-- Option A: Existing KB -->
                <div v-if="!uploadModal.confirmCreateNew" class="space-y-2">
                  <select v-model="uploadModal.confirmKbId" class="bz-input w-full h-9 px-2.5 text-[12px]">
                    <option v-for="kb in spaces" :key="kb.kbId" :value="kb.kbId">
                      {{ kb.kbName }} ({{ kb.kbId }}) · {{ domainLabel(kb.industryDomain) }}
                    </option>
                  </select>
                  <div v-if="uploadModal.classifyResult.alternativeKbIds?.length" class="flex flex-wrap items-center gap-1.5 text-[11px] text-slate-500">
                    <span>次优候选：</span>
                    <button
                      v-for="altId in uploadModal.classifyResult.alternativeKbIds"
                      :key="altId"
                      type="button"
                      class="bz-btn-secondary h-6 px-2 text-[11px]"
                      @click="uploadModal.confirmKbId = altId"
                    >
                      {{ spaces.find((s) => s.kbId === altId)?.kbName || altId }}
                    </button>
                  </div>
                </div>

                <!-- Option B: Create New Recommended KB -->
                <div v-else class="space-y-2.5 pt-1">
                  <div class="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                    <label class="space-y-1 block">
                      <span class="text-[11.5px] font-medium text-slate-600">新知识库编码 *</span>
                      <input v-model="uploadModal.newKb.kbId" type="text" class="bz-input w-full h-8 px-2.5 font-mono text-[12px]" />
                    </label>
                    <label class="space-y-1 block">
                      <span class="text-[11.5px] font-medium text-slate-600">新知识库名称 *</span>
                      <input v-model="uploadModal.newKb.kbName" type="text" class="bz-input w-full h-8 px-2.5 text-[12px]" />
                    </label>
                  </div>
                  <div class="grid grid-cols-1 sm:grid-cols-3 gap-2.5">
                    <label class="space-y-1 block">
                      <span class="text-[11.5px] font-medium text-slate-600">行业域</span>
                      <select v-model="uploadModal.newKb.industryDomain" class="bz-input w-full h-8 px-2 text-[12px]">
                        <option v-for="d in auth.industryDomains" :key="d.domainCode" :value="d.domainCode">
                          {{ d.domainName }}
                        </option>
                      </select>
                    </label>
                    <label class="space-y-1 block">
                      <span class="text-[11.5px] font-medium text-slate-600">类型</span>
                      <select v-model="uploadModal.newKb.docType" class="bz-input w-full h-8 px-2 text-[12px]">
                        <option value="RULES">强制规章 (RULES)</option>
                        <option value="SOP">参考手册 (SOP)</option>
                      </select>
                    </label>
                    <label class="space-y-1 block">
                      <span class="text-[11.5px] font-medium text-slate-600">密级</span>
                      <select v-model="uploadModal.newKb.securityLevel" class="bz-input w-full h-8 px-2 text-[12px]">
                        <option value="PUBLIC">公开</option>
                        <option value="INTERNAL">内部</option>
                        <option value="CONFIDENTIAL">机密</option>
                      </select>
                    </label>
                  </div>
                  <label class="space-y-1 block">
                    <span class="text-[11.5px] font-medium text-slate-600">路由适用场景说明</span>
                    <input v-model="uploadModal.newKb.sceneDescription" type="text" class="bz-input w-full h-8 px-2.5 text-[12px]" />
                  </label>
                </div>

                <!-- Editable Document Metadata -->
                <div class="grid grid-cols-1 sm:grid-cols-3 gap-2.5 pt-2 border-t border-slate-100">
                  <label class="space-y-1 block">
                    <span class="text-[11.5px] font-medium text-slate-600">红头文件文号</span>
                    <input v-model="uploadModal.docRefNo" type="text" placeholder="选填" class="bz-input w-full h-8 px-2.5 text-[12px]" />
                  </label>
                  <label class="space-y-1 block">
                    <span class="text-[11.5px] font-medium text-slate-600">生效日期</span>
                    <input v-model="uploadModal.effectiveDate" type="date" class="bz-input w-full h-8 px-2.5 text-[12px]" />
                  </label>
                  <label class="space-y-1 block">
                    <span class="text-[11.5px] font-medium text-slate-600">AI 建议标签（逗号分隔）</span>
                    <input v-model="uploadModal.tagsText" type="text" class="bz-input w-full h-8 px-2.5 text-[12px]" />
                  </label>
                </div>

                <label class="inline-flex items-center gap-2 cursor-pointer text-[12px] text-slate-700">
                  <input v-model="uploadModal.autoSplit" type="checkbox" class="rounded border-slate-300" />
                  按条款标题自动切分为多个文档切片
                </label>
              </div>
            </div>

            <div v-else class="rounded-lg bg-slate-50 border border-slate-200/80 px-3.5 py-2.5 text-[12px] text-slate-600">
              选择文件后点击「AI 解析并分类」，大模型将阅读文档正文、展示思考过程并推荐最匹配的知识库，由您核对无误后再确认保存入库。
            </div>
          </template>
        </div>

        <div class="px-5 py-3 border-t border-slate-200 flex items-center justify-between gap-2 bg-[#FAFBFD] shrink-0">
          <div class="text-[11.5px] text-slate-400">
            <span v-if="uploadModal.mode === 'AI' && uploadModal.classifyResult">
              尚未入库，点击右侧按钮确认后正式保存
            </span>
          </div>
          <div class="flex items-center gap-2">
            <button type="button" class="bz-btn-secondary h-9 px-4 text-[12.5px]" @click="closeUploadModal">取消</button>

            <template v-if="uploadModal.mode === 'MANUAL'">
              <button
                type="button"
                class="bz-btn-primary h-9 px-4 text-[12.5px]"
                :disabled="saving || !uploadModal.file || !uploadModal.manualKbId"
                @click="submitManualUploadFile"
              >
                {{ saving ? '解析入库中...' : '解析并直接导入' }}
              </button>
            </template>

            <template v-else-if="!uploadModal.classifyResult">
              <button
                type="button"
                class="bz-btn-primary h-9 px-4 text-[12.5px]"
                :disabled="uploadModal.classifying || !uploadModal.file"
                @click="runAiUploadClassify"
              >
                {{ uploadModal.classifying ? 'AI 分类推理中...' : 'AI 解析并分类' }}
              </button>
            </template>

            <template v-else>
              <button
                type="button"
                class="bz-btn-secondary h-9 px-3.5 text-[12.5px]"
                :disabled="saving || uploadModal.classifying || !uploadModal.file"
                @click="runAiUploadClassify"
              >
                重新分类
              </button>
              <button
                type="button"
                class="bz-btn-primary h-9 px-4 text-[12.5px]"
                :disabled="saving"
                @click="confirmAiClassifiedUpload"
              >
                {{ saving ? '保存入库中...' : '确认分类并保存入库' }}
              </button>
            </template>
          </div>
        </div>
      </div>
    </div>

    <!-- =================================================================
         MODAL 5: 新建 / 编辑强制规章 Rules（含 AI 一键编译 SpEL）
         ================================================================= -->
    <div v-if="ruleModal.open" class="fixed inset-0 modal-scrim z-50 flex items-center justify-center p-4">
      <div class="glass-modal w-full max-w-2xl max-h-[90vh] flex flex-col overflow-hidden animate-in">
        <div class="px-5 py-3.5 border-b border-slate-200 flex items-center justify-between">
          <h3 class="text-[15px] font-semibold text-slate-900">
            {{ ruleModal.editing ? '编辑强制规章' : '新建强制规章' }}
          </h3>
          <button type="button" class="bz-btn-ghost w-8 h-8" @click="ruleModal.open = false">✕</button>
        </div>

        <div class="p-5 overflow-y-auto space-y-3.5 text-[12.5px]">
          <div class="grid grid-cols-1 sm:grid-cols-2 gap-3">
            <label class="space-y-1 block">
              <span class="text-[12px] font-medium text-slate-700">规章编码 *</span>
              <input
                v-model="ruleModal.form.ruleCode"
                :disabled="ruleModal.editing"
                type="text"
                placeholder="如 RULE-SAFE-02"
                class="bz-input w-full h-9 px-3 font-mono text-[12px]"
              />
            </label>
            <label class="space-y-1 block">
              <span class="text-[12px] font-medium text-slate-700">规章名称 *</span>
              <input v-model="ruleModal.form.ruleName" type="text" placeholder="如 备用车电量红线" class="bz-input w-full h-9 px-3 text-[12.5px]" />
            </label>
          </div>

          <div class="grid grid-cols-1 sm:grid-cols-3 gap-3">
            <label class="space-y-1 block">
              <span class="text-[12px] font-medium text-slate-700">所属知识库 *</span>
              <select v-model="ruleModal.form.kbId" class="bz-input w-full h-9 px-2.5 text-[12px]">
                <option v-for="kb in spaces" :key="kb.kbId" :value="kb.kbId">{{ kb.kbName }}</option>
              </select>
            </label>
            <label class="space-y-1 block">
              <span class="text-[12px] font-medium text-slate-700">强制级别</span>
              <select v-model="ruleModal.form.enforcementLevel" class="bz-input w-full h-9 px-2.5 text-[12px]">
                <option value="HARD_BLOCK">红线阻断 (HARD_BLOCK)</option>
                <option value="WARN_CONFIRM">预警确认 (WARN_CONFIRM)</option>
              </select>
            </label>
            <label class="space-y-1 block">
              <span class="text-[12px] font-medium text-slate-700">绑定动作 (Action)</span>
              <select v-model="ruleModal.form.boundActionCode" class="bz-input w-full h-9 px-2.5 text-[12px]">
                <option value="">不限定（通用）</option>
                <option v-for="a in actionOptions" :key="a.actionCode" :value="a.actionCode">
                  {{ a.actionName }} ({{ a.actionCode }})
                </option>
              </select>
            </label>
          </div>

          <label class="space-y-1 block">
            <span class="text-[12px] font-medium text-slate-700">红头文件文号 *</span>
            <input v-model="ruleModal.form.docRefNo" type="text" placeholder="如 交集安字〔2026〕12号 第12条" class="bz-input w-full h-9 px-3 text-[12px]" />
          </label>

          <div class="space-y-1.5">
            <div class="flex flex-wrap gap-2 items-center justify-between">
              <span class="text-[12px] font-medium text-slate-700">红头文件条款原文 *</span>
              <ModelPicker :disabled="compilingSpel"/>
              <button
                type="button"
                class="bz-btn-secondary h-7 px-2.5 text-[11.5px] text-blue-700 border-blue-200 hover:bg-blue-50"
                :disabled="compilingSpel || !ruleModal.form.originalText.trim()"
                @click="compileSpelFromOriginalText"
              >
                {{ compilingSpel ? '编译中...' : 'AI 编译为 SpEL' }}
              </button>
            </div>
            <textarea
              v-model="ruleModal.form.originalText"
              rows="3"
              placeholder="粘贴制度原文条款，可点击右上角自动编译为可执行 SpEL 表达式..."
              class="bz-input w-full p-2.5 text-[12.5px]"
            ></textarea>
          </div>

          <div class="space-y-1.5">
            <div class="flex items-center justify-between">
              <span class="text-[12px] font-medium text-slate-700">Java SpEL 沙箱表达式（命中违规时返回 true）*</span>
              <button
                type="button"
                class="bz-btn-ghost h-7 px-2 text-[11.5px]"
                @click="quickValidateModalSpel"
              >
                语法预检
              </button>
            </div>
            <textarea
              v-model="ruleModal.form.spelExpression"
              rows="2"
              placeholder="#form.backupVehicleSoc != null && #form.backupVehicleSoc < 60"
              class="bz-input w-full p-2.5 font-mono text-[12px]"
            ></textarea>
            <div v-if="ruleModal.syntaxNotice" class="text-[11.5px]" :class="ruleModal.syntaxOk ? 'text-emerald-700' : 'text-red-700'">
              {{ ruleModal.syntaxNotice }}
            </div>
          </div>

          <label class="space-y-1 block">
            <span class="text-[12px] font-medium text-slate-700">触发红线拦回提示文案 *</span>
            <input
              v-model="ruleModal.form.violationMessage"
              type="text"
              placeholder="触发红线 [RULE-xxx]：..."
              class="bz-input w-full h-9 px-3 text-[12.5px]"
            />
          </label>
        </div>

        <div class="px-5 py-3 border-t border-slate-200 flex items-center justify-end gap-2 bg-[#FAFBFD]">
          <button type="button" class="bz-btn-secondary h-9 px-4 text-[12.5px]" @click="ruleModal.open = false">取消</button>
          <button type="button" class="bz-btn-primary h-9 px-4 text-[12.5px]" :disabled="saving" @click="saveRule">
            {{ saving ? '保存中...' : '保存规章' }}
          </button>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import BusinessLink from '@/components/BusinessLink.vue'
import BusinessText from '@/components/BusinessText.vue'
import {lookup,type Info} from '@/components/business'
function ruleInfo(r:Pick<RuleItem,'ruleName'|'ruleCode'|'originalText'> & Partial<RuleItem>):Info{
  return {title:r.ruleName,code:r.ruleCode,kind:'业务规章',description:r.originalText,version:r.ruleVersion,source:r.docRefNo}
}
function actionInfo(r:RuleItem):Info{
  const code=r.boundActionCode!
  const title=r.boundActionName || actionOptions.value.find(a=>a.actionCode===code)?.actionName || lookup(code).title
  return {title,kind:'绑定动作',description:'办理此业务时会核验「'+r.ruleName+'」。',code}
}
import ModelPicker from '@/components/ModelPicker.vue'
import {useModels} from '@/stores/models'
import { ref, computed, watch, onBeforeUnmount } from 'vue'
import http, { extractIntercept, type ApiResponse } from '@/api/http'
import { useAuthStore } from '@/stores/auth'
import ThinkingProcessPanel, { type ThinkingStage } from '@/components/ThinkingProcessPanel.vue'
import { consumePostSseStream, modelDisplayName } from '@/utils/reasoning'

interface KbSpace {
  id: number
  kbId: string
  kbName: string
  industryDomain: string
  docType: 'SOP' | 'RULES'
  sceneDescription: string
  securityLevel: 'PUBLIC' | 'INTERNAL' | 'CONFIDENTIAL'
  ownerDeptCode: string
  tags: string[]
  status: string
  authorized: boolean
  chunkCount: number
  ruleCount: number
  authorizedRoleCodes: string[]
  updatedAt?: string
}

interface KbChunk {
  chunkCode: string
  kbId: string
  kbName: string
  docType: string
  docTitle: string
  docRefNo: string
  content: string
  securityLevel: string
  tags: string[]
  sourceFileName?: string
  effectiveDate?: string
  status?: string
}

interface RuleItem {
  ruleCode: string
  ruleName: string
  kbId: string
  kbName: string
  kbAuthorized: boolean
  docRefNo: string
  originalText: string
  spelExpression: string
  enforcementLevel: 'HARD_BLOCK' | 'WARN_CONFIRM'
  boundActionCode?: string
  boundActionName?: string
  violationMessage: string
  status: 'ACTIVE' | 'DISABLED'
  industryDomain: string
  targetObjectType?: string
  sourceChunkCode?: string
  ruleVersion?: number
  hasPrevious?: boolean
  samplePayload?: Record<string, unknown>
}

interface DeptOption {
  deptCode: string
  deptName: string
}

interface ActionOption {
  actionCode: string
  actionName: string
}

interface RouteResult {
  query: string
  intentSummary?: string
  suggestedAnswer?: string
  extractedTerms?: string[]
  elapsedMs: number
  llmUsed?: boolean
  model?: string
  reasoningContent?: string
  llmError?: string | null
  routedKbs: Array<{
    kbId: string
    kbName: string
    score: number
    routeReason?: string
    matchedChunks: KbChunk[]
  }>
  blockedKbs: Array<{
    kbId: string
    kbName: string
    securityLevel: string
    blockReason: string
  }>
  matchedRules: Array<{
    ruleCode: string
    ruleName: string
    originalText: string
  }>
}

interface UploadClassifyResult {
  uploadSessionId: string
  fileName: string
  extension: string
  charCount: number
  pageCount: number
  estimatedChunkCount: number
  textPreview?: string
  matchMode: 'EXISTING' | 'CREATE_NEW'
  targetKbId: string
  targetKbName: string
  confidence: number
  reason: string
  summary?: string
  suggestedDocRefNo?: string
  suggestedDocType?: 'RULES' | 'SOP'
  suggestedSecurityLevel?: 'PUBLIC' | 'INTERNAL' | 'CONFIDENTIAL'
  suggestedTags?: string[]
  alternativeKbIds?: string[]
  suggestedNewKb?: {
    kbId: string
    kbName: string
    industryDomain: string
    docType: 'RULES' | 'SOP'
    securityLevel: 'PUBLIC' | 'INTERNAL' | 'CONFIDENTIAL'
    sceneDescription: string
    tags: string[]
  }
  llmUsed?: boolean
  model?: string
  elapsedMs?: number
  reasoningContent?: string
  llmError?: string | null
}

const auth = useAuthStore()

const activeTab = ref<'spaces' | 'rules' | 'routing'>('spaces')
const loading = ref(false)
const saving = ref(false)

const spaces = ref<KbSpace[]>([])
const rules = ref<RuleItem[]>([])
const chunks = ref<KbChunk[]>([])
const chunksLoading = ref(false)
const deptOptions = ref<DeptOption[]>([])
const actionOptions = ref<ActionOption[]>([])

const selectedKbId = ref('')
const kbInnerTab = ref<'chunks' | 'rules'>('chunks')
const kbMoreOpen = ref(false)
const chunkKeyword = ref('')

const spaceFilter = ref({
  keyword: '',
  domain: 'ALL',
  docType: 'ALL' as 'ALL' | 'RULES' | 'SOP'
})

const ruleFilter = ref({
  keyword: '',
  kbId: 'ALL',
  level: 'ALL',
  includeInactive: false
})

const selectedRuleCode = ref('')
const ruleInspectorOpen = ref(true)
const sandboxJson = ref('{\n  "backupVehicleSoc": 52\n}')
const sandboxRunning = ref(false)
const sandboxResult = ref<{ valid: boolean; triggered: boolean; message: string; elapsedMs: number } | null>(null)
const impactRunning = ref(false)
const impactResult = ref<{
  scannedOpenTickets: number
  hitCount: number
  elapsedMs: number
  affectedInstances: Array<{ instanceCode: string; title: string; depotName: string }>
} | null>(null)

const routeQuery = ref('')
const models=useModels()
const routeLoading = ref(false)
const routeResult = ref<RouteResult | null>(null)
const routeStreamStage = ref('PREPARE')
const routeStreamStageLabel = ref('')
const routeStreamReasoning = ref('')
const routeElapsedSec = ref(0)
let routeTimer: ReturnType<typeof setInterval> | null = null
let routeAbortController: AbortController | null = null

const routeStages: ThinkingStage[] = [
  { key: 'PREPARE', label: '装载目录' },
  { key: 'THINKING', label: '语义推理' },
  { key: 'GENERATING', label: '生成路由' },
  { key: 'VERIFYING', label: 'ACL 核验' }
]

const uploadClassifyStages: ThinkingStage[] = [
  { key: 'PARSING', label: '解析正文' },
  { key: 'THINKING', label: '分类推理' },
  { key: 'GENERATING', label: '生成建议' },
  { key: 'DONE', label: '待确认保存' }
]

const routeSamples = [
  '公交备用车电量不足60%能顶班吗',
  '大额招采标底50万元查询',
  '水务泵站压力跌破0.28MPa怎么切泵',
  '夜间充电电池温度超过55℃处置',
  '暴雨积水超过25cm能涉水吗'
]

const canManage = computed(() => {
  const u = auth.currentUser
  if (!u) return false
  if (u.roleCode === 'CONFIG_ADMIN' || u.roleCodes?.includes('CONFIG_ADMIN')) return true
  return Boolean(u.allowedMenus?.includes('iam') || u.allowedMenus?.includes('ontology'))
})

const authorizedCount = computed(() => spaces.value.filter((s) => s.authorized).length)
const activeRuleCount = computed(() => rules.value.filter((r) => r.status === 'ACTIVE').length)

const filteredSpaces = computed(() => {
  const kw = spaceFilter.value.keyword.trim().toLowerCase()
  return spaces.value.filter((kb) => {
    if (spaceFilter.value.domain !== 'ALL' && kb.industryDomain !== spaceFilter.value.domain) return false
    if (spaceFilter.value.docType !== 'ALL' && kb.docType !== spaceFilter.value.docType) return false
    if (kw) {
      const hay = `${kb.kbId} ${kb.kbName} ${kb.sceneDescription} ${kb.tags.join(' ')}`.toLowerCase()
      if (!hay.includes(kw)) return false
    }
    return true
  })
})

const selectedKb = computed(() => spaces.value.find((s) => s.kbId === selectedKbId.value) || null)
const selectedKbRules = computed(() => rules.value.filter((r) => r.kbId === selectedKbId.value))

const filteredRules = computed(() => {
  const kw = ruleFilter.value.keyword.trim().toLowerCase()
  return rules.value.filter((r) => {
    if (ruleFilter.value.kbId !== 'ALL' && r.kbId !== ruleFilter.value.kbId) return false
    if (ruleFilter.value.level !== 'ALL' && r.enforcementLevel !== ruleFilter.value.level) return false
    if (kw) {
      const hay = `${r.ruleCode} ${r.ruleName} ${r.docRefNo} ${r.kbName} ${r.originalText}`.toLowerCase()
      if (!hay.includes(kw)) return false
    }
    return true
  })
})

const selectedRule = computed(() => rules.value.find((r) => r.ruleCode === selectedRuleCode.value) || null)

function domainLabel(code: string) {
  return auth.domainLabelMap[code] || code
}

function deptLabel(code: string) {
  return auth.deptLabelMap[code] || code || '集团总部'
}

function formatRoleNames(codes: string[]) {
  if (!codes || codes.length === 0) return ''
  return codes
    .map((c) => auth.systemRoles.find((r) => r.roleCode === c)?.roleName || c)
    .join('、')
}

async function loadCatalog() {
  const res = await http.get<ApiResponse<KbSpace[]>>('/kb/catalog')
  spaces.value = res.data.data || []
  if (!selectedKbId.value || !spaces.value.some((s) => s.kbId === selectedKbId.value)) {
    selectedKbId.value = spaces.value[0]?.kbId || ''
  }
}

async function loadRules() {
  const res = await http.get<ApiResponse<RuleItem[]>>('/rules', {
    params: { includeInactive: ruleFilter.value.includeInactive }
  })
  rules.value = res.data.data || []
  if (!selectedRuleCode.value || !rules.value.some((r) => r.ruleCode === selectedRuleCode.value)) {
    const first = rules.value[0]
    if (first) selectRule(first)
  }
}

async function loadChunksForSelected() {
  const kb = selectedKb.value
  if (!kb || !kb.authorized) {
    chunks.value = []
    return
  }
  chunksLoading.value = true
  try {
    const res = await http.get<ApiResponse<KbChunk[]>>(`/kb/spaces/${encodeURIComponent(kb.kbId)}/chunks`, {
      params: chunkKeyword.value.trim() ? { keyword: chunkKeyword.value.trim() } : {}
    })
    chunks.value = res.data.data || []
  } catch (err) {
    chunks.value = []
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
  } finally {
    chunksLoading.value = false
  }
}

async function loadMetaDictionaries() {
  try {
    const [deptRes, schemaRes] = await Promise.all([
      http.get<ApiResponse<{ flat?: DeptOption[] }>>('/iam/departments/options'),
      http.get<ApiResponse<ActionOption[]>>('/ontology/schemas').catch(() => ({ data: { data: [] } }))
    ])
    deptOptions.value = deptRes.data.data?.flat || []
    actionOptions.value = schemaRes.data.data || []
  } catch {
    // non-fatal
  }
}

async function reloadAll() {
  loading.value = true
  try {
    await Promise.all([loadCatalog(), loadRules(), loadMetaDictionaries(), auth.loadKbStats()])
    await loadChunksForSelected()
  } finally {
    loading.value = false
  }
}

function selectKb(kbId: string) {
  kbMoreOpen.value = false
  selectedKbId.value = kbId
  chunkKeyword.value = ''
  loadChunksForSelected()
}

function selectRule(r: RuleItem) {
  selectedRuleCode.value = r.ruleCode
  sandboxResult.value = null
  impactResult.value = null
  sandboxJson.value = JSON.stringify(r.samplePayload || { severity: 'HIGH' }, null, 2)
}

function jumpToRuleInspector(r: RuleItem) {
  selectRule(r)
  activeTab.value = 'rules'
  ruleInspectorOpen.value = true
}

function jumpToRuleByCode(code: string) {
  const found = rules.value.find((r) => r.ruleCode === code)
  if (found) jumpToRuleInspector(found)
}

async function testSearchKb(kbId: string) {
  try {
    const res = await http.get<ApiResponse<KbChunk[]>>('/kb/search', { params: { kbId } })
    const count = res.data.data?.length || 0
    auth.showToast(`KB-ACL 鉴权通过：已检索到 ${count} 条切片`, 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
  }
}

async function runSandboxTest() {
  if (!selectedRule.value) return
  let parsed: Record<string, unknown> = {}
  try {
    parsed = sandboxJson.value.trim() ? JSON.parse(sandboxJson.value) : {}
  } catch {
    auth.showToast('试算 JSON 格式有误，请检查括号与引号', 'danger')
    return
  }
  sandboxRunning.value = true
  try {
    const res = await http.post<ApiResponse<{ valid: boolean; triggered: boolean; message: string; elapsedMs: number }>>(
      '/rules/validate-spel',
      {
        spelExpression: selectedRule.value.spelExpression,
        samplePayload: parsed
      }
    )
    sandboxResult.value = res.data.data
  } catch (err: any) {
    auth.showToast(err?.response?.data?.message || '沙箱试算失败', 'danger')
  } finally {
    sandboxRunning.value = false
  }
}

async function runImpactScan() {
  if (!selectedRule.value) return
  impactRunning.value = true
  try {
    const res = await http.post<ApiResponse<typeof impactResult.value>>('/rules/impact-scan', {
      spelExpression: selectedRule.value.spelExpression,
      industryDomain: selectedRule.value.industryDomain || 'ALL'
    })
    impactResult.value = res.data.data
  } catch (err: any) {
    auth.showToast(err?.response?.data?.message || '影响面扫描失败', 'danger')
  } finally {
    impactRunning.value = false
  }
}

function cancelRouteStream() {
  if (routeAbortController) {
    routeAbortController.abort()
    routeAbortController = null
  }
}

async function runRouteTest() {
  if (!routeQuery.value.trim()) {
    auth.showToast('请输入测试问句', 'amber')
    return
  }
  cancelRouteStream()
  routeLoading.value = true
  routeResult.value = null
  routeStreamStage.value = 'PREPARE'
  routeStreamStageLabel.value = '正在装载知识库目录与权限上下文'
  routeStreamReasoning.value = ''
  routeElapsedSec.value = 0
  routeAbortController = new AbortController()
  routeTimer = setInterval(() => {
    routeElapsedSec.value += 1
  }, 1000)

  try {
    const done = await consumePostSseStream(
      '/api/kb/route-test-stream',
      JSON.stringify({ query: routeQuery.value.trim(), ...models.params }),
      {
        contentType: 'application/json',
        signal: routeAbortController.signal,
        callbacks: {
          onStage(st) {
            if (st.stage) routeStreamStage.value = st.stage
            if (st.label) routeStreamStageLabel.value = st.label
          },
          onReasoning(delta) {
            routeStreamReasoning.value += delta
          }
        }
      }
    )
    if (!done) {
      throw new Error('路由试算连接提前中断，未收到结果')
    }
    const parsed = done as unknown as RouteResult
    if (!parsed.reasoningContent && routeStreamReasoning.value) {
      parsed.reasoningContent = routeStreamReasoning.value
    }
    routeResult.value = parsed
  } catch (err: any) {
    if (err instanceof DOMException && err.name === 'AbortError') {
      auth.showToast('已取消本次路由试算', 'info')
    } else {
      auth.showToast(err?.message || err?.response?.data?.message || '路由试算失败', 'danger')
    }
  } finally {
    routeLoading.value = false
    routeAbortController = null
    if (routeTimer) {
      clearInterval(routeTimer)
      routeTimer = null
    }
  }
}

/* =====================================================================
   MODAL 1: 新建 / 编辑知识库
   ===================================================================== */
const spaceModal = ref({
  open: false,
  editing: false,
  form: {
    kbId: '',
    kbName: '',
    industryDomain: 'GENERAL',
    docType: 'RULES' as 'RULES' | 'SOP',
    securityLevel: 'INTERNAL' as 'PUBLIC' | 'INTERNAL' | 'CONFIDENTIAL',
    ownerDeptCode: 'GROUP_HQ',
    sceneDescription: '',
    tagsText: '',
    authorizedRoleCodes: ['CONFIG_ADMIN'] as string[]
  }
})

function openCreateSpace() {
  spaceModal.value = {
    open: true,
    editing: false,
    form: {
      kbId: '',
      kbName: '',
      industryDomain: auth.industryDomains[0]?.domainCode || 'GENERAL',
      docType: 'RULES',
      securityLevel: 'INTERNAL',
      ownerDeptCode: deptOptions.value[0]?.deptCode || 'GROUP_HQ',
      sceneDescription: '',
      tagsText: '',
      authorizedRoleCodes: ['CONFIG_ADMIN', 'GROUP_SUPERVISOR']
    }
  }
}

function openEditSpace(kb: KbSpace) {
  spaceModal.value = {
    open: true,
    editing: true,
    form: {
      kbId: kb.kbId,
      kbName: kb.kbName,
      industryDomain: kb.industryDomain,
      docType: kb.docType,
      securityLevel: kb.securityLevel,
      ownerDeptCode: kb.ownerDeptCode || 'GROUP_HQ',
      sceneDescription: kb.sceneDescription,
      tagsText: kb.tags.join(', '),
      authorizedRoleCodes: Array.from(new Set([...kb.authorizedRoleCodes, 'CONFIG_ADMIN']))
    }
  }
}

async function saveSpace() {
  const f = spaceModal.value.form
  if (!f.kbId.trim() || !f.kbName.trim()) {
    auth.showToast('请填写知识库编码与名称', 'amber')
    return
  }
  saving.value = true
  try {
    const payload = {
      kbId: f.kbId.trim().toUpperCase(),
      kbName: f.kbName.trim(),
      industryDomain: f.industryDomain,
      docType: f.docType,
      securityLevel: f.securityLevel,
      ownerDeptCode: f.ownerDeptCode,
      sceneDescription: f.sceneDescription.trim(),
      tags: f.tagsText.split(/[,，]/).map((s) => s.trim()).filter(Boolean),
      authorizedRoleCodes: f.authorizedRoleCodes
    }
    if (spaceModal.value.editing) {
      await http.put(`/kb/spaces/${encodeURIComponent(payload.kbId)}`, payload)
      auth.showToast(`已更新知识库 ${payload.kbName}`, 'success')
    } else {
      await http.post('/kb/spaces', payload)
      selectedKbId.value = payload.kbId
      auth.showToast(`已新建知识库 ${payload.kbName}`, 'success')
    }
    spaceModal.value.open = false
    await reloadAll()
  } catch (err: any) {
    auth.showToast(err?.response?.data?.message || '保存知识库失败', 'danger')
  } finally {
    saving.value = false
  }
}

async function handleDeleteSpace(kb: KbSpace) {
  if (!window.confirm(`确认删除知识库「${kb.kbName} (${kb.kbId})」及其下所有文档切片？`)) return
  try {
    await http.delete(`/kb/spaces/${encodeURIComponent(kb.kbId)}`)
    auth.showToast(`已删除知识库 ${kb.kbName}`, 'success')
    if (selectedKbId.value === kb.kbId) selectedKbId.value = ''
    await reloadAll()
  } catch (err: any) {
    auth.showToast(err?.response?.data?.message || '删除知识库失败', 'danger')
  }
}

/* =====================================================================
   MODAL 2: 角色授权（KB-ACL）
   ===================================================================== */
const roleModal = ref({
  open: false,
  kbId: '',
  kbName: '',
  roleCodes: [] as string[]
})

function openRoleModal(kb: KbSpace) {
  roleModal.value = {
    open: true,
    kbId: kb.kbId,
    kbName: kb.kbName,
    roleCodes: Array.from(new Set([...kb.authorizedRoleCodes, 'CONFIG_ADMIN']))
  }
}

async function saveRoleAcl() {
  saving.value = true
  try {
    await http.put(`/kb/spaces/${encodeURIComponent(roleModal.value.kbId)}/roles`, {
      roleCodes: roleModal.value.roleCodes
    })
    roleModal.value.open = false
    auth.showToast('角色 KB-ACL 授权已实时生效', 'success')
    await auth.refreshCurrentUser()
    await reloadAll()
  } catch (err: any) {
    auth.showToast(err?.response?.data?.message || '角色授权同步失败', 'danger')
  } finally {
    saving.value = false
  }
}

/* =====================================================================
   MODAL 3: 文档切片 CRUD
   ===================================================================== */
const chunkModal = ref({
  open: false,
  editing: false,
  chunkCode: '',
  form: {
    docTitle: '',
    docRefNo: '',
    effectiveDate: new Date().toISOString().slice(0, 10),
    tagsText: '',
    content: ''
  }
})

function openCreateChunk() {
  chunkModal.value = {
    open: true,
    editing: false,
    chunkCode: '',
    form: {
      docTitle: '',
      docRefNo: '',
      effectiveDate: new Date().toISOString().slice(0, 10),
      tagsText: '',
      content: ''
    }
  }
}

function openEditChunk(ch: KbChunk) {
  chunkModal.value = {
    open: true,
    editing: true,
    chunkCode: ch.chunkCode,
    form: {
      docTitle: ch.docTitle,
      docRefNo: ch.docRefNo || '',
      effectiveDate: ch.effectiveDate || new Date().toISOString().slice(0, 10),
      tagsText: (ch.tags || []).join(', '),
      content: ch.content
    }
  }
}

async function saveChunk() {
  if (!selectedKb.value) return
  const f = chunkModal.value.form
  if (!f.docTitle.trim() || !f.content.trim()) {
    auth.showToast('请填写文档标题与正文内容', 'amber')
    return
  }
  saving.value = true
  try {
    const payload = {
      docTitle: f.docTitle.trim(),
      docRefNo: f.docRefNo.trim(),
      effectiveDate: f.effectiveDate,
      tags: f.tagsText.split(/[,，]/).map((s) => s.trim()).filter(Boolean),
      content: f.content.trim()
    }
    if (chunkModal.value.editing) {
      await http.put(`/kb/chunks/${encodeURIComponent(chunkModal.value.chunkCode)}`, payload)
      auth.showToast('文档切片已更新', 'success')
    } else {
      await http.post(`/kb/spaces/${encodeURIComponent(selectedKb.value.kbId)}/chunks`, payload)
      auth.showToast('已新增文档切片', 'success')
    }
    chunkModal.value.open = false
    await loadCatalog()
    await loadChunksForSelected()
  } catch (err: any) {
    auth.showToast(err?.response?.data?.message || '保存文档切片失败', 'danger')
  } finally {
    saving.value = false
  }
}

async function handleDeleteChunk(ch: KbChunk) {
  if (!window.confirm(`确认删除文档切片「${ch.docTitle}」？`)) return
  try {
    await http.delete(`/kb/chunks/${encodeURIComponent(ch.chunkCode)}`)
    auth.showToast('已删除文档切片', 'success')
    await loadCatalog()
    await loadChunksForSelected()
  } catch (err: any) {
    auth.showToast(err?.response?.data?.message || '删除失败', 'danger')
  }
}

/* =====================================================================
   MODAL 4: 制度文件上传解析入库（可选 AI 自动分类 + 思考过程 + 用户确认保存）
   ===================================================================== */
let uploadClassifyTimer: ReturnType<typeof setInterval> | null = null
let uploadClassifyAbort: AbortController | null = null

const uploadModal = ref({
  open: false,
  mode: 'AI' as 'AI' | 'MANUAL',

  manualKbId: '',
  file: null as File | null,
  docRefNo: '',
  effectiveDate: new Date().toISOString().slice(0, 10),
  tagsText: '',
  autoSplit: true,
  classifying: false,
  streamStage: 'PARSING',
  streamStageLabel: '',
  streamReasoning: '',
  elapsedSec: 0,
  classifyResult: null as UploadClassifyResult | null,
  confirmCreateNew: false,
  confirmKbId: '',
  newKb: {
    kbId: '',
    kbName: '',
    industryDomain: 'GENERAL',
    docType: 'RULES' as 'RULES' | 'SOP',
    securityLevel: 'INTERNAL' as 'PUBLIC' | 'INTERNAL' | 'CONFIDENTIAL',
    sceneDescription: '',
    tags: [] as string[]
  }
})

function cancelUploadClassifyStream() {
  if (uploadClassifyAbort) {
    uploadClassifyAbort.abort()
    uploadClassifyAbort = null
  }
}

function openUploadModal(mode: 'AI' | 'MANUAL' = 'AI', targetKbId?: string) {
  cancelUploadClassifyStream()
  const fallbackKb = targetKbId || selectedKbId.value || spaces.value[0]?.kbId || ''
  uploadModal.value = {
    open: true,
    mode,

    manualKbId: fallbackKb,
    file: null,
    docRefNo: '',
    effectiveDate: new Date().toISOString().slice(0, 10),
    tagsText: '',
    autoSplit: true,
    classifying: false,
    streamStage: 'PARSING',
    streamStageLabel: '',
    streamReasoning: '',
    elapsedSec: 0,
    classifyResult: null,
    confirmCreateNew: false,
    confirmKbId: fallbackKb,
    newKb: {
      kbId: '',
      kbName: '',
      industryDomain: auth.industryDomains[0]?.domainCode || 'GENERAL',
      docType: 'RULES',
      securityLevel: 'INTERNAL',
      sceneDescription: '',
      tags: []
    }
  }
}

function closeUploadModal() {
  cancelUploadClassifyStream()
  uploadModal.value.open = false
}

function onUploadFileChange(e: Event) {
  const input = e.target as HTMLInputElement
  uploadModal.value.file = input.files?.[0] || null
  // 切换新文件时重置上次 AI 分类结果，避免误将旧结果提交
  uploadModal.value.classifyResult = null
  uploadModal.value.streamReasoning = ''
}

async function submitManualUploadFile() {
  const kbId = uploadModal.value.manualKbId || selectedKb.value?.kbId
  if (!kbId || !uploadModal.value.file) return
  saving.value = true
  try {
    const fd = new FormData()
    fd.append('file', uploadModal.value.file)
    if (uploadModal.value.docRefNo.trim()) fd.append('docRefNo', uploadModal.value.docRefNo.trim())
    if (uploadModal.value.effectiveDate) fd.append('effectiveDate', uploadModal.value.effectiveDate)
    fd.append('autoSplit', String(uploadModal.value.autoSplit))

    const res = await http.post<ApiResponse<{ importedCount: number; fileName: string }>>(
      `/kb/spaces/${encodeURIComponent(kbId)}/upload`,
      fd,
      { headers: { 'Content-Type': 'multipart/form-data' } }
    )
    uploadModal.value.open = false
    selectedKbId.value = kbId
    auth.showToast(`已从 ${res.data.data.fileName} 解析导入 ${res.data.data.importedCount} 条切片`, 'success')
    await loadCatalog()
    await loadChunksForSelected()
  } catch (err: any) {
    auth.showToast(err?.response?.data?.message || '文件解析导入失败', 'danger')
  } finally {
    saving.value = false
  }
}

async function runAiUploadClassify() {
  if (!uploadModal.value.file) return
  cancelUploadClassifyStream()
  uploadModal.value.classifying = true
  uploadModal.value.classifyResult = null
  uploadModal.value.streamStage = 'PARSING'
  uploadModal.value.streamStageLabel = '正在解析上传文件正文与结构'
  uploadModal.value.streamReasoning = ''
  uploadModal.value.elapsedSec = 0
  uploadClassifyAbort = new AbortController()
  uploadClassifyTimer = setInterval(() => {
    uploadModal.value.elapsedSec += 1
  }, 1000)

  try {
    const fd = new FormData()
    fd.append('file', uploadModal.value.file)
    fd.append('model', models.selected)
    fd.append('reasoningEffort', models.effort)
    if (selectedKbId.value) fd.append('hintKbId', selectedKbId.value)

    const done = await consumePostSseStream('/api/kb/upload-classify-stream', fd, {
      signal: uploadClassifyAbort.signal,
      callbacks: {
        onStage(st) {
          if (st.stage) uploadModal.value.streamStage = st.stage
          if (st.label) uploadModal.value.streamStageLabel = st.label
        },
        onReasoning(delta) {
          uploadModal.value.streamReasoning += delta
        }
      }
    })
    if (!done) {
      throw new Error('智能分类连接提前中断，未收到分类结果')
    }
    const res = done as unknown as UploadClassifyResult
    if (!res.reasoningContent && uploadModal.value.streamReasoning) {
      res.reasoningContent = uploadModal.value.streamReasoning
    }
    uploadModal.value.classifyResult = res
    uploadModal.value.confirmCreateNew = res.matchMode === 'CREATE_NEW'
    uploadModal.value.confirmKbId =
      res.matchMode === 'EXISTING' && spaces.value.some((s) => s.kbId === res.targetKbId)
        ? res.targetKbId
        : spaces.value[0]?.kbId || ''
    if (res.suggestedDocRefNo && !uploadModal.value.docRefNo.trim()) {
      uploadModal.value.docRefNo = res.suggestedDocRefNo
    }
    uploadModal.value.tagsText = (res.suggestedTags || []).join(', ')
    if (res.suggestedNewKb) {
      uploadModal.value.newKb = {
        kbId: res.suggestedNewKb.kbId || '',
        kbName: res.suggestedNewKb.kbName || '',
        industryDomain: res.suggestedNewKb.industryDomain || auth.industryDomains[0]?.domainCode || 'GENERAL',
        docType: res.suggestedNewKb.docType || 'RULES',
        securityLevel: res.suggestedNewKb.securityLevel || 'INTERNAL',
        sceneDescription: res.suggestedNewKb.sceneDescription || '',
        tags: res.suggestedNewKb.tags || []
      }
    }
    auth.showToast(`${modelDisplayName(res.model)} 已完成自动分类，请核对后点击确认保存`, 'info')
  } catch (err: any) {
    if (err instanceof DOMException && err.name === 'AbortError') {
      auth.showToast('已取消本次 AI 分类', 'info')
    } else {
      auth.showToast(err?.message || 'AI 智能分类失败', 'danger')
    }
  } finally {
    uploadModal.value.classifying = false
    uploadClassifyAbort = null
    if (uploadClassifyTimer) {
      clearInterval(uploadClassifyTimer)
      uploadClassifyTimer = null
    }
  }
}

async function confirmAiClassifiedUpload() {
  const res = uploadModal.value.classifyResult
  if (!res) return
  if (uploadModal.value.confirmCreateNew) {
    if (!uploadModal.value.newKb.kbId.trim() || !uploadModal.value.newKb.kbName.trim()) {
      auth.showToast('请填写新建知识库的编码与名称', 'amber')
      return
    }
  } else if (!uploadModal.value.confirmKbId) {
    auth.showToast('请选择要归入的目标知识库', 'amber')
    return
  }

  saving.value = true
  try {
    const tags = uploadModal.value.tagsText
      .split(/[,，]/)
      .map((s) => s.trim())
      .filter(Boolean)

    const confirmRes = await http.post<
      ApiResponse<{ kbId: string; kbName: string; createdNewSpace: boolean; fileName: string; importedCount: number }>
    >('/kb/upload-confirm', {
      uploadSessionId: res.uploadSessionId,
      createNewKb: uploadModal.value.confirmCreateNew,
      kbId: uploadModal.value.confirmKbId,
      newKb: uploadModal.value.confirmCreateNew
        ? {
            ...uploadModal.value.newKb,
            kbId: uploadModal.value.newKb.kbId.trim().toUpperCase(),
            kbName: uploadModal.value.newKb.kbName.trim(),
            tags
          }
        : undefined,
      docRefNo: uploadModal.value.docRefNo.trim(),
      effectiveDate: uploadModal.value.effectiveDate,
      autoSplit: uploadModal.value.autoSplit,
      tags
    })

    const data = confirmRes.data.data
    uploadModal.value.open = false
    selectedKbId.value = data.kbId
    auth.showToast(
      data.createdNewSpace
        ? `已新建知识库「${data.kbName}」并导入 ${data.importedCount} 条切片`
        : `已将 ${data.fileName} 归入「${data.kbName}」，共导入 ${data.importedCount} 条切片`,
      'success'
    )
    await reloadAll()
  } catch (err: any) {
    auth.showToast(err?.response?.data?.message || '确认保存入库失败', 'danger')
  } finally {
    saving.value = false
  }
}

onBeforeUnmount(() => {
  cancelRouteStream()
  cancelUploadClassifyStream()
  if (routeTimer) clearInterval(routeTimer)
  if (uploadClassifyTimer) clearInterval(uploadClassifyTimer)
})

/* =====================================================================
   MODAL 5: 强制规章 Rules CRUD + AI 编译 SpEL
   ===================================================================== */
const compilingSpel = ref(false)
const ruleModal = ref({
  open: false,
  editing: false,
  syntaxOk: true,
  syntaxNotice: '',
  form: {
    ruleCode: '',
    ruleName: '',
    kbId: '',
    docRefNo: '',
    originalText: '',
    spelExpression: '',
    enforcementLevel: 'HARD_BLOCK' as 'HARD_BLOCK' | 'WARN_CONFIRM',
    boundActionCode: 'ACTION_DISPATCH_WORKORDER',
    violationMessage: '',
    sourceChunkCode: ''
  }
})

function openCreateRule(prefill?: Partial<typeof ruleModal.value.form>) {
  ruleModal.value = {
    open: true,
    editing: false,
    syntaxOk: true,
    syntaxNotice: '',
    form: {
      ruleCode: prefill?.ruleCode || '',
      ruleName: prefill?.ruleName || '',
      kbId: prefill?.kbId || selectedKbId.value || spaces.value[0]?.kbId || 'KB_BUS_SAFE',
      docRefNo: prefill?.docRefNo || '',
      originalText: prefill?.originalText || '',
      spelExpression: prefill?.spelExpression || '',
      enforcementLevel: prefill?.enforcementLevel || 'HARD_BLOCK',
      boundActionCode: prefill?.boundActionCode ?? 'ACTION_DISPATCH_WORKORDER',
      violationMessage: prefill?.violationMessage || '',
      sourceChunkCode: prefill?.sourceChunkCode || ''
    }
  }
}

function openEditRule(r: RuleItem) {
  ruleModal.value = {
    open: true,
    editing: true,
    syntaxOk: true,
    syntaxNotice: '',
    form: {
      ruleCode: r.ruleCode,
      ruleName: r.ruleName,
      kbId: r.kbId,
      docRefNo: r.docRefNo,
      originalText: r.originalText,
      spelExpression: r.spelExpression,
      enforcementLevel: r.enforcementLevel,
      boundActionCode: r.boundActionCode || '',
      violationMessage: r.violationMessage,
      sourceChunkCode: r.sourceChunkCode || ''
    }
  }
}

function compileChunkToRule(ch: KbChunk) {
  const autoCode = 'RULE-' + ch.chunkCode.replace(/[^A-Z0-9]/gi, '').slice(-6).toUpperCase()
  openCreateRule({
    ruleCode: autoCode,
    ruleName: ch.docTitle.slice(0, 24),
    kbId: ch.kbId,
    docRefNo: ch.docRefNo || ch.chunkCode,
    originalText: ch.content,
    sourceChunkCode: ch.chunkCode
  })
}

async function compileSpelFromOriginalText() {
  const f = ruleModal.value.form
  if (!f.originalText.trim()) return
  compilingSpel.value = true
  try {
    const res = await http.post<
      ApiResponse<{
        ruleName: string
        spelExpression: string
        enforcementLevel: 'HARD_BLOCK' | 'WARN_CONFIRM'
        violationMessage: string
        compilerSource: string
      }>
    >('/rules/compile-from-text', {
      originalText: f.originalText.trim(),
      docRefNo: f.docRefNo.trim(),
      boundActionCode: f.boundActionCode,
      ...models.params
    },{timeout:130000})
    const d = res.data.data
    if (!f.ruleName.trim()) f.ruleName = d.ruleName
    f.spelExpression = d.spelExpression
    f.enforcementLevel = d.enforcementLevel
    f.violationMessage = d.violationMessage
    ruleModal.value.syntaxOk = true
    ruleModal.value.syntaxNotice = `编译成功（${d.compilerSource}）`
  } catch (err: any) {
    auth.showToast(err?.response?.data?.message || '自动编译失败', 'danger')
  } finally {
    compilingSpel.value = false
  }
}

async function quickValidateModalSpel() {
  try {
    const res = await http.post<ApiResponse<{ valid: boolean; message: string }>>('/rules/validate-spel', {
      spelExpression: ruleModal.value.form.spelExpression,
      samplePayload: {}
    })
    ruleModal.value.syntaxOk = res.data.data.valid
    ruleModal.value.syntaxNotice = res.data.data.valid ? 'SpEL 语法与安全沙箱校验通过' : res.data.data.message
  } catch (err: any) {
    ruleModal.value.syntaxOk = false
    ruleModal.value.syntaxNotice = err?.response?.data?.message || '校验失败'
  }
}

async function saveRule() {
  const f = ruleModal.value.form
  if (!f.ruleCode.trim() || !f.ruleName.trim() || !f.spelExpression.trim() || !f.originalText.trim()) {
    auth.showToast('请完整填写规章编码、名称、原文与 SpEL 表达式', 'amber')
    return
  }
  saving.value = true
  try {
    const payload = {
      ruleCode: f.ruleCode.trim().toUpperCase(),
      ruleName: f.ruleName.trim(),
      kbId: f.kbId,
      docRefNo: f.docRefNo.trim() || '企业规章〔2026〕',
      originalText: f.originalText.trim(),
      spelExpression: f.spelExpression.trim(),
      enforcementLevel: f.enforcementLevel,
      boundActionCode: f.boundActionCode || null,
      violationMessage: f.violationMessage.trim() || `触发红线 [${f.ruleCode}]：${f.ruleName}`,
      sourceChunkCode: f.sourceChunkCode || null
    }
    if (ruleModal.value.editing) {
      await http.put(`/rules/${encodeURIComponent(payload.ruleCode)}`, payload)
      auth.showToast(`已更新规章 ${payload.ruleCode}`, 'success')
    } else {
      await http.post('/rules', payload)
      selectedRuleCode.value = payload.ruleCode
      auth.showToast(`已发布强制规章 ${payload.ruleCode}`, 'success')
    }
    ruleModal.value.open = false
    await reloadAll()
  } catch (err: any) {
    auth.showToast(err?.response?.data?.message || '保存规章失败', 'danger')
  } finally {
    saving.value = false
  }
}

async function restoreRule(r:RuleItem) {
  if(!window.confirm('确认恢复 '+r.ruleName+' 的上一版内容及启停状态？当前版本将保留在历史记录中。'))return
  try {
    await http.post('/rules/'+encodeURIComponent(r.ruleCode)+'/restore/'+r.ruleVersion)
    await reloadAll()
    auth.showToast('上一版规章已恢复为新版本','success')
  } catch(err:any) {
    auth.showToast(err?.response?.data?.message || '恢复失败，请刷新版本','danger')
  }
}

async function toggleRuleStatus(r: RuleItem) {
  const next = r.status === 'ACTIVE' ? 'DISABLED' : 'ACTIVE'
  try {
    await http.patch(`/rules/${encodeURIComponent(r.ruleCode)}/status`, { status: next })
    auth.showToast(`规章 ${r.ruleCode} 已${next === 'ACTIVE' ? '启用' : '停用'}`, 'success')
    await reloadAll()
  } catch (err: any) {
    auth.showToast(err?.response?.data?.message || '状态更新失败', 'danger')
  }
}

async function handleDeleteRule(r: RuleItem) {
  if (!window.confirm(`确认删除强制规章「${r.ruleCode} · ${r.ruleName}」？`)) return
  try {
    await http.delete(`/rules/${encodeURIComponent(r.ruleCode)}`)
    auth.showToast(`已删除规章 ${r.ruleCode}`, 'success')
    if (selectedRuleCode.value === r.ruleCode) selectedRuleCode.value = ''
    await reloadAll()
  } catch (err: any) {
    auth.showToast(err?.response?.data?.message || '删除规章失败', 'danger')
  }
}

watch(
  () => auth.currentUser?.userCode,
  (code) => {
    if (code) {
      routeResult.value = null
      reloadAll()
    }
  },
  { immediate: true }
)
</script>
