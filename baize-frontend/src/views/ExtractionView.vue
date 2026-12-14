<template>
  <div class="flex flex-col gap-3 flex-1 min-h-0">
    <!-- Crisp Page Header + Underline Tabs (DESIGN.md: zero redundant subtitle, <= 3 controls) -->
    <section class="bz-surface px-5 pt-3.5 pb-0 shrink-0">
      <div class="flex flex-wrap items-center justify-between gap-3 pb-3">
        <div class="flex items-center gap-3 min-w-0">
          <h2 class="text-[16px] font-semibold tracking-[-0.015em] text-slate-900 truncate">萃取工作台</h2>
        </div>

        <div class="flex items-center gap-2 shrink-0">
          <button
            v-if="pageTab === 'workbench' && (activeDraft || canExtract)"
            type="button"
            class="bz-btn-secondary h-7 px-3 text-[12px]"
            @click="startFreshExtraction"
          >
            新建空白萃取
          </button>
          <button
            v-if="pageTab === 'history'"
            type="button"
            class="bz-btn-primary h-7 px-3 text-[12px]"
            @click="startFreshExtraction"
          >
            新建萃取
          </button>
        </div>
      </div>

      <!-- Top-Level Underline Tabs: 新建萃取 / 历史记录 -->
      <div class="flex items-center gap-6 border-t border-slate-100 overflow-x-auto overflow-y-hidden">
        <button
          type="button"
          class="bz-tab-btn"
          :class="{ active: pageTab === 'workbench' }"
          @click="pageTab = 'workbench'"
        >
          <span>{{ viewingFromHistory ? '萃取详情' : '新建萃取' }}</span>
        </button>
        <button
          type="button"
          class="bz-tab-btn"
          :class="{ active: pageTab === 'history' }"
          @click="openHistoryTab"
        >
          <span>历史记录</span>
          <span class="text-[11px] tabular px-1.5 py-0.5 rounded bg-slate-100 text-slate-600 font-medium leading-none">
            {{ dbDrafts.length }}
          </span>
        </button>
      </div>
    </section>

    <!-- =========================================================
         VIEW 1: Extraction Workbench (Starts 100% Blank)
         ========================================================= -->
    <div
      v-if="pageTab === 'workbench'"
      class="flex flex-col xl:flex-row gap-3 flex-1 min-h-0 overflow-y-auto xl:overflow-hidden"
    >
      <!-- LEFT: Material Upload & Text Intake -->
      <aside class="w-full xl:w-[396px] shrink-0 bz-surface flex flex-col xl:min-h-0 xl:overflow-hidden">
        <!-- Intake Header: Industry Domain (from sys_industry_domain) & Model Icon Switch -->
        <div class="px-4 py-3 border-b border-slate-200 flex items-center justify-between gap-2 shrink-0">
          <span class="text-[13.5px] font-semibold text-slate-900 whitespace-nowrap">素材采集</span>
          <div class="flex items-center gap-2 min-w-0">
            <select
              v-model="industryDomain"
              class="bz-input h-7 px-2 text-[11.5px] text-slate-700 max-w-[168px]"
              :title="currentDomainDesc || '选择目标行业域（来自系统管理-行业域配置）'"
            >
              <option
                v-for="d in domainOptions"
                :key="d.domainCode"
                :value="d.domainCode"
              >
                {{ d.domainName }}
              </option>
            </select>
          </div>
        </div>

        <div class="flex justify-between items-center px-4 pt-2">
          <span class="text-xs text-slate-500">萃取模型</span>
          <ModelPicker :disabled="extracting"/>
        </div>

        <!-- Scrollable Intake Body -->
        <div class="p-4 space-y-3 overflow-y-auto flex-1 min-h-0">
          <!-- Unified Drag & Drop Upload Zone -->
          <div
            class="rounded-[10px] border border-dashed p-3.5 transition text-center space-y-2.5"
            :class="
              isDragging
                ? 'border-blue-500 bg-blue-50/60'
                : 'border-slate-300 bg-slate-50/70 hover:border-slate-400'
            "
            @dragover.prevent="isDragging = true"
            @dragleave.prevent="isDragging = false"
            @drop.prevent="handleFileDrop"
          >
            <div class="flex items-center justify-center gap-2 text-[12.5px] font-medium text-slate-700">
              <svg class="w-4 h-4 text-blue-700 shrink-0" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.8">
                <path stroke-linecap="round" stroke-linejoin="round" d="M4 16v1a3 3 0 003 3h10a3 3 0 003-3v-1m-4-8l-4-4m0 0L8 8m4-4v12" />
              </svg>
              <span>{{ uploadingMaterial ? '正在解析上传素材...' : '拖拽录音、文档或表格到此处' }}</span>
            </div>

            <div class="flex items-center justify-center gap-2 flex-wrap">
              <label class="bz-btn-secondary h-7 px-2.5 text-[11.5px] cursor-pointer">
                <svg class="w-3.5 h-3.5 text-slate-500" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.8">
                  <path stroke-linecap="round" stroke-linejoin="round" d="M19 11a7 7 0 01-7 7m0 0a7 7 0 01-7-7m7 7v4m0 0H8m4 0h4m-4-8a3 3 0 01-3-3V5a3 3 0 116 0v6a3 3 0 01-3 3z" />
                </svg>
                <span>上传录音</span>
                <input
                  type="file"
                  multiple
                  accept=".mp3,.wav,.m4a,.ogg,.webm,.aac,.flac"
                  class="hidden"
                  :disabled="uploadingMaterial"
                  @change="handleFileSelect"
                />
              </label>

              <label class="bz-btn-secondary h-7 px-2.5 text-[11.5px] cursor-pointer">
                <svg class="w-3.5 h-3.5 text-slate-500" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.8">
                  <path stroke-linecap="round" stroke-linejoin="round" d="M9 12h6m-6 4h6m2 5H7a2 2 0 01-2-2V5a2 2 0 012-2h5.586a1 1 0 01.707.293l5.414 5.414a1 1 0 01.293.707V19a2 2 0 01-2 2z" />
                </svg>
                <span>上传文件</span>
                <input
                  type="file"
                  multiple
                  accept=".pdf,.docx,.txt,.md,.json,.sql,.xml,.xlsx,.xls,.csv"
                  class="hidden"
                  :disabled="uploadingMaterial"
                  @change="handleFileSelect"
                />
              </label>

              <button
                type="button"
                class="h-7 px-2.5 text-[11.5px]"
                :class="isRecordingSpeech ? 'bz-btn-danger' : 'bz-btn-ghost'"
                :title="speechSupported ? '调用浏览器麦克风实时语音听写到下方文字框' : '当前浏览器不支持实时语音识别'"
                @click="toggleSpeechDictation"
              >
                <span
                  class="w-1.5 h-1.5 rounded-full"
                  :class="isRecordingSpeech ? 'bg-red-500 animate-pulse' : 'bg-slate-400'"
                ></span>
                <span>{{ isRecordingSpeech ? '停止听写' : '语音听写' }}</span>
              </button>
            </div>

            <div class="text-[11px] text-slate-400">
              录音 MP3/WAV/M4A · 文档 PDF/DOCX/TXT/SQL · 表格 XLSX/CSV
            </div>
          </div>

          <!-- Uploaded Materials List -->
          <div v-if="uploadedMaterials.length > 0" class="space-y-2">
            <div class="flex items-center justify-between text-[11.5px] text-slate-500">
              <span class="font-medium text-slate-700">已上传素材</span>
              <span class="tabular">{{ uploadedMaterials.length }} 个</span>
            </div>

            <div
              v-for="mat in uploadedMaterials"
              :key="mat.materialId"
              class="bz-card p-2.5 space-y-2"
            >
              <div class="flex items-start justify-between gap-2">
                <div class="min-w-0 flex-1">
                  <div class="flex items-center gap-1.5">
                    <span class="bz-tag text-[10px] shrink-0">{{ categoryLabel(mat.category) }}</span>
                    <span class="text-[12px] font-medium text-slate-900 truncate" :title="mat.fileName">
                      {{ mat.fileName }}
                    </span>
                  </div>
                  <div class="text-[11px] text-slate-400 mt-0.5 tabular">
                    {{ formatSize(mat.sizeBytes) }}
                    <span v-if="mat.category === 'SPREADSHEET' && mat.excelReport">
                      · 有效 {{ mat.excelReport.validRows }}/{{ mat.excelReport.totalDataRows }} 行
                    </span>
                    <span v-else-if="mat.category === 'AUDIO' && mat.durationSeconds">
                      · {{ mat.durationSeconds }}s
                    </span>
                    <span v-else-if="mat.charCount > 0">
                      · 已解析 {{ mat.charCount }} 字
                    </span>
                  </div>
                </div>

                <div class="flex items-center gap-1 shrink-0">
                  <button
                    v-if="mat.extractedText || mat.excelReport"
                    type="button"
                    class="bz-btn-ghost h-6 px-1.5 text-[11px]"
                    @click="mat.expanded = !mat.expanded"
                  >
                    {{ mat.expanded ? '收起' : '查看' }}
                  </button>
                  <button
                    type="button"
                    class="bz-btn-ghost h-6 w-6 text-slate-400 hover:text-red-600"
                    title="移除素材"
                    @click="removeMaterial(mat.materialId)"
                  >
                    ×
                  </button>
                </div>
              </div>

              <!-- Audio Player + Editable Transcript -->
              <div v-if="mat.category === 'AUDIO'" class="space-y-1.5 pt-1 border-t border-slate-100">
                <audio
                  v-if="mat.localObjectUrl"
                  :src="mat.localObjectUrl"
                  controls
                  class="w-full h-8"
                />
                <div v-if="mat.asrNotice" class="text-[11px] text-slate-500 leading-snug">
                  {{ mat.asrNotice }}
                </div>
                <textarea
                  v-model="mat.transcript"
                  rows="2"
                  placeholder="补充或校对本段录音的口述要点（萃取时自动送入大模型）"
                  class="bz-input w-full px-2.5 py-1.5 text-[11.5px] text-slate-700 leading-relaxed resize-y"
                />
              </div>

              <!-- Spreadsheet Compact Inspection Summary -->
              <div
                v-if="mat.category === 'SPREADSHEET' && mat.excelReport && mat.expanded"
                class="rounded-lg bg-slate-50 border border-slate-200 p-2 text-[11px] text-slate-600 space-y-1"
              >
                <div class="font-medium text-slate-800">
                  空行清理 {{ mat.excelReport.blankRowCount }} · 去重 {{ mat.excelReport.duplicateCount }} · 补齐场站 {{ mat.excelReport.autoFilledDepotCount }}
                </div>
                <ul class="list-disc pl-4 space-y-0.5 max-h-24 overflow-y-auto">
                  <li v-for="(iss, idx) in mat.excelReport.issues" :key="idx">{{ iss }}</li>
                </ul>
              </div>

              <!-- Document Parsed Preview -->
              <div
                v-if="mat.category === 'DOCUMENT' && mat.expanded"
                class="rounded-lg bg-slate-50 border border-slate-200 p-2 text-[11px] text-slate-600 max-h-32 overflow-y-auto whitespace-pre-wrap leading-relaxed font-mono"
              >
                {{ mat.extractedText || mat.parseWarning || '暂无可提取文本' }}
              </div>
            </div>
          </div>

          <!-- Free-Form Business Text Input -->
          <div class="space-y-1.5">
            <div class="flex items-center justify-between">
              <label class="text-[12px] font-medium text-slate-800">文字素材 / 调研纪要</label>
              <span class="text-[11px] text-slate-400 tabular">{{ freeText.length }} 字</span>
            </div>
            <textarea
              v-model="freeText"
              rows="7"
              placeholder="输入或粘贴访谈记录、制度条款、业务流程或表结构 DDL；也可与上方上传的录音、文档、表格一并萃取。"
              class="bz-input w-full px-3 py-2.5 text-[12px] text-slate-800 leading-relaxed resize-y"
            />
          </div>

          <!-- Optional Custom Draft Title -->
          <div class="space-y-1">
            <label class="text-[11.5px] font-medium text-slate-600">草稿主题（选填）</label>
            <input
              v-model="customTitle"
              type="text"
              placeholder="留空由大模型自动提炼标题"
              class="bz-input w-full h-8 px-2.5 text-[12px]"
            />
          </div>
        </div>

        <!-- Sticky Bottom Primary CTA -->
        <div class="p-3.5 border-t border-slate-200 bg-white shrink-0">
          <button
            type="button"
            class="bz-btn-primary w-full h-9 text-[13px]"
            :disabled="extracting || !canExtract"
            @click="runExtract"
          >
            <svg
              v-if="extracting"
              class="w-4 h-4 animate-spin"
              fill="none"
              viewBox="0 0 24 24"
            >
              <circle class="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" stroke-width="3" />
              <path class="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v3a5 5 0 00-5 5H4z" />
            </svg>
            <span>
              {{
                extracting
                  ? `${models.label} 萃取中 · ${extractElapsedSec}s`
                  : '调用大模型萃取'
              }}
            </span>
          </button>
        </div>
      </aside>

      <!-- RIGHT: Extraction Result Workbench (Live Thinking Stream / Empty / 5-Tab Result) -->
      <section class="flex-1 min-w-0 bz-surface flex flex-col min-h-0 overflow-hidden">
        <!-- LIVE EXTRACTION PROCESS & THINKING STREAM -->
        <div v-if="extracting" class="flex-1 flex flex-col min-h-0 overflow-hidden">
          <!-- Top Live Status & 4-Step Progress Strip -->
          <div class="px-5 py-3.5 border-b border-slate-200 space-y-3 shrink-0 bg-white">
            <div class="flex flex-wrap items-center justify-between gap-2">
              <div class="flex items-center gap-2 min-w-0">
                <span class="w-2 h-2 rounded-full bg-blue-600 animate-pulse shrink-0"></span>
                <span class="text-[14px] font-semibold text-slate-900 truncate">
                  {{ streamStageLabel || `${models.label} 正在萃取` }}
                </span>
              </div>
              <div class="flex items-center gap-2 shrink-0">
                <span class="bz-tag tabular">{{ models.label }} · {{ extractElapsedSec }}s</span>
                <button
                  type="button"
                  class="bz-btn-ghost h-7 px-2 text-[11.5px] text-slate-500"
                  @click="cancelExtractStream"
                >
                  取消
                </button>
              </div>
            </div>

            <!-- 4 Crisp Inline Progress Steps -->
            <div class="grid grid-cols-4 gap-2">
              <div
                v-for="(st, idx) in extractionStages"
                :key="st.key"
                class="rounded-lg border px-2.5 py-1.5 flex items-center gap-1.5 text-[11.5px] transition"
                :class="
                  stageState(idx) === 'done'
                    ? 'bg-emerald-50/60 border-emerald-200 text-emerald-800'
                    : stageState(idx) === 'active'
                      ? 'bg-blue-50 border-blue-200 text-blue-700 font-medium'
                      : 'bg-slate-50 border-slate-200 text-slate-400'
                "
              >
                <span
                  class="w-1.5 h-1.5 rounded-full shrink-0"
                  :class="
                    stageState(idx) === 'done'
                      ? 'bg-emerald-500'
                      : stageState(idx) === 'active'
                        ? 'bg-blue-600 animate-pulse'
                        : 'bg-slate-300'
                  "
                ></span>
                <span class="truncate">{{ st.label }}</span>
              </div>
            </div>
          </div>

          <!-- Live Thinking Process + JSON Output Body (Antigravity / Codex-style Collapsible) -->
          <div class="p-4 flex-1 min-h-0 overflow-y-auto space-y-2.5 bg-slate-50/40">
            <!-- Collapsible Reasoning / Thinking Card -->
            <div class="bz-card overflow-hidden">
              <button
                type="button"
                class="w-full px-3.5 py-2.5 bg-white hover:bg-slate-50/80 transition flex items-center justify-between gap-3 text-left"
                @click="liveReasoningExpanded = !liveReasoningExpanded"
              >
                <div class="flex items-center gap-2.5 min-w-0 flex-1">
                  <LatticeLoader
                    :status="thinkingLoaderStatus"
                    :label="streamStage === 'PREPARE' ? '连接推理流' : '模型思考中'"
                    done-label="已完成思考"
                    error-label="思考中断"
                    pattern="orbit"
                    :grid="3"
                    shape="round"
                    color="#1d4ed8"
                    done-color="#10b981"
                    error-color="#ef4444"
                    :cell-size="5"
                    :gap="2"
                    :font-size="12.5"
                    :step="90"
                    :idle-opacity="0.18"
                    :glow="true"
                    glow-color="rgba(29, 78, 216, 0.3)"
                    :show-timer="true"
                    class-name="text-slate-900 shrink-0"
                  />
                  <span
                    v-if="!liveReasoningExpanded && liveThought.latestLine"
                    class="text-[11.5px] text-slate-500 truncate min-w-0 flex-1"
                    :title="liveThought.latestLine"
                  >
                    · {{ liveThought.latestLine }}
                  </span>
                </div>

                <div class="flex items-center gap-2 shrink-0 text-[11px] text-slate-400">
                  <span v-if="liveThought.highlights.length > 0" class="tabular">
                    {{ liveThought.highlights.length }} 条要点
                  </span>
                  <span v-else-if="streamReasoning.length > 0" class="tabular">
                    {{ streamReasoning.length }} 字
                  </span>
                  <span class="inline-flex items-center gap-0.5 text-slate-500 font-medium">
                    <span>{{ liveReasoningExpanded ? '收起' : '展开' }}</span>
                    <svg
                      class="w-3.5 h-3.5 transition-transform duration-150"
                      :class="liveReasoningExpanded ? 'rotate-180' : ''"
                      fill="none"
                      viewBox="0 0 24 24"
                      stroke="currentColor"
                      stroke-width="2"
                    >
                      <path stroke-linecap="round" stroke-linejoin="round" d="M19 9l-7 7-7-7" />
                    </svg>
                  </span>
                </div>
              </button>

              <!-- Slim 1~2 Line Live Peek while THINKING (when collapsed) -->
              <div
                v-if="!liveReasoningExpanded && (streamStage === 'PREPARE' || streamStage === 'THINKING')"
                class="px-3.5 py-2 border-t border-slate-100 bg-slate-50/70 text-[11.5px] text-slate-600 flex items-center justify-between gap-2"
              >
                <div class="truncate min-w-0 flex-1">
                  <template v-if="liveThought.latestLine">
                    {{ liveThought.latestLine }}
                    <span class="inline-block w-1.5 h-3 bg-blue-600 ml-1 align-middle animate-pulse"></span>
                  </template>
                  <span v-else class="text-slate-400">
                    正在连接 {{ models.label }} 并建立推理流...
                  </span>
                </div>
                <span v-if="liveThought.foldedCount > 0" class="text-[10.5px] text-slate-400 shrink-0 tabular">
                  已折叠 {{ liveThought.foldedCount }} 条冗余细节
                </span>
              </div>

              <!-- Expanded Structured Thinking Details -->
              <div
                v-if="liveReasoningExpanded"
                ref="reasoningBoxRef"
                class="px-3.5 py-2.5 max-h-[280px] overflow-y-auto border-t border-slate-100 border-l-2 border-l-blue-600 bg-slate-50/70 space-y-2"
              >
                <ul v-if="liveThought.highlights.length > 0" class="space-y-1 text-[12px] text-slate-700 leading-relaxed">
                  <li
                    v-for="(item, idx) in liveThought.highlights"
                    :key="idx"
                    class="flex items-start gap-1.5"
                  >
                    <span class="text-blue-600 mt-0.5 shrink-0">•</span>
                    <span class="min-w-0 break-words">{{ item }}</span>
                  </li>
                </ul>
                <div v-else-if="!streamReasoning" class="text-[12px] text-slate-400 py-1">
                  正在连接 {{ models.label }} 并建立推理流...
                </div>

                <!-- Secondary Fold for Verbose / Raw Reasoning Text -->
                <div v-if="streamReasoning && liveThought.hasMoreRaw" class="pt-1.5 border-t border-slate-200/70">
                  <button
                    type="button"
                    class="text-[11px] text-slate-500 hover:text-blue-700 inline-flex items-center gap-1"
                    @click="showRawLiveReasoning = !showRawLiveReasoning"
                  >
                    <span>
                      {{
                        showRawLiveReasoning
                          ? '收起原始推理全文'
                          : `展开被折叠的原始推理（${streamReasoning.length} 字）`
                      }}
                    </span>
                  </button>
                  <div
                    v-if="showRawLiveReasoning"
                    class="mt-1.5 p-2.5 rounded-md bg-white border border-slate-200 text-[11px] text-slate-500 leading-relaxed whitespace-pre-wrap max-h-44 overflow-y-auto"
                  >
                    {{ streamReasoning }}
                  </div>
                </div>
              </div>
            </div>

            <!-- Collapsible Live JSON Generation Strip (default collapsed like Codex tool output) -->
            <div v-if="streamContent.length > 0" class="rounded-[10px] border border-slate-200 bg-white overflow-hidden">
              <button
                type="button"
                class="w-full px-3.5 py-2 bg-slate-900 text-slate-200 hover:bg-slate-800 transition flex items-center justify-between gap-2 text-left"
                @click="liveJsonExpanded = !liveJsonExpanded"
              >
                <div class="flex items-center gap-2 min-w-0">
                  <span
                    class="w-1.5 h-1.5 rounded-full shrink-0"
                    :class="streamStage === 'GENERATING' ? 'bg-emerald-400 animate-pulse' : 'bg-emerald-500'"
                  ></span>
                  <span class="text-[12px] font-medium truncate">
                    {{ streamStage === 'GENERATING' ? '正在生成五合一结构化 JSON' : '结构化 JSON 已生成' }}
                  </span>
                </div>
                <div class="flex items-center gap-2 shrink-0 text-[11px] text-slate-400">
                  <span class="font-mono tabular">{{ streamContent.length }} chars</span>
                  <span>{{ liveJsonExpanded ? '收起' : '预览' }}</span>
                </div>
              </button>
              <pre
                v-if="liveJsonExpanded"
                ref="contentBoxRef"
                class="p-3.5 max-h-[220px] overflow-y-auto bg-slate-950 font-mono text-[11.5px] text-slate-200 leading-relaxed whitespace-pre-wrap break-all m-0"
              >{{ streamContent }}</pre>
            </div>
          </div>
        </div>

        <!-- Empty State -->
        <div
          v-else-if="!activeDraft"
          class="flex-1 flex flex-col items-center justify-center text-center p-8 gap-3"
        >
          <div class="w-11 h-11 rounded-xl bg-slate-100 border border-slate-200 flex items-center justify-center text-slate-500">
            <svg class="w-5 h-5" fill="none" viewBox="0 0 24 24" stroke="currentColor" stroke-width="1.8">
              <path stroke-linecap="round" stroke-linejoin="round" d="M19.428 15.428a2 2 0 00-1.022-.547l-2.387-.477a6 6 0 00-3.86.517l-.318.158a6 6 0 01-3.86.517L6.05 15.21a2 2 0 00-1.806.547M8 4h8l-1 1v5.172a2 2 0 00.586 1.414l5 5c1.26 1.26.367 3.414-1.415 3.414H4.828c-1.782 0-2.674-2.154-1.414-3.414l5-5A2 2 0 009 10.172V5L8 4z" />
            </svg>
          </div>
          <div class="space-y-1 max-w-sm">
            <h3 class="text-[14px] font-semibold text-slate-900">上传素材或输入文字开始萃取</h3>
            <p class="text-[12px] text-slate-500">
              萃取完成后将在此展示图元本体、Action 表单、双方案沙盘与合规规则
            </p>
          </div>
          <button
            v-if="dbDrafts.length > 0"
            type="button"
            class="bz-btn-secondary h-8 px-3.5 text-[12px] mt-1"
            @click="openHistoryTab"
          >
            查看历史记录 ({{ dbDrafts.length }})
          </button>
        </div>

        <template v-else>
          <!-- Optional Slim Banner when viewing a Historical Record -->
          <div
            v-if="viewingFromHistory"
            class="px-4 py-2 bg-slate-50 border-b border-slate-200 flex items-center justify-between gap-2 text-[12px] shrink-0"
          >
            <div class="flex items-center gap-2 text-slate-600 min-w-0">
              <button
                type="button"
                class="bz-btn-ghost h-6 px-2 text-[11.5px]"
                @click="openHistoryTab"
              >
                ← 返回历史记录
              </button>
              <span class="text-slate-300">|</span>
              <span class="truncate">历史萃取记录 · {{ formatDateTime(activeDraft.createdAt) }}</span>
            </div>
            <span class="bz-tag shrink-0">{{ resolveDomainName(activeDraft.industryDomain, activeDraft.industryDomainName) }}</span>
          </div>

          <!-- Draft Top Meta & Underline Tabs -->
          <div class="px-5 pt-3.5 pb-0 border-b border-slate-200 shrink-0">
            <div class="flex flex-wrap items-center justify-between gap-2 pb-2.5">
              <div class="flex items-center gap-2 min-w-0 flex-1">
                <input
                  v-model="activeDraft.draftTitle"
                  type="text"
                  class="text-[14.5px] font-semibold text-slate-900 bg-transparent border border-transparent hover:border-slate-200 focus:border-blue-500 focus:bg-white rounded-md px-1.5 py-0.5 min-w-0 flex-1 max-w-md focus:outline-none"
                  title="点击编辑草稿标题"
                />
                <span class="bz-tag font-mono text-[10.5px] shrink-0">{{ activeDraft.draftCode }}</span>
              </div>

              <div class="flex items-center gap-2 shrink-0">
                <span class="bz-tag shrink-0">
                  {{ resolveDomainName(activeDraft.industryDomain, activeDraft.industryDomainName) }}
                </span>
                <span
                  v-if="activeExtractMeta"
                  class="bz-tag tabular"
                  :class="activeExtractMeta.llmUsed ? '' : 'bz-tag-status-warn'"
                  :title="activeExtractMeta.llmError || `调用模型 ${modelDisplayName(activeExtractMeta.model)}，耗时 ${activeExtractMeta.elapsedMs}ms`"
                >
                  {{ modelDisplayName(activeExtractMeta.model) }}
                  <template v-if="activeExtractMeta.elapsedMs"> · {{ (activeExtractMeta.elapsedMs / 1000).toFixed(1) }}s</template>
                </span>
                <span
                  class="bz-tag"
                  :class="activeDraft.status === 'PUBLISHED' ? 'bz-tag-status-ok' : 'bz-tag-status-warn'"
                >
                  {{ statusShortLabel(activeDraft.status) }}
                </span>
              </div>
            </div>

            <!-- Fallback Warning Banner (only shown if LLM failed / degraded) -->
            <div
              v-if="isFallback"
              class="mb-2 rounded-lg border border-amber-200 bg-amber-50/90 px-3 py-2 text-[11.5px] text-amber-800 flex items-start gap-2"
            >
              <span class="font-semibold shrink-0">降级模板，须人工复核后发布</span>
              <span class="min-w-0 break-words">{{ activeExtractMeta?.llmError || '请逐项核对原始材料、规则和表单。' }}</span>
            </div>

            <!-- Concise 1-line Summary + Antigravity/Codex-style Collapsible Reasoning -->
            <div v-if="draftSummary || draftReasoningText" class="pb-2 space-y-2">
              <div
                v-if="draftSummary"
                class="text-[12px] text-slate-500 truncate"
                :title="draftSummary"
              >
                {{ draftSummary }}
              </div>

              <div
                v-if="draftReasoningText"
                class="rounded-lg border border-slate-200/90 bg-slate-50/70 overflow-hidden"
              >
                <button
                  type="button"
                  class="w-full px-3 py-1.5 flex items-center justify-between gap-2 text-left hover:bg-slate-100/70 transition"
                  @click="showDraftReasoning = !showDraftReasoning"
                >
                  <div class="flex items-center gap-2 min-w-0 flex-1">
                    <span class="w-1.5 h-1.5 rounded-full bg-emerald-500 shrink-0"></span>
                    <span class="text-[11.5px] font-medium text-slate-700 shrink-0">思考过程</span>
                    <span
                      v-if="!showDraftReasoning && draftThought.latestLine"
                      class="text-[11px] text-slate-500 truncate min-w-0 flex-1"
                      :title="draftThought.latestLine"
                    >
                      · {{ draftThought.latestLine }}
                    </span>
                  </div>
                  <div class="flex items-center gap-2 shrink-0 text-[11px] text-slate-400">
                    <span v-if="draftThought.highlights.length > 0" class="tabular">
                      {{ draftThought.highlights.length }} 条要点
                    </span>
                    <span class="inline-flex items-center gap-0.5 text-slate-500 font-medium">
                      <span>{{ showDraftReasoning ? '收起' : '展开' }}</span>
                      <svg
                        class="w-3.5 h-3.5 transition-transform duration-150"
                        :class="showDraftReasoning ? 'rotate-180' : ''"
                        fill="none"
                        viewBox="0 0 24 24"
                        stroke="currentColor"
                        stroke-width="2"
                      >
                        <path stroke-linecap="round" stroke-linejoin="round" d="M19 9l-7 7-7-7" />
                      </svg>
                    </span>
                  </div>
                </button>

                <div
                  v-if="showDraftReasoning"
                  class="px-3 py-2.5 border-t border-slate-200/80 border-l-2 border-l-blue-600 bg-white/80 max-h-56 overflow-y-auto space-y-2"
                >
                  <ul v-if="draftThought.highlights.length > 0" class="space-y-1 text-[11.5px] text-slate-700 leading-relaxed">
                    <li
                      v-for="(item, idx) in draftThought.highlights"
                      :key="idx"
                      class="flex items-start gap-1.5"
                    >
                      <span class="text-blue-600 mt-0.5 shrink-0">•</span>
                      <span class="min-w-0 break-words">{{ item }}</span>
                    </li>
                  </ul>

                  <div v-if="draftThought.hasMoreRaw" class="pt-1.5 border-t border-slate-100">
                    <button
                      type="button"
                      class="text-[11px] text-slate-500 hover:text-blue-700"
                      @click="showRawDraftReasoning = !showRawDraftReasoning"
                    >
                      {{
                        showRawDraftReasoning
                          ? '收起原始思考全文'
                          : `展开被折叠的原始思考（${draftReasoningText.length} 字）`
                      }}
                    </button>
                    <div
                      v-if="showRawDraftReasoning"
                      class="mt-1.5 p-2 rounded bg-slate-50 border border-slate-200 text-[11px] text-slate-500 leading-relaxed whitespace-pre-wrap max-h-40 overflow-y-auto"
                    >
                      {{ draftReasoningText }}
                    </div>
                  </div>
                </div>
              </div>
            </div>

            <!-- 5 Underline Result Tabs (with selected/total counts) -->
            <div class="flex items-center gap-5 overflow-x-auto overflow-y-hidden">
              <button
                type="button"
                class="bz-tab-btn"
                :class="{ active: resultTab === 'ontology' }"
                @click="resultTab = 'ontology'"
              >
                <span>图元本体</span>
                <span
                  class="text-[11px] tabular px-1.5 py-0.5 rounded leading-none font-medium"
                  :class="selectedObjectCount > 0 ? 'bg-blue-50 text-blue-700' : 'bg-slate-100 text-slate-400'"
                >
                  {{ formatSelRatio(selectedObjectCount, draftObjectTypes.length) }}
                </span>
              </button>
              <button
                type="button"
                class="bz-tab-btn"
                :class="{ active: resultTab === 'action' }"
                @click="resultTab = 'action'"
              >
                <span>Action 表单</span>
                <span
                  class="text-[11px] tabular px-1.5 py-0.5 rounded leading-none font-medium"
                  :class="selectedActionCount > 0 ? 'bg-blue-50 text-blue-700' : 'bg-slate-100 text-slate-400'"
                >
                  {{ formatSelRatio(selectedActionCount, draftActions.length) }}
                </span>
              </button>
              <button
                type="button"
                class="bz-tab-btn"
                :class="{ active: resultTab === 'simulation' }"
                @click="resultTab = 'simulation'"
              >
                <span>沙盘推演</span>
                <span
                  v-if="draftSimulationPreview"
                  class="w-1.5 h-1.5 rounded-full"
                  :class="publishSelection.includeSimulation ? 'bg-blue-600' : 'bg-slate-300'"
                ></span>
              </button>
              <button
                type="button"
                class="bz-tab-btn"
                :class="{ active: resultTab === 'rule' }"
                @click="resultTab = 'rule'"
              >
                <span>合规规则</span>
                <span
                  class="w-1.5 h-1.5 rounded-full"
                  :class="publishSelection.includeRule ? 'bg-blue-600' : 'bg-slate-300'"
                ></span>
              </button>
              <button
                type="button"
                class="bz-tab-btn"
                :class="{ active: resultTab === 'json' }"
                @click="openJsonTab"
              >
                <span>完整 JSON</span>
              </button>
            </div>
          </div>

          <!-- Tab Content Body -->
          <div class="p-4 overflow-y-auto flex-1 min-h-0 space-y-3">
            <!-- TAB 1: 图元本体 & 关系 + 对话预览 -->
            <template v-if="resultTab === 'ontology'">
              <div v-if="draftObjectTypes.length === 0" class="bz-card p-6 text-center text-[12px] text-slate-400">
                当前草稿未包含新增图元本体
              </div>
              <template v-else>
                <!-- Multi ObjectType Switcher with Per-Item Checkboxes -->
                <div v-if="draftObjectTypes.length > 1" class="flex items-center gap-1.5 flex-wrap">
                  <div
                    v-for="(ot, idx) in draftObjectTypes"
                    :key="ot.typeCode || idx"
                    class="h-7 px-2.5 text-[12px] rounded-lg border transition inline-flex items-center gap-1.5 cursor-pointer select-none"
                    :class="[
                      selectedObjectIdx === idx
                        ? 'bg-blue-50 border-blue-200 text-blue-700 font-semibold'
                        : 'bg-white border-slate-200 text-slate-600 hover:bg-slate-50',
                      !isObjectSelected(ot.typeCode) ? 'opacity-55' : ''
                    ]"
                    @click="selectedObjectIdx = idx"
                  >
                    <input
                      type="checkbox"
                      class="w-3.5 h-3.5 rounded accent-blue-700 cursor-pointer"
                      :checked="isObjectSelected(ot.typeCode)"
                      title="勾选纳入发布"
                      @click.stop
                      @change="toggleObjectSelection(ot.typeCode)"
                    />
                    <span>{{ ot.typeName || ot.typeCode }}</span>
                  </div>
                </div>

                <div
                  v-if="currentObjectType"
                  class="bz-card overflow-hidden transition"
                  :class="!isObjectSelected(currentObjectType.typeCode) ? 'opacity-65' : ''"
                >
                  <div class="px-3.5 py-2.5 border-b border-slate-100 flex flex-wrap items-center justify-between gap-2">
                    <div class="flex items-center gap-2 min-w-0">
                      <label class="inline-flex items-center gap-1.5 cursor-pointer select-none shrink-0" title="是否将此图元本体纳入发布">
                        <input
                          type="checkbox"
                          class="w-3.5 h-3.5 rounded accent-blue-700 cursor-pointer"
                          :checked="isObjectSelected(currentObjectType.typeCode)"
                          @change="toggleObjectSelection(currentObjectType.typeCode)"
                        />
                        <span class="text-[11px] font-medium" :class="isObjectSelected(currentObjectType.typeCode) ? 'text-blue-700' : 'text-slate-400'">
                          {{ isObjectSelected(currentObjectType.typeCode) ? '纳入发布' : '已忽略' }}
                        </span>
                      </label>
                      <span class="text-slate-200">|</span>
                      <span class="text-[13px] font-semibold text-slate-900 truncate">{{ currentObjectType.typeName }}</span>
                      <span class="bz-tag font-mono text-[10.5px]">{{ currentObjectType.typeCode }}</span>
                    </div>
                    <span class="bz-tag">{{ currentObjectType.adapterMode || 'HOSTED_LEDGER' }}</span>
                  </div>

                  <div class="px-3.5 py-2.5 space-y-2 border-b border-slate-100 bg-slate-50/50">
                    <div v-if="currentObjectType.sceneDescription" class="text-[12px] text-slate-600">
                      {{ currentObjectType.sceneDescription }}
                    </div>
                    <div v-if="(currentObjectType.aliases || []).length > 0" class="flex items-center gap-1.5 flex-wrap">
                      <span class="text-[11px] text-slate-400">别名</span>
                      <span v-for="al in currentObjectType.aliases" :key="al" class="bz-tag text-[10.5px]">
                        {{ al }}
                      </span>
                    </div>
                  </div>

                  <table class="w-full table-fixed text-left border-collapse text-[12px]">
                    <thead>
                      <tr class="bg-slate-50 border-b border-slate-200 text-[11px] font-semibold text-slate-500">
                        <th class="py-2 px-3.5 w-[32%]">
                          <label class="inline-flex items-center gap-2 cursor-pointer select-none">
                            <input
                              type="checkbox"
                              class="w-3.5 h-3.5 shrink-0 accent-blue-700 cursor-pointer"
                              aria-label="全选当前本体字段"
                              :disabled="!currentFieldRows.length"
                              :checked="currentFieldRows.length > 0 && selectedFields.length === currentFieldRows.length"
                              :indeterminate="selectedFields.length > 0 && selectedFields.length < currentFieldRows.length"
                              @change="toggleAllFields"
                            />
                            <span>字段名</span>
                            <span class="font-normal tabular text-blue-700">已选 {{ selectedFields.length }}/{{ currentFieldRows.length }}</span>
                          </label>
                        </th>
                        <th class="py-2 px-3 w-[32%]">字段键</th>
                        <th class="py-2 px-3 w-[20%]">类型</th>
                        <th class="py-2 px-3 w-[16%]">约束</th>
                      </tr>
                    </thead>
                    <tbody class="divide-y divide-slate-100">
                      <tr
                        v-for="{ field: f, key, checked } in currentFieldRows"
                        :key="key"
                        class="hover:bg-slate-50"
                        :class="{ 'opacity-60': !checked }"
                      >
                        <td class="py-2 px-3.5 font-medium text-slate-800" :title="f.label || key">
                          <label class="flex items-center gap-2 cursor-pointer select-none">
                            <input
                              type="checkbox"
                              class="w-3.5 h-3.5 shrink-0 accent-blue-700 cursor-pointer"
                              :checked="checked"
                              @change="toggleField(key)"
                            />
                            <span class="truncate">{{ f.label || key }}</span>
                          </label>
                        </td>
                        <td class="py-2 px-3 font-mono text-[11.5px] text-slate-600 truncate" :title="key">{{ key }}</td>
                        <td class="py-2 px-3 font-mono text-[11px] text-slate-500 whitespace-nowrap">
                          {{ f.type || 'string' }}{{ f.unit ? ` (${f.unit})` : '' }}
                        </td>
                        <td class="py-2 px-3 whitespace-nowrap">
                          <span class="bz-tag text-[10.5px]">{{ f.required ? '必填' : '选填' }}</span>
                        </td>
                      </tr>
                    </tbody>
                  </table>
                  <p
                    v-if="currentFieldRows.length && !selectedFields.length && isObjectSelected(currentObjectType.typeCode)"
                    class="px-3.5 py-2 text-xs text-amber-700 bg-amber-50"
                  >
                    请至少选择一个字段，或取消勾选此本体的「纳入发布」。
                  </p>
                </div>

                <div v-if="draftLinkTypes.length > 0" class="bz-card p-3 space-y-2">
                  <div class="flex items-center justify-between text-[12px]">
                    <span class="font-semibold text-slate-800">本体关系</span>
                    <span class="text-[11px] text-slate-400 tabular">已选 {{ selectedLinkCount }}/{{ draftLinkTypes.length }}</span>
                  </div>
                  <div class="space-y-1.5">
                    <label
                      v-for="(lk, idx) in draftLinkTypes"
                      :key="lk.linkCode || idx"
                      class="rounded-lg bg-slate-50 border border-slate-200/80 px-3 py-2 flex flex-wrap items-center justify-between gap-2 text-[12px] cursor-pointer transition"
                      :class="!isLinkSelected(lk.linkCode) ? 'opacity-55' : ''"
                    >
                      <div class="flex items-center gap-2 min-w-0">
                        <input
                          type="checkbox"
                          class="w-3.5 h-3.5 rounded accent-blue-700 cursor-pointer shrink-0"
                          :checked="isLinkSelected(lk.linkCode)"
                          @change="toggleLinkSelection(lk.linkCode)"
                        />
                        <span class="font-mono font-semibold text-slate-800">{{ lk.sourceObjectType }}</span>
                        <span class="text-slate-400">→</span>
                        <span class="font-mono font-semibold text-blue-700">{{ lk.targetObjectType }}</span>
                        <span class="text-slate-600 truncate">{{ lk.linkName }}</span>
                      </div>
                      <span class="bz-tag font-mono text-[10px]">{{ lk.cardinality || 'MANY_TO_ONE' }}</span>
                    </label>
                  </div>
                </div>

                <DialogFormPreview
                  mode="ontology"
                  :ontology-data="selectedOntologyPreview"
                  :system-roles="auth.systemRoles"
                />
              </template>
            </template>

            <!-- TAB 2: Action 动态表单 + 交互预览 -->
            <template v-else-if="resultTab === 'action'">
              <div v-if="draftActions.length === 0" class="bz-card p-6 text-center text-[12px] text-slate-400">
                当前草稿未包含 Action 动态表单，可在「完整 JSON」中补充
              </div>
              <template v-else>
                <div v-if="draftActions.length > 1" class="flex items-center gap-1.5 flex-wrap">
                  <div
                    v-for="(act, idx) in draftActions"
                    :key="act.actionCode || idx"
                    class="h-7 px-2.5 text-[12px] rounded-lg border transition inline-flex items-center gap-1.5 cursor-pointer select-none"
                    :class="[
                      selectedActionIdx === idx
                        ? 'bg-blue-50 border-blue-200 text-blue-700 font-semibold'
                        : 'bg-white border-slate-200 text-slate-600 hover:bg-slate-50',
                      !isActionSelected(act.actionCode) ? 'opacity-55' : ''
                    ]"
                    @click="selectedActionIdx = idx"
                  >
                    <input
                      type="checkbox"
                      class="w-3.5 h-3.5 rounded accent-blue-700 cursor-pointer"
                      :checked="isActionSelected(act.actionCode)"
                      title="勾选纳入发布"
                      @click.stop
                      @change="toggleActionSelection(act.actionCode)"
                    />
                    <span>{{ act.actionName || act.actionCode }}</span>
                  </div>
                </div>

                <div
                  v-if="currentAction"
                  class="bz-card overflow-hidden transition"
                  :class="!isActionSelected(currentAction.actionCode) ? 'opacity-65' : ''"
                >
                  <div class="px-3.5 py-2.5 border-b border-slate-100 flex flex-wrap items-center justify-between gap-2">
                    <div class="flex items-center gap-2 min-w-0">
                      <label class="inline-flex items-center gap-1.5 cursor-pointer select-none shrink-0" title="是否将此 Action 表单纳入发布">
                        <input
                          type="checkbox"
                          class="w-3.5 h-3.5 rounded accent-blue-700 cursor-pointer"
                          :checked="isActionSelected(currentAction.actionCode)"
                          @change="toggleActionSelection(currentAction.actionCode)"
                        />
                        <span class="text-[11px] font-medium" :class="isActionSelected(currentAction.actionCode) ? 'text-blue-700' : 'text-slate-400'">
                          {{ isActionSelected(currentAction.actionCode) ? '纳入发布' : '已忽略' }}
                        </span>
                      </label>
                      <span class="text-slate-200">|</span>
                      <span class="text-[13px] font-semibold text-slate-900 truncate">{{ currentAction.actionName }}</span>
                      <span class="bz-tag font-mono text-[10.5px]">{{ currentAction.actionCode }}</span>
                    </div>
                    <span class="bz-tag font-mono text-[10.5px]">目标：{{ currentAction.targetObjectType || 'Incident' }}</span>
                  </div>

                  <div class="px-3.5 py-2.5 space-y-2 border-b border-slate-100 bg-slate-50/50">
                    <div v-if="currentAction.formSchema?.collectionOnly" class="text-[12px] text-slate-600">
                      员工填写 {{ currentAction.formSchema.fields?.length || 0 }} 项
                      <span v-if="currentAction.formSchema.autoFields?.includes('targetCode')"> · 系统生成批次编号</span>
                      <span v-if="currentAction.formSchema.autoFields?.includes('surveyWeek')"> · 系统按下发时间计算周次</span>
                    </div>
                    <div v-else-if="currentAction.sceneDescription" class="text-[12px] text-slate-600">
                      {{ currentAction.sceneDescription }}
                    </div>
                    <div v-if="(currentAction.triggerIntents || []).length > 0" class="flex items-center gap-1.5 flex-wrap">
                      <span class="text-[11px] text-slate-400">触发词</span>
                      <span v-for="t in currentAction.triggerIntents" :key="t" class="bz-tag text-[10.5px]">{{ t }}</span>
                    </div>
                  </div>

                  <table class="w-full table-fixed text-left border-collapse text-[12px]">
                    <thead>
                      <tr class="bg-slate-50 border-b border-slate-200 text-[11px] font-semibold text-slate-500">
                        <th class="py-2 px-3.5 w-[32%]">表单项</th>
                        <th class="py-2 px-3 w-[30%]">参数键</th>
                        <th class="py-2 px-3 w-[20%]">类型</th>
                        <th class="py-2 px-3 w-[18%]">必填</th>
                      </tr>
                    </thead>
                    <tbody class="divide-y divide-slate-100">
                      <tr
                        v-for="(f, fIdx) in currentAction.formSchema?.fields || []"
                        :key="f.name || f.key || fIdx"
                        class="hover:bg-slate-50"
                      >
                        <td class="py-2 px-3.5 font-medium text-slate-800 truncate">{{ f.label || f.name }}</td>
                        <td class="py-2 px-3 font-mono text-[11.5px] text-slate-600 truncate">{{ f.name || f.key }}</td>
                        <td class="py-2 px-3 font-mono text-[11px] text-slate-500 whitespace-nowrap">{{ f.type || 'string' }}</td>
                        <td class="py-2 px-3 whitespace-nowrap">
                          <span class="bz-tag text-[10.5px]">{{ f.required ? '必填' : '选填' }}</span>
                        </td>
                      </tr>
                    </tbody>
                  </table>
                </div>

                <DialogFormPreview
                  mode="action"
                  :action-data="currentAction"
                />
              </template>
            </template>

            <!-- TAB 3: What-If 双方案沙盘推演 -->
            <template v-else-if="resultTab === 'simulation'">
              <div v-if="!draftSimulationPreview" class="bz-card p-6 text-center text-[12px] text-slate-400">
                当前草稿未生成双方案沙盘策略
              </div>
              <template v-else>
                <div
                  class="bz-card px-3.5 py-2.5 flex flex-wrap items-center justify-between gap-2 transition"
                  :class="!publishSelection.includeSimulation ? 'opacity-65' : ''"
                >
                  <div class="min-w-0 flex items-start gap-2.5">
                    <label class="inline-flex items-center gap-1.5 cursor-pointer select-none shrink-0 mt-0.5">
                      <input
                        v-model="publishSelection.includeSimulation"
                        type="checkbox"
                        class="w-3.5 h-3.5 rounded accent-blue-700 cursor-pointer"
                      />
                      <span class="text-[11px] font-medium" :class="publishSelection.includeSimulation ? 'text-blue-700' : 'text-slate-400'">
                        {{ publishSelection.includeSimulation ? '纳入发布' : '已忽略' }}
                      </span>
                    </label>
                    <span class="text-slate-200 mt-0.5">|</span>
                    <div class="min-w-0">
                      <div class="text-[13px] font-semibold text-slate-900 truncate">{{ draftSimulation.simName }}</div>
                      <div v-if="draftSimulation.summary" class="text-[12px] text-slate-500 mt-0.5">
                        {{ draftSimulation.summary }}
                      </div>
                    </div>
                  </div>
                  <span class="bz-tag font-mono text-[10.5px] shrink-0">{{ draftSimulation.simCode }}</span>
                </div>

                <DialogFormPreview
                  mode="simulation"
                  :simulation-data="draftSimulationPreview"
                  :linked-action="linkedActionForSimulation"
                />
              </template>
            </template>

            <!-- TAB 4: 合规规则 & SpEL 影响面真扫描 -->
            <template v-else-if="resultTab === 'rule'">
              <div
                class="bz-card p-4 space-y-3 transition"
                :class="!publishSelection.includeRule ? 'opacity-65' : ''"
              >
                <div class="flex flex-wrap items-center justify-between gap-2">
                  <div class="flex items-center gap-2">
                    <label class="inline-flex items-center gap-1.5 cursor-pointer select-none shrink-0">
                      <input
                        v-model="publishSelection.includeRule"
                        type="checkbox"
                        class="w-3.5 h-3.5 rounded accent-blue-700 cursor-pointer"
                      />
                      <span class="text-[11px] font-medium" :class="publishSelection.includeRule ? 'text-blue-700' : 'text-slate-400'">
                        {{ publishSelection.includeRule ? '纳入发布' : '已忽略' }}
                      </span>
                    </label>
                    <span class="text-slate-200">|</span>
                    <span class="text-[13px] font-semibold text-slate-900">可执行 SpEL 合规规则</span>
                    <span class="rule-badge">{{ editableRule.ruleCode }}</span>
                  </div>
                  <button
                    type="button"
                    class="bz-btn-secondary h-7 px-3 text-[11.5px]"
                    :disabled="scanningImpact"
                    @click="runImpactScan"
                  >
                    {{ scanningImpact ? '扫描中...' : '测算在途影响面' }}
                  </button>
                </div>

                <div class="grid grid-cols-1 md:grid-cols-2 gap-3">
                  <div class="space-y-1">
                    <label class="text-[11.5px] font-medium text-slate-600">规章名称</label>
                    <input v-model="editableRule.ruleName" type="text" class="bz-input w-full h-8 px-2.5 text-[12px]" />
                  </div>
                  <div class="space-y-1">
                    <label class="text-[11.5px] font-medium text-slate-600">来源文号</label>
                    <input v-model="editableRule.docRefNo" type="text" class="bz-input w-full h-8 px-2.5 text-[12px]" />
                  </div>
                </div>

                <div class="space-y-1">
                  <label class="text-[11.5px] font-medium text-slate-600">规则生效动作</label>
                  <input class="bz-input w-full h-8 px-2 text-xs" v-model.trim="editableRule.boundActionCode" list="rule-actions" placeholder="输入已启用动作编码或从列表选择" />
                  <datalist id="rule-actions">
                    <option v-for="a in draftActions" :key="a.actionCode" :value="a.actionCode">{{ a.actionName }}</option>
                    <option v-if="activeDraft.industryDomain==='TRANSIT'" value="ACTION_DISPATCH_WORKORDER">公交派单</option>
                    <option v-if="activeDraft.industryDomain==='TRANSIT'" value="ACTION_REPAIR_FEEDBACK">维修回填</option>
                  </datalist>
                  <label class="flex items-center gap-3 text-xs">
                    执行等级
                    <select v-model="editableRule.enforcementLevel" class="bz-input h-8 px-2">
                      <option value="HARD_BLOCK">强制拦截</option>
                      <option value="WARN_CONFIRM">警告确认</option>
                    </select>
                  </label>
                  <p class="text-xs text-slate-600">公交派单和维修关单按强制拦截规则校验。新增编码会和原规则一起执行，修订原规则请沿用原编码。</p>
                  <p v-if="editableRule.boundActionCode==='ACTION_DISPATCH_WORKORDER'" class="text-xs text-slate-600">备用车电量字段为 #form.backupVehicleSoc，65% 写作 65。请核对表达式与生效动作。</p>
                </div>
                <div class="space-y-1">
                  <label class="text-[11.5px] font-medium text-slate-600">原文条款</label>
                  <textarea
                    v-model="editableRule.originalText"
                    rows="2"
                    class="bz-input w-full px-2.5 py-2 text-[12px] text-slate-700 leading-relaxed"
                  />
                </div>

                <div class="space-y-1">
                  <label class="text-[11.5px] font-medium text-slate-600">SpEL 校验表达式</label>
                  <input
                    v-model="editableRule.spelExpression"
                    type="text"
                    class="w-full h-9 rounded-lg bg-slate-900 text-amber-200 px-3 font-mono text-[12px] border border-slate-800 focus:outline-none focus:ring-2 focus:ring-blue-500"
                  />
                </div>

                <div
                  v-if="impactResult"
                  class="rounded-lg border p-3 text-[12px] space-y-2"
                  :class="impactResult.error ? 'bg-red-50 border-red-200 text-red-800' : 'bg-slate-50 border-slate-200 text-slate-800'"
                >
                  <div class="flex flex-wrap items-center justify-between gap-2 font-medium tabular">
                    <span>
                      扫描在途单 {{ impactResult.scannedOpenTickets }} 条 · 命中
                      <strong :class="impactResult.hitCount > 0 ? 'text-red-600' : 'text-emerald-700'">
                        {{ impactResult.hitCount }}
                      </strong>
                      条
                    </span>
                    <span class="text-[11px] text-slate-400">{{ impactResult.elapsedMs }}ms</span>
                  </div>
                  <div v-if="impactResult.error" class="text-red-700">{{ impactResult.error }}</div>
                  <div v-else-if="impactResult.affectedInstances?.length" class="space-y-1">
                    <div
                      v-for="hit in impactResult.affectedInstances"
                      :key="hit.instanceCode"
                      class="rounded-md bg-white border border-slate-200 px-2.5 py-1.5 text-[11.5px] flex items-center justify-between gap-2"
                    >
                      <span class="truncate"><strong>{{ hit.instanceCode }}</strong> · {{ hit.title }}</span>
                      <span class="text-slate-400 shrink-0">{{ hit.depotName }}</span>
                    </div>
                  </div>
                  <div v-else class="text-[11.5px] text-emerald-700">当前可见在途单未命中。请另用实际表单字段试算边界值。</div>
                </div>
              </div>

              <section v-if="draftHostedCount" class="bz-card p-4 space-y-3 text-xs">
                <p v-if="activeDraft.draftPayload?._hostedImport" class="text-emerald-700">台账已入库，共 {{ draftHostedCount }} 条。重新发布不会重复导入。</p>
                <template v-else>
                  <label class="flex gap-2 font-semibold">
                    <input v-model="publishSelection.includeHostedInstances" type="checkbox" />
                    导入 {{ sheets.length }} 张工作表的 {{ draftHostedCount }} 条有效记录
                  </label>
                  <p>模型仅查看每表前 8 条样例。请逐表核对场站和字段，未映射的列不会写入。</p>
                  <template v-if="publishSelection.includeHostedInstances">
                    <article v-for="(binding,i) in sheetBindings" :key="i" class="border-t pt-3 space-y-2">
                      <strong>{{ sheets[i].name }}（{{ sheets[i].count }} 条）</strong>
                      <div class="grid md:grid-cols-2 gap-2">
                        <label>目标本体
                          <select class="bz-input w-full h-8" v-model="binding.typeCode" @change="matchColumns(binding,i)">
                            <option value="">选择已勾选的轻托管本体</option>
                            <option v-for="t in importTypes" :key="t.typeCode" :value="t.typeCode">{{ t.typeName }} ({{ t.typeCode }})</option>
                          </select>
                        </label>
                        <label>目标场站
                          <select class="bz-input w-full h-8" v-model="binding.depotId">
                            <option value="">逐行匹配场站，空值按上传人补齐</option>
                            <option v-for="(label,id) in auth.deptLabelMap" :key="id" :value="id">整表指定为 {{ label }} ({{ id }})</option>
                          </select>
                        </label>
                      </div>
                      <div class="grid md:grid-cols-2 gap-2">
                        <label v-for="field in importFields(binding)" :key="fieldKey(field)">
                          {{ field.label || fieldKey(field) }} {{ field.required ? '（必填）' : '' }}
                          <select class="bz-input w-full h-8" v-model="binding.columns[fieldKey(field)]">
                            <option value="">不导入该字段</option>
                            <option v-for="col in sheets[i].headers" :key="col" :value="col">{{ col }}</option>
                          </select>
                        </label>
                      </div>
                      <p class="text-amber-700" v-if="unmapped(binding,i).length">未映射列：{{ unmapped(binding,i).join('、') }}</p>
                    </article>
                  </template>
                </template>
              </section>

              <div v-if="draftExperience" class="bz-card p-3.5 space-y-1">
                <div class="flex items-center justify-between gap-2">
                  <span class="text-[12.5px] font-semibold text-slate-900">{{ draftExperience.experienceTitle }}</span>
                  <span v-if="draftExperience.savedMinutes" class="bz-tag tabular">预计提效 {{ draftExperience.savedMinutes }} 分钟</span>
                </div>
                <p class="text-[12px] text-slate-600 leading-relaxed">{{ draftExperience.experienceContent }}</p>
              </div>
            </template>

            <!-- TAB 5: 完整结构化 JSON -->
            <template v-else-if="resultTab === 'json'">
              <div class="flex items-center justify-between gap-2">
                <span class="text-[12px] text-slate-500">直接修改 JSON 后点击应用，图元本体、Action 表单与沙盘预览将实时同步</span>
                <button
                  type="button"
                  class="bz-btn-secondary h-7 px-3 text-[11.5px] shrink-0"
                  @click="applyRawJsonChanges"
                >
                  应用 JSON 修改
                </button>
              </div>

              <JsonCodeViewerEditor
                v-model="rawJsonEditorText"
                label="五合一萃取结构化 JSON（图元本体 / 关系 / Action 表单 / 规章 / 沙盘）"
                default-mode="tree"
                body-height-class="h-[430px] min-h-[430px]"
              />
            </template>
          </div>

          <!-- Sticky Bottom Action Bar with Live Selection Summary -->
          <div class="px-4 py-3 border-t border-slate-200 bg-white flex flex-wrap items-center justify-between gap-2 shrink-0">
            <div class="flex items-center gap-2 flex-wrap min-w-0">
              <button
                type="button"
                class="bz-btn-secondary h-8 px-3 text-[12px]"
                :disabled="savingDraft"
                @click="saveDraftEdits(false)"
              >
                {{ savingDraft ? '保存中...' : '保存草稿' }}
              </button>
              <button
                type="button"
                class="bz-btn-ghost h-8 px-2.5 text-[12px] text-red-600 hover:bg-red-50 hover:text-red-700"
                @click="deleteDraftByCode(activeDraft.draftCode)"
              >
                删除
              </button>
              <span class="text-[11.5px] text-slate-400 tabular truncate" :title="selectionSummaryText">
                {{ selectionSummaryText }}
              </span>
              <button
                v-if="totalSelectedPublishCount < totalAvailablePublishCount || excludedFields.size"
                type="button"
                class="text-[11.5px] text-blue-700 hover:underline whitespace-nowrap"
                @click="selectAllPublishItems"
              >
                全选
              </button>
            </div>

            <div class="flex items-center gap-2 shrink-0">
              <button
                v-if="activeDraft.status === 'PUBLISHED'"
                type="button"
                class="bz-btn-secondary h-8 px-3 text-[12px]"
                @click="router.push('/ontology')"
              >
                前往本体编排 →
              </button>
              <button
                type="button"
                class="bz-btn-primary h-8 px-4 text-[12px]"
                :disabled="publishing || totalSelectedPublishCount === 0"
                @click="publishDraft"
              >
                {{
                  publishing
                    ? '发布中...'
                    : activeDraft.status === 'PUBLISHED'
                      ? `重新发布已选项 (${totalSelectedPublishCount})`
                      : `发布已选项 (${totalSelectedPublishCount})`
                }}
              </button>
            </div>
          </div>
        </template>
      </section>
    </div>

    <!-- =========================================================
         VIEW 2: Dedicated Historical Extraction Records (历史记录)
         ========================================================= -->
    <section v-else class="bz-surface flex-1 min-h-0 flex flex-col overflow-hidden">
      <!-- Filter Toolbar (<= 3 direct filter controls) -->
      <div class="px-4 py-3 border-b border-slate-200 flex flex-wrap items-center justify-between gap-2.5 shrink-0">
        <div class="flex items-center gap-2 flex-wrap">
          <select
            v-model="historyDomainFilter"
            class="bz-input h-8 px-2.5 text-[12px] text-slate-700"
            title="按行业域筛选历史萃取记录"
          >
            <option value="ALL">全部行业域</option>
            <option v-for="d in domainOptions" :key="d.domainCode" :value="d.domainCode">
              {{ d.domainName }}
            </option>
          </select>

          <div class="bz-segmented text-[11.5px]">
            <button
              v-for="st in historyStatusFilters"
              :key="st.value"
              type="button"
              class="bz-seg-btn px-2.5 py-1"
              :class="{ active: historyStatusFilter === st.value }"
              @click="historyStatusFilter = st.value"
            >
              {{ st.label }}
            </button>
          </div>

          <input
            v-model="historyKeyword"
            type="text"
            placeholder="搜索标题或编码"
            class="bz-input h-8 px-2.5 text-[12px] w-44"
          />
        </div>

        <div class="flex items-center gap-2 shrink-0">
          <span class="text-[11.5px] text-slate-400 tabular whitespace-nowrap">
            共 {{ filteredHistoryDrafts.length }} 条
          </span>
          <button
            type="button"
            class="bz-btn-secondary h-8 px-3 text-[12px]"
            :disabled="loadingHistory"
            @click="refreshHistoryAndDomains"
          >
            {{ loadingHistory ? '刷新中...' : '刷新' }}
          </button>
        </div>
      </div>

      <!-- History Records Table (5 columns, table-fixed, zero squeeze at 1280px) -->
      <div class="flex-1 min-h-0 overflow-y-auto">
        <div
          v-if="filteredHistoryDrafts.length === 0"
          class="p-12 flex flex-col items-center justify-center text-center gap-2.5"
        >
          <div class="text-[14px] font-semibold text-slate-800">暂无匹配的历史萃取记录</div>
          <p class="text-[12px] text-slate-500">
            {{ dbDrafts.length === 0 ? '上传录音、文档或文字完成首次萃取后，记录将自动保存至此' : '请调整上方行业域或状态筛选条件' }}
          </p>
          <button
            v-if="dbDrafts.length === 0"
            type="button"
            class="bz-btn-primary h-8 px-4 text-[12px] mt-1"
            @click="startFreshExtraction"
          >
            去新建萃取
          </button>
        </div>

        <table v-else class="w-full table-fixed text-left border-collapse text-[12.5px]">
          <thead class="sticky top-0 z-10 bg-slate-50 border-b border-slate-200 text-[11.5px] font-semibold text-slate-500">
            <tr>
              <th class="py-2.5 px-4 w-[31%]">萃取主题</th>
              <th class="py-2.5 px-3 w-[14%]">行业域</th>
              <th class="py-2.5 px-3 w-[23%]">产出与模型</th>
              <th class="py-2.5 px-3 w-[17%]">状态与时间</th>
              <th class="py-2.5 px-4 w-[15%] text-right">操作</th>
            </tr>
          </thead>
          <tbody class="divide-y divide-slate-100">
            <tr
              v-for="d in filteredHistoryDrafts"
              :key="d.draftCode"
              class="hover:bg-slate-50 transition cursor-pointer"
              @click="openHistoricalDraft(d)"
            >
              <td class="py-3 px-4 min-w-0">
                <div class="font-medium text-slate-900 truncate" :title="d.draftTitle">
                  {{ d.draftTitle }}
                </div>
                <div class="text-[11px] font-mono text-slate-400 truncate mt-0.5">
                  {{ d.draftCode }}
                  <span v-if="sourceMaterialNames(d)" :title="sourceMaterialNames(d)">
                    · {{ sourceMaterialCount(d) }} 份素材
                  </span>
                </div>
              </td>

              <td class="py-3 px-3 whitespace-nowrap">
                <span class="bz-tag">
                  {{ resolveDomainName(d.industryDomain, d.industryDomainName) }}
                </span>
              </td>

              <td class="py-3 px-3 min-w-0">
                <div class="text-[12px] text-slate-700 truncate tabular">
                  本体 {{ countList(d.draftPayload?.objectTypes) }} · 表单 {{ countList(d.draftPayload?.actions) }} · 沙盘 {{ hasSimPlans(d) ? 1 : 0 }}
                </div>
                <div class="text-[11px] text-slate-400 truncate tabular mt-0.5">
                  {{ extractModelLabel(d) }}
                </div>
              </td>

              <td class="py-3 px-3 whitespace-nowrap">
                <div class="flex items-center gap-1.5">
                  <span
                    class="bz-tag"
                    :class="d.status === 'PUBLISHED' ? 'bz-tag-status-ok' : 'bz-tag-status-warn'"
                  >
                    {{ statusShortLabel(d.status) }}
                  </span>
                </div>
                <div class="text-[11px] text-slate-400 tabular mt-1">
                  {{ formatDateTime(d.createdAt) }}
                </div>
              </td>

              <td class="py-3 px-4 text-right whitespace-nowrap" @click.stop>
                <div class="inline-flex items-center gap-1">
                  <button
                    type="button"
                    class="bz-btn-secondary h-7 px-2.5 text-[11.5px]"
                    @click="openHistoricalDraft(d)"
                  >
                    查看
                  </button>
                  <button
                    type="button"
                    class="bz-btn-ghost h-7 px-2 text-[11.5px] text-red-600 hover:bg-red-50 hover:text-red-700"
                    @click="deleteDraftByCode(d.draftCode)"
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
</template>

<script setup lang="ts">
import ModelPicker from '@/components/ModelPicker.vue'
import {useModels} from '@/stores/models'
import { ref, reactive, computed, nextTick, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import http, { extractErrorMessage, extractIntercept, type ApiResponse } from '@/api/http'
import { useAuthStore, type IndustryDomainOption } from '@/stores/auth'
import DialogFormPreview, {
  type ActionPreviewInput,
  type FieldDef,
  type OntologyPreviewInput,
  type SimulationPreviewInput
} from '@/components/DialogFormPreview.vue'
import JsonCodeViewerEditor from '@/components/JsonCodeViewerEditor.vue'
import LatticeLoader from '@/components/LatticeLoader.vue'

interface ExcelReport {
  fileName: string
  headers?: string[]
  totalDataRows: number
  validRows: number
  blankRowCount: number
  duplicateCount: number
  autoFilledDepotCount: number
  issues: string[]
  cleanedRows: Record<string, unknown>[]
  schemaSummary: string
}

interface UploadedMaterial {
  materialId: string
  fileName: string
  category: 'AUDIO' | 'DOCUMENT' | 'SPREADSHEET'
  extension: string
  sizeBytes: number
  charCount: number
  extractedText: string
  transcript: string
  previewText?: string
  audioUrl?: string
  localObjectUrl?: string
  durationSeconds?: number | null
  asrNotice?: string
  parseWarning?: string
  excelReport?: ExcelReport
  expanded?: boolean
}

interface LinkTypeDraft {
  linkCode: string
  linkName: string
  sourceObjectType: string
  targetObjectType: string
  cardinality?: string
  semanticDesc?: string
}

interface ExtractMeta {
  llmUsed?: boolean
  ruleFallback?: boolean
  model?: string
  elapsedMs?: number
  totalTokens?: number
  llmError?: string
  reasoningContent?: string
  reasoningSummary?: string
}

interface DraftRecord {
  draftCode: string
  draftTitle: string
  industryDomain: string
  industryDomainName?: string
  status: string
  createdBy?: string
  createdAt?: string | null
  publishedAt?: string | null
  sourceMaterials?: unknown[]
  draftPayload: Record<string, unknown>
  impactScanResult?: Record<string, unknown>
}

interface ImpactResult {
  valid?: boolean
  error?: string
  elapsedMs: number
  scannedOpenTickets: number
  hitCount: number
  affectedInstances: { instanceCode: string; title: string; depotName: string }[]
}

const auth = useAuthStore()
const router = useRouter()

// Top-level page tab: 新建萃取 vs 历史记录
const pageTab = ref<'workbench' | 'history'>('workbench')
const viewingFromHistory = ref(false)

const models=useModels()

// Industry Domains (live from sys_industry_domain)
const domainOptions = computed<IndustryDomainOption[]>(() => auth.industryDomains || [])
const industryDomain = ref('')

const currentDomainDesc = computed(() => {
  const found = domainOptions.value.find((d) => d.domainCode === industryDomain.value)
  return found?.description || ''
})

// Intake state (starts 100% empty)
const customTitle = ref('')
const freeText = ref('')
const uploadedMaterials = ref<UploadedMaterial[]>([])
const isDragging = ref(false)
const uploadingMaterial = ref(false)

// Live Browser Speech Dictation (Web Speech API)
type SpeechRecInstance = {
  lang: string
  continuous: boolean
  interimResults: boolean
  onresult: ((ev: { resultIndex: number; results: ArrayLike<{ isFinal: boolean; 0: { transcript: string } }> }) => void) | null
  onerror: ((ev: { error: string }) => void) | null
  onend: (() => void) | null
  start: () => void
  stop: () => void
}
const speechSupported = computed(() => {
  if (typeof window === 'undefined') return false
  const w = window as unknown as Record<string, unknown>
  return Boolean(w.SpeechRecognition || w.webkitSpeechRecognition)
})
const isRecordingSpeech = ref(false)
let speechRecognizer: SpeechRecInstance | null = null

// Extraction & Live Stream State (starts with activeDraft = null)
const extracting = ref(false)
const extractElapsedSec = ref(0)
let extractTimer: ReturnType<typeof setInterval> | null = null
let streamAbortController: AbortController | null = null

const extractionStages = [
  { key: 'PREPARE', label: '素材装载' },
  { key: 'THINKING', label: '模型思考' },
  { key: 'GENERATING', label: '生成 JSON' },
  { key: 'PERSISTING', label: '校验落库' }
] as const
const streamStage = ref<'PREPARE' | 'THINKING' | 'GENERATING' | 'PERSISTING'>('PREPARE')
const thinkingLoaderStatus = computed<'working' | 'done'>(() =>
  streamStage.value === 'PREPARE' || streamStage.value === 'THINKING' ? 'working' : 'done'
)
const streamStageLabel = ref('')
const streamReasoning = ref('')
const streamContent = ref('')
const reasoningBoxRef = ref<HTMLElement | null>(null)
const contentBoxRef = ref<HTMLElement | null>(null)
const liveReasoningExpanded = ref(false)
const showRawLiveReasoning = ref(false)
const liveJsonExpanded = ref(false)
const showDraftReasoning = ref(false)
const showRawDraftReasoning = ref(false)

const savingDraft = ref(false)
const scanningImpact = ref(false)
const publishing = ref(false)
const loadingHistory = ref(false)

const dbDrafts = ref<DraftRecord[]>([])
const activeDraft = ref<DraftRecord | null>(null)
const resultTab = ref<'ontology' | 'action' | 'simulation' | 'rule' | 'json'>('ontology')
const selectedObjectIdx = ref(0)
const selectedActionIdx = ref(0)
const rawJsonEditorText = ref('{}')
const impactResult = ref<ImpactResult | null>(null)

// History Filters
const historyDomainFilter = ref('ALL')
const historyStatusFilter = ref<'ALL' | 'DRAFT' | 'REVIEWED' | 'PUBLISHED'>('ALL')
const historyKeyword = ref('')
const historyStatusFilters: { value: 'ALL' | 'DRAFT' | 'REVIEWED' | 'PUBLISHED'; label: string }[] = [
  { value: 'ALL', label: '全部' },
  { value: 'DRAFT', label: '草稿' },
  { value: 'REVIEWED', label: '已核对' },
  { value: 'PUBLISHED', label: '已发布' }
]

const editableRule = reactive({
  enforcementLevel: 'HARD_BLOCK',
  boundActionCode: '',
  ruleCode: 'RULE-AUTO-01',
  ruleName: '',
  docRefNo: '',
  originalText: '',
  spelExpression: ''
})

// Selective publish choices (user can check/uncheck individual objectTypes, links, actions, rule, simulation, hostedInstances)
const publishSelection = reactive({
  objectTypeCodes: [] as string[],
  linkCodes: [] as string[],
  actionCodes: [] as string[],
  includeRule: true,
  includeSimulation: false,
  includeHostedInstances: true
})

const canExtract = computed(() => {
  return uploadedMaterials.value.length > 0 || freeText.value.trim().length > 0
})

const filteredHistoryDrafts = computed(() => {
  const kw = historyKeyword.value.trim().toLowerCase()
  return dbDrafts.value.filter((d) => {
    if (historyDomainFilter.value !== 'ALL' && d.industryDomain !== historyDomainFilter.value) {
      return false
    }
    if (historyStatusFilter.value !== 'ALL' && d.status !== historyStatusFilter.value) {
      return false
    }
    if (kw) {
      const hay = `${d.draftTitle || ''} ${d.draftCode || ''} ${d.industryDomainName || ''}`.toLowerCase()
      if (!hay.includes(kw)) return false
    }
    return true
  })
})

const activeExtractMeta = computed<ExtractMeta | null>(() => {
  const m = activeDraft.value?.draftPayload?._extractMeta
  return m && typeof m === 'object' ? (m as ExtractMeta) : null
})

const draftSummary = computed(() => {
  const s = activeDraft.value?.draftPayload?.summary
  return typeof s === 'string' ? s.trim() : ''
})

const draftReasoningText = computed(() => {
  const meta = activeExtractMeta.value
  const full = typeof meta?.reasoningContent === 'string' ? meta.reasoningContent.trim() : ''
  if (full) return full
  return typeof meta?.reasoningSummary === 'string' ? meta.reasoningSummary.trim() : ''
})

interface DistilledThought {
  highlights: string[]
  latestLine: string
  foldedCount: number
  hasMoreRaw: boolean
}

function distillReasoning(raw: string): DistilledThought {
  const trimmed = (raw || '').trim()
  if (!trimmed) {
    return { highlights: [], latestLine: '', foldedCount: 0, hasMoreRaw: false }
  }
  // 剔除代码块与多行 JSON 片段，避免思考面板被草稿 JSON 刷屏
  const withoutFences = trimmed.replace(/```[\s\S]*?```/g, '\n')
  const rawLines = withoutFences
    .split(/\r?\n/)
    .map((l) => l.trim())
    .filter(Boolean)

  const noisePattern = /^(\{|\}|\[|\]|"[A-Za-z0-9_]+":|Hmm\b|Wait\b|Let me\b|Actually\b|Maybe\b|Okay\b|So\b|Now\b|I'll\b|I think\b)/i
  const cjkPattern = /[\u4e00-\u9fa5]/
  const bulletPrefix = /^([•\-*·▪►]|\d+[.、)）])\s*/

  const highlights: string[] = []
  const seen = new Set<string>()
  let foldedCount = 0

  for (const line of rawLines) {
    // 跳过纯 JSON 行或明显的英文犹豫/自言自语行
    if (noisePattern.test(line)) {
      foldedCount++
      continue
    }
    const cleaned = line.replace(bulletPrefix, '').replace(/\*\*/g, '').trim()
    if (cleaned.length < 4) {
      foldedCount++
      continue
    }
    const hasCjk = cjkPattern.test(cleaned)
    // 如果是一大段纯英文推理（几乎不含中文），默认折叠为冗余细节
    if (!hasCjk && cleaned.length > 24) {
      foldedCount++
      continue
    }
    // 过长单行截断为精炼要点，完整内容可在二级折叠中查看
    const concise = cleaned.length > 110 ? `${cleaned.slice(0, 108)}…` : cleaned
    if (seen.has(concise)) {
      foldedCount++
      continue
    }
    seen.add(concise)
    highlights.push(concise)
  }

  // 如果原文全是非中文导致 highlights 为空，兜底保留最多 3 条非 JSON 首尾摘要
  if (highlights.length === 0) {
    for (const line of rawLines) {
      if (/^[\{\}\[\]"]/.test(line)) continue
      const cleaned = line.replace(bulletPrefix, '').replace(/\*\*/g, '').trim()
      if (cleaned.length >= 6) {
        highlights.push(cleaned.length > 100 ? `${cleaned.slice(0, 98)}…` : cleaned)
        if (highlights.length >= 3) break
      }
    }
  }

  const maxHighlights = 8
  const visibleHighlights = highlights.slice(0, maxHighlights)
  if (highlights.length > maxHighlights) {
    foldedCount += highlights.length - maxHighlights
  }
  const latestLine = highlights[highlights.length - 1] || ''
  const hasMoreRaw = foldedCount > 0 || trimmed.length > visibleHighlights.join('').length + 40

  return {
    highlights: visibleHighlights,
    latestLine,
    foldedCount,
    hasMoreRaw
  }
}

const liveThought = computed<DistilledThought>(() => distillReasoning(streamReasoning.value))
const draftThought = computed<DistilledThought>(() => distillReasoning(draftReasoningText.value))

function stageState(idx: number): 'done' | 'active' | 'pending' {
  const curIdx = extractionStages.findIndex((s) => s.key === streamStage.value)
  if (idx < curIdx) return 'done'
  if (idx === curIdx) return 'active'
  return 'pending'
}

function scrollStreamBox(el: HTMLElement | null) {
  if (!el) return
  nextTick(() => {
    el.scrollTop = el.scrollHeight
  })
}

function cancelExtractStream() {
  if (streamAbortController) {
    streamAbortController.abort()
    streamAbortController = null
  }
}

const draftObjectTypes = computed<OntologyPreviewInput[]>(() => {
  const list = activeDraft.value?.draftPayload?.objectTypes
  return Array.isArray(list) ? (list as OntologyPreviewInput[]) : []
})

const currentObjectType = computed<OntologyPreviewInput | null>(() => {
  return draftObjectTypes.value[selectedObjectIdx.value] || draftObjectTypes.value[0] || null
})

// Only exclusions are saved, so new fields and drafts without a selection start checked.
const excludedFields = reactive(new Map<string, Set<string>>())

function fieldKey(field: FieldDef) {
  return String(field.key || field.name || field.label || '').trim()
}

const currentFieldRows = computed(() => {
  const ot = currentObjectType.value
  const excluded = excludedFields.get(ot?.typeCode || '')
  return (ot?.fieldSchema || []).map(field => {
    const key = fieldKey(field)
    return { field, key, checked: !excluded?.has(key) }
  })
})

const selectedFields = computed(() => currentFieldRows.value.filter(row => row.checked).map(row => row.field))

function toggleField(key: string) {
  const code = currentObjectType.value?.typeCode
  if (!code) return
  const excluded = excludedFields.get(code) || new Set<string>()
  if (!excluded.delete(key)) excluded.add(key)
  if (excluded.size) excludedFields.set(code, excluded)
  else excludedFields.delete(code)
}

function toggleAllFields() {
  const code = currentObjectType.value?.typeCode
  if (!code) return
  if (selectedFields.value.length === currentFieldRows.value.length) {
    excludedFields.set(code, new Set(currentFieldRows.value.map(row => row.key)))
  } else {
    excludedFields.delete(code)
  }
}

const selectedOntologyPreview = computed<OntologyPreviewInput | null>(() => {
  const ot = currentObjectType.value
  if (!ot) return null
  return {
    ...ot,
    fieldSchema: selectedFields.value,
    industryDomain: ot.industryDomain || activeDraft.value?.industryDomain || 'GENERAL'
  }
})

const draftLinkTypes = computed<LinkTypeDraft[]>(() => {
  const list = activeDraft.value?.draftPayload?.linkTypes
  return Array.isArray(list) ? (list as LinkTypeDraft[]) : []
})

const draftActions = computed<ActionPreviewInput[]>(() => {
  const list = activeDraft.value?.draftPayload?.actions
  return Array.isArray(list) ? (list as ActionPreviewInput[]) : []
})

const currentAction = computed<ActionPreviewInput | null>(() => {
  return draftActions.value[selectedActionIdx.value] || draftActions.value[0] || null
})

const draftSimulation = computed(() => {
  const sim = activeDraft.value?.draftPayload?.simulation
  return (sim && typeof sim === 'object' ? sim : {}) as {
    simCode?: string
    simName?: string
    industryDomain?: string
    triggerObjectType?: string
    summary?: string
    strategyConfig?: SimulationPreviewInput['strategyConfig']
  }
})

const draftSimulationPreview = computed<SimulationPreviewInput | null>(() => {
  const sim = draftSimulation.value
  if (!sim?.strategyConfig?.plans || sim.strategyConfig.plans.length === 0) return null
  return {
    simCode: String(sim.simCode || 'SIM_DRAFT'),
    simName: String(sim.simName || activeDraft.value?.draftTitle || '沙盘草稿'),
    industryDomain: String(sim.industryDomain || activeDraft.value?.industryDomain || 'GENERAL'),
    triggerObjectType: String(sim.triggerObjectType || 'Incident'),
    strategyConfig: sim.strategyConfig
  }
})

const linkedActionForSimulation = computed<ActionPreviewInput | null>(() => {
  const plans = draftSimulationPreview.value?.strategyConfig?.plans || []
  const bindCode = plans[0]?.bindAction
  if (bindCode) {
    const matched = draftActions.value.find((a) => a.actionCode === bindCode)
    if (matched) return matched
  }
  return draftActions.value[0] || null
})

const isFallback = computed(() => activeExtractMeta.value?.ruleFallback || activeExtractMeta.value?.llmUsed === false || activeExtractMeta.value?.model === 'deterministic-fallback')
type SheetBinding = { typeCode: string; depotId:string; columns: Record<string,string> }
type SheetInfo = { name:string; count:number; headers:string[] }
const sheetBindings=ref<SheetBinding[]>([])
const sheets=computed<SheetInfo[]>(()=>{
  const payload=activeDraft.value?.draftPayload
  if(Array.isArray(payload?.hostedSheets)) return payload.hostedSheets
  const rows=payload?.hostedInstances
  return Array.isArray(rows) && rows.length ? [{ name:'历史台账',count:rows.length,headers:Object.keys(rows[0]) }] : []
})
const importTypes=computed(()=>draftObjectTypes.value.filter(t=>t.typeCode && isObjectSelected(t.typeCode)
  && !['Incident','Asset','WorkOrder','LeaveRequest'].includes(t.typeCode) && (!t.adapterMode || t.adapterMode==='HOSTED_LEDGER')))
function importFields(binding:SheetBinding) {
  const fields=importTypes.value.find(t=>t.typeCode===binding.typeCode)?.fieldSchema || []
  return fields.filter(f=>!excludedFields.get(binding.typeCode)?.has(fieldKey(f)))
}
function matchColumns(binding:SheetBinding,i:number) {
  binding.columns={}
  for(const field of importFields(binding)){
    const key=fieldKey(field)
    binding.columns[key]=sheets.value[i].headers.find(c=>c===key || c===field.label) || ''
  }
}
function unmapped(binding:SheetBinding,i:number) {
  return sheets.value[i].headers.filter(c=>!importFields(binding).some(f=>binding.columns[fieldKey(f)]===c))
}

const draftHostedCount = computed(() => {
  const list = activeDraft.value?.draftPayload?.hostedInstances
  return Array.isArray(list) ? list.length : 0
})

const draftExperience = computed<{ experienceTitle?: string; experienceContent?: string; savedMinutes?: number } | null>(() => {
  const exp = activeDraft.value?.draftPayload?.experience
  return exp && typeof exp === 'object'
    ? (exp as { experienceTitle?: string; experienceContent?: string; savedMinutes?: number })
    : null
})

const hasDraftRule = computed(() => {
  const r = activeDraft.value?.draftPayload?.rule
  return Boolean(r && typeof r === 'object' && Object.keys(r as Record<string, unknown>).length > 0)
})

const selectedObjectCount = computed(() =>
  draftObjectTypes.value.filter((ot) => isObjectSelected(ot.typeCode)).length
)

const selectedLinkCount = computed(() =>
  draftLinkTypes.value.filter((lk) => isLinkSelected(lk.linkCode)).length
)

const selectedActionCount = computed(() =>
  draftActions.value.filter((act) => isActionSelected(act.actionCode)).length
)

const totalAvailablePublishCount = computed(() => {
  return (
    draftObjectTypes.value.length +
    draftLinkTypes.value.length +
    draftActions.value.length +
    (hasDraftRule.value ? 1 : 0) +
    (draftSimulationPreview.value ? 1 : 0) +
    (draftHostedCount.value > 0 ? 1 : 0)
  )
})

const totalSelectedPublishCount = computed(() => {
  return (
    selectedObjectCount.value +
    selectedLinkCount.value +
    selectedActionCount.value +
    (hasDraftRule.value && publishSelection.includeRule ? 1 : 0) +
    (draftSimulationPreview.value && publishSelection.includeSimulation ? 1 : 0) +
    (draftHostedCount.value > 0 && publishSelection.includeHostedInstances ? 1 : 0)
  )
})

const selectionSummaryText = computed(() => {
  const parts: string[] = []
  if (draftObjectTypes.value.length > 0) parts.push(`本体 ${selectedObjectCount.value}/${draftObjectTypes.value.length}`)
  if (draftActions.value.length > 0) parts.push(`表单 ${selectedActionCount.value}/${draftActions.value.length}`)
  if (draftSimulationPreview.value) parts.push(`沙盘 ${publishSelection.includeSimulation ? '1/1' : '0/1'}`)
  if (hasDraftRule.value) parts.push(`规则 ${publishSelection.includeRule ? '1/1' : '0/1'}`)
  return parts.length > 0 ? `已选：${parts.join(' · ')}` : '暂无可发布项'
})

function formatSelRatio(selected: number, total: number): string {
  if (total === 0) return '0'
  return selected === total ? String(total) : `${selected}/${total}`
}

function isObjectSelected(code?: string): boolean {
  return Boolean(code && publishSelection.objectTypeCodes.includes(code))
}

function toggleObjectSelection(code?: string) {
  if (!code) return
  const idx = publishSelection.objectTypeCodes.indexOf(code)
  if (idx >= 0) publishSelection.objectTypeCodes.splice(idx, 1)
  else publishSelection.objectTypeCodes.push(code)
}

function isLinkSelected(code?: string): boolean {
  return Boolean(code && publishSelection.linkCodes.includes(code))
}

function toggleLinkSelection(code?: string) {
  if (!code) return
  const idx = publishSelection.linkCodes.indexOf(code)
  if (idx >= 0) publishSelection.linkCodes.splice(idx, 1)
  else publishSelection.linkCodes.push(code)
}

function isActionSelected(code?: string): boolean {
  return Boolean(code && publishSelection.actionCodes.includes(code))
}

function toggleActionSelection(code?: string) {
  if (!code) return
  const idx = publishSelection.actionCodes.indexOf(code)
  if (idx >= 0) publishSelection.actionCodes.splice(idx, 1)
  else publishSelection.actionCodes.push(code)
}

function selectAllPublishItems() {
  excludedFields.clear()
  publishSelection.objectTypeCodes = draftObjectTypes.value
    .map((ot) => String(ot.typeCode || ''))
    .filter(Boolean)
  publishSelection.linkCodes = draftLinkTypes.value
    .map((lk) => String(lk.linkCode || ''))
    .filter(Boolean)
  publishSelection.actionCodes = draftActions.value
    .map((act) => String(act.actionCode || ''))
    .filter(Boolean)
  publishSelection.includeRule = true
  publishSelection.includeSimulation = true
  publishSelection.includeHostedInstances = !activeDraft.value?.draftPayload?._hostedImport
}

function initPublishSelectionFromPayload(payload: Record<string, unknown>) {
  const allObjCodes = (Array.isArray(payload.objectTypes) ? payload.objectTypes : [])
    .map((ot) => String((ot as Record<string, unknown>)?.typeCode || ''))
    .filter(Boolean)
  const allLinkCodes = (Array.isArray(payload.linkTypes) ? payload.linkTypes : [])
    .map((lk) => String((lk as Record<string, unknown>)?.linkCode || ''))
    .filter(Boolean)
  const allActionCodes = (Array.isArray(payload.actions) ? payload.actions : [])
    .map((act) => String((act as Record<string, unknown>)?.actionCode || ''))
    .filter(Boolean)

  const saved = payload._publishSelection as Record<string, unknown> | undefined
  excludedFields.clear()
  const savedFields = saved?.excludedFieldKeysByType as Record<string, unknown> | undefined
  for (const ot of draftObjectTypes.value) {
    if (!ot.typeCode) continue
    const keys = savedFields?.[ot.typeCode]
    if (!Array.isArray(keys)) continue
    const excluded = new Set((ot.fieldSchema || []).map(fieldKey).filter(key => keys.includes(key)))
    if (excluded.size) excludedFields.set(ot.typeCode, excluded)
  }
  if (saved && typeof saved === 'object') {
    publishSelection.objectTypeCodes = Array.isArray(saved.objectTypeCodes)
      ? (saved.objectTypeCodes as unknown[]).map(String).filter((c) => allObjCodes.includes(c))
      : [...allObjCodes]
    publishSelection.linkCodes = Array.isArray(saved.linkCodes)
      ? (saved.linkCodes as unknown[]).map(String).filter((c) => allLinkCodes.includes(c))
      : [...allLinkCodes]
    publishSelection.actionCodes = Array.isArray(saved.actionCodes)
      ? (saved.actionCodes as unknown[]).map(String).filter((c) => allActionCodes.includes(c))
      : [...allActionCodes]
    publishSelection.includeRule = saved.includeRule !== false
    publishSelection.includeSimulation = saved.includeSimulation === true
    publishSelection.includeHostedInstances = saved.includeHostedInstances !== false
  } else {
    publishSelection.objectTypeCodes = [...allObjCodes]
    publishSelection.linkCodes = [...allLinkCodes]
    publishSelection.actionCodes = [...allActionCodes]
    publishSelection.includeRule = true
    publishSelection.includeSimulation = false
    publishSelection.includeHostedInstances = true
  }
  if(payload._hostedImport) publishSelection.includeHostedInstances=false
  sheetBindings.value=sheets.value.map((_,i)=>{
    const previous=Array.isArray(saved?.sheetBindings) ? saved.sheetBindings[i] : null
    if(previous?.columns) return previous
    const binding:SheetBinding={typeCode:importTypes.value.length===1 ? importTypes.value[0].typeCode || '' : '',depotId:'',columns:{}}
    matchColumns(binding,i)
    return binding
  })
}

function buildPublishSelectionPayload() {
  return {
    objectTypeCodes: [...publishSelection.objectTypeCodes],
    excludedFieldKeysByType: Object.fromEntries(Array.from(excludedFields, ([code, keys]) => [code, [...keys]])),
    linkCodes: [...publishSelection.linkCodes],
    actionCodes: [...publishSelection.actionCodes],
    includeRule: publishSelection.includeRule,
    includeSimulation: publishSelection.includeSimulation,
    includeHostedInstances: publishSelection.includeHostedInstances && !activeDraft.value?.draftPayload?._hostedImport,
    sheetBindings: sheetBindings.value.map(b=>({typeCode:b.typeCode,depotId:b.depotId,
      columns:Object.fromEntries(importFields(b).map(f=>[fieldKey(f),b.columns[fieldKey(f)]]).filter(pair=>pair[1]))}))
  }
}

function resolveDomainName(code: string, serverName?: string) {
  if (serverName && serverName !== code) return serverName
  return auth.domainLabelMap[code] || domainOptions.value.find((d) => d.domainCode === code)?.domainName || code
}

function statusShortLabel(status: string) {
  if (status === 'PUBLISHED') return '已发布'
  if (status === 'REVIEWED') return '已核对'
  return '草稿'
}

function categoryLabel(cat: string) {
  if (cat === 'AUDIO') return '录音'
  if (cat === 'SPREADSHEET') return '表格'
  return '文档'
}

function formatSize(bytes: number) {
  if (!bytes || bytes < 1024) return `${bytes || 0} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

function formatDateTime(iso?: string | null) {
  if (!iso) return '—'
  const dt = new Date(iso)
  if (Number.isNaN(dt.getTime())) return iso
  const m = String(dt.getMonth() + 1).padStart(2, '0')
  const d = String(dt.getDate()).padStart(2, '0')
  const h = String(dt.getHours()).padStart(2, '0')
  const min = String(dt.getMinutes()).padStart(2, '0')
  return `${m}-${d} ${h}:${min}`
}

function countList(val: unknown): number {
  return Array.isArray(val) ? val.length : 0
}

function hasSimPlans(d: DraftRecord): boolean {
  const sim = d.draftPayload?.simulation as Record<string, unknown> | undefined
  const cfg = sim?.strategyConfig as Record<string, unknown> | undefined
  return Array.isArray(cfg?.plans) && cfg.plans.length > 0
}

function modelDisplayName(model?: string) {
  if (!model) return '模型'
  if (model === 'deterministic-fallback') return '兜底模板'
  return model
}

function extractModelLabel(d: DraftRecord): string {
  const meta = d.draftPayload?._extractMeta as ExtractMeta | undefined
  if (!meta?.model) return '历史草稿'
  const sec = meta.elapsedMs ? ` · ${(meta.elapsedMs / 1000).toFixed(1)}s` : ''
  return `${modelDisplayName(meta.model)}${sec}`
}

function sourceMaterialCount(d: DraftRecord): number {
  return Array.isArray(d.sourceMaterials) ? d.sourceMaterials.length : 0
}

function sourceMaterialNames(d: DraftRecord): string {
  if (!Array.isArray(d.sourceMaterials) || d.sourceMaterials.length === 0) return ''
  return d.sourceMaterials
    .map((m) => {
      if (typeof m === 'string') return m
      if (m && typeof m === 'object') return String((m as Record<string, unknown>).fileName || '')
      return ''
    })
    .filter(Boolean)
    .join('、')
}

function ensureValidSelectedDomain() {
  const list = domainOptions.value
  if (list.length === 0) return
  if (!industryDomain.value || !list.some((d) => d.domainCode === industryDomain.value)) {
    industryDomain.value = list[0].domainCode
  }
}

function clearIntake() {
  for (const m of uploadedMaterials.value) {
    if (m.localObjectUrl) URL.revokeObjectURL(m.localObjectUrl)
  }
  uploadedMaterials.value = []
  freeText.value = ''
  customTitle.value = ''
}

function startFreshExtraction() {
  clearIntake()
  activeDraft.value = null
  impactResult.value = null
  viewingFromHistory.value = false
  pageTab.value = 'workbench'
  ensureValidSelectedDomain()
}

async function openHistoryTab() {
  pageTab.value = 'history'
  await refreshHistoryAndDomains()
}

function openHistoricalDraft(d: DraftRecord) {
  bindDraftToEditor(d)
  if (d.industryDomain && domainOptions.value.some((opt) => opt.domainCode === d.industryDomain)) {
    industryDomain.value = d.industryDomain
  }
  viewingFromHistory.value = true
  resultTab.value = 'ontology'
  pageTab.value = 'workbench'
}

async function uploadFiles(files: FileList | File[]) {
  const list = Array.from(files)
  if (list.length === 0) return
  uploadingMaterial.value = true
  try {
    for (const file of list) {
      const fd = new FormData()
      fd.append('file', file)
      const res = await http.post<ApiResponse<Omit<UploadedMaterial, 'transcript' | 'localObjectUrl' | 'expanded'>>>(
        '/extraction/upload-material',
        fd,
        {
          headers: { 'Content-Type': 'multipart/form-data' },
          timeout: 60000
        }
      )
      const data = res.data.data
      const localObjectUrl = data.category === 'AUDIO' ? URL.createObjectURL(file) : undefined
      uploadedMaterials.value.push({
        ...data,
        transcript: data.category === 'AUDIO' ? data.extractedText || '' : '',
        localObjectUrl,
        expanded: data.category === 'SPREADSHEET'
      })
    }
    auth.showToast(`已上传并解析 ${list.length} 个素材文件`, 'success')
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast(extractErrorMessage(err, '文件上传解析失败'), 'danger')
  } finally {
    uploadingMaterial.value = false
  }
}

function handleFileSelect(e: Event) {
  const input = e.target as HTMLInputElement
  if (input.files && input.files.length > 0) {
    void uploadFiles(input.files)
  }
  input.value = ''
}

function handleFileDrop(e: DragEvent) {
  isDragging.value = false
  const files = e.dataTransfer?.files
  if (files && files.length > 0) {
    void uploadFiles(files)
  }
}

function removeMaterial(materialId: string) {
  const idx = uploadedMaterials.value.findIndex((m) => m.materialId === materialId)
  if (idx >= 0) {
    const target = uploadedMaterials.value[idx]
    if (target.localObjectUrl) URL.revokeObjectURL(target.localObjectUrl)
    uploadedMaterials.value.splice(idx, 1)
  }
}

function toggleSpeechDictation() {
  if (isRecordingSpeech.value) {
    speechRecognizer?.stop()
    isRecordingSpeech.value = false
    return
  }
  if (!speechSupported.value) {
    auth.showToast('当前浏览器不支持实时语音听写，请使用 Chrome/Edge 或直接上传录音并补充纪要', 'amber')
    return
  }
  const w = window as unknown as Record<string, new () => SpeechRecInstance>
  const SpeechCtor = w.SpeechRecognition || w.webkitSpeechRecognition
  const rec = new SpeechCtor()
  rec.lang = 'zh-CN'
  rec.continuous = true
  rec.interimResults = false
  rec.onresult = (event) => {
    let appended = ''
    for (let i = event.resultIndex; i < event.results.length; i++) {
      if (event.results[i].isFinal) {
        appended += event.results[i][0].transcript
      }
    }
    if (appended.trim()) {
      freeText.value = freeText.value.trim()
        ? `${freeText.value.trim()}\n${appended.trim()}`
        : appended.trim()
    }
  }
  rec.onerror = (ev) => {
    isRecordingSpeech.value = false
    auth.showToast(`语音听写中止：${ev.error}`, 'amber')
  }
  rec.onend = () => {
    isRecordingSpeech.value = false
  }
  speechRecognizer = rec
  rec.start()
  isRecordingSpeech.value = true
  auth.showToast('已开启中文语音听写，请直接对着麦克风口述业务需求', 'info')
}

function syncJsonTextFromActiveDraft() {
  try {
    const clone = JSON.parse(JSON.stringify(activeDraft.value?.draftPayload || {}))
    delete clone.hostedSheets
    delete clone.hostedInstances
    delete clone._hostedImport
    delete clone._extractMeta
    delete clone._publishSelection
    rawJsonEditorText.value = JSON.stringify(clone, null, 2)
  } catch {
    rawJsonEditorText.value = '{}'
  }
}

function openJsonTab() {
  syncJsonTextFromActiveDraft()
  resultTab.value = 'json'
}

function applyRawJsonChanges() {
  if (!activeDraft.value) return
  try {
    const parsed = JSON.parse(rawJsonEditorText.value)
    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
      auth.showToast('根节点必须是合法 JSON 对象', 'danger')
      return
    }
    for(const key of ['_extractMeta','_hostedImport','hostedSheets','hostedInstances'])
      parsed[key]=activeDraft.value.draftPayload?.[key]
    parsed._publishSelection = buildPublishSelectionPayload()
    activeDraft.value.draftPayload = parsed
    if (typeof parsed.draftTitle === 'string' && parsed.draftTitle.trim()) {
      activeDraft.value.draftTitle = parsed.draftTitle.trim()
    }
    bindRuleFromPayload(parsed, activeDraft.value.draftTitle)
    initPublishSelectionFromPayload(parsed)
    selectedObjectIdx.value = 0
    selectedActionIdx.value = 0
    auth.showToast('JSON 修改已同步至图元、表单与沙盘预览', 'success')
  } catch (e) {
    auth.showToast(`JSON 语法错误：${e instanceof Error ? e.message : '请检查格式'}`, 'danger')
  }
}

function bindRuleFromPayload(payload: Record<string, unknown>, fallbackTitle: string) {
  const rule = (payload?.rule || {}) as Record<string, unknown>
  editableRule.enforcementLevel = String(rule.enforcementLevel || 'HARD_BLOCK')
  editableRule.boundActionCode = String(rule.boundActionCode || '')
  editableRule.ruleCode = String(rule.ruleCode || 'RULE-AUTO-01')
  editableRule.ruleName = String(rule.ruleName || fallbackTitle)
  editableRule.docRefNo = String(rule.docRefNo || '')
  editableRule.originalText = String(rule.originalText || '')
  editableRule.spelExpression = String(rule.spelExpression || '')
}

function bindDraftToEditor(d: DraftRecord) {
  activeDraft.value = JSON.parse(JSON.stringify(d))
  selectedObjectIdx.value = 0
  selectedActionIdx.value = 0
  showDraftReasoning.value = false
  showRawDraftReasoning.value = false
  bindRuleFromPayload(d.draftPayload || {}, d.draftTitle)
  initPublishSelectionFromPayload(d.draftPayload || {})
  syncJsonTextFromActiveDraft()
  const prevScan = d.impactScanResult as ImpactResult | undefined
  impactResult.value = prevScan && typeof prevScan.elapsedMs === 'number' ? prevScan : null
}

async function runExtract() {
  if (!canExtract.value) return
  extracting.value = true
  extractElapsedSec.value = 0
  streamStage.value = 'PREPARE'
  streamStageLabel.value = '正在装载素材与行业域上下文'
  streamReasoning.value = ''
  streamContent.value = ''
  liveReasoningExpanded.value = false
  showRawLiveReasoning.value = false
  liveJsonExpanded.value = false
  streamAbortController = new AbortController()

  extractTimer = setInterval(() => {
    extractElapsedSec.value += 1
  }, 1000)

  try {
    const token = localStorage.getItem('baize_jwt_token') || ''
    const resp = await fetch('/api/extraction/extract-stream', {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Accept: 'text/event-stream',
        ...(token ? { Authorization: `Bearer ${token}` } : {})
      },
      body: JSON.stringify({
        industryDomain: industryDomain.value,
        ...models.params,
        draftTitle: customTitle.value.trim(),
        freeText: freeText.value,
        materials: uploadedMaterials.value.map((m) => ({
          materialId: m.materialId,
          fileName: m.fileName,
          category: m.category,
          extension: m.extension,
          sizeBytes: m.sizeBytes,
          audioUrl: m.audioUrl,
          durationSeconds: m.durationSeconds,
          extractedText: m.extractedText,
          transcript: m.transcript,
          excelReport: m.excelReport
        }))
      }),
      signal: streamAbortController.signal
    })

    if (!resp.ok) {
      let msg = `请求失败 (${resp.status})`
      try {
        const errJson = (await resp.json()) as { code?: string; message?: string; auditMeta?: Record<string, unknown> }
        if (errJson?.message) msg = errJson.message
      } catch {
        // ignore JSON parse error
      }
      throw new Error(msg)
    }

    if (!resp.body) {
      throw new Error('浏览器未返回可读流')
    }

    const reader = resp.body.getReader()
    const decoder = new TextDecoder('utf-8')
    let buffer = ''
    let finalCreated: (DraftRecord & {
      llmUsed?: boolean
      model?: string
      elapsedMs?: number
      llmError?: string
    }) | null = null
    let streamErrorMsg: string | null = null

    const handleSseBlock = (block: string) => {
      const lines = block.split(/\r?\n/)
      let eventType = 'message'
      const dataLines: string[] = []
      for (const line of lines) {
        if (line.startsWith('event:')) {
          eventType = line.slice(6).trim()
        } else if (line.startsWith('data:')) {
          dataLines.push(line.slice(5).trim())
        }
      }
      if (dataLines.length === 0) return
      const rawData = dataLines.join('\n')
      let parsed: Record<string, unknown>
      try {
        parsed = JSON.parse(rawData) as Record<string, unknown>
      } catch {
        return
      }

      if (eventType === 'stage') {
        const st = String(parsed.stage || 'PREPARE') as 'PREPARE' | 'THINKING' | 'GENERATING' | 'PERSISTING'
        streamStage.value = st
        if (parsed.retry === true) {
          streamContent.value = ''
          streamReasoning.value = ''
        }
        if (st === 'GENERATING' || st === 'PERSISTING') {
          liveReasoningExpanded.value = false
          showRawLiveReasoning.value = false
        }
        if (typeof parsed.label === 'string' && parsed.label) {
          streamStageLabel.value = parsed.label
        }
      } else if (eventType === 'reasoning') {
        const delta = typeof parsed.delta === 'string' ? parsed.delta : ''
        if (delta) {
          streamReasoning.value += delta
          scrollStreamBox(reasoningBoxRef.value)
        }
      } else if (eventType === 'content') {
        const delta = typeof parsed.delta === 'string' ? parsed.delta : ''
        if (delta) {
          streamContent.value += delta
          scrollStreamBox(contentBoxRef.value)
        }
      } else if (eventType === 'done') {
        finalCreated = parsed as unknown as typeof finalCreated
      } else if (eventType === 'error') {
        streamErrorMsg = typeof parsed.message === 'string' ? parsed.message : '流式萃取发生异常'
      }
    }

    while (true) {
      const { value, done } = await reader.read()
      if (value) {
        buffer += decoder.decode(value, { stream: true })
        const blocks = buffer.split(/\r?\n\r?\n/)
        buffer = blocks.pop() || ''
        for (const blk of blocks) {
          if (blk.trim()) handleSseBlock(blk)
        }
      }
      if (done) {
        if (buffer.trim()) handleSseBlock(buffer)
        break
      }
    }

    if (streamErrorMsg) {
      throw new Error(streamErrorMsg)
    }
    if (!finalCreated) {
      throw new Error('萃取连接提前中断，未收到结果')
    }

    const created = finalCreated as DraftRecord & {
      llmUsed?: boolean
      model?: string
      elapsedMs?: number
      llmError?: string
    }
    await refreshDrafts()
    const saved = dbDrafts.value.find((d) => d.draftCode === created.draftCode) || created
    bindDraftToEditor(saved)
    viewingFromHistory.value = false
    resultTab.value = 'ontology'

    if (created.llmUsed) {
      auth.showToast(
        `${modelDisplayName(created.model)} 萃取完成（${((created.elapsedMs || 0) / 1000).toFixed(1)}s），已写入历史记录`,
        'success'
      )
    } else {
      auth.showToast(
        `已生成兜底草稿 [${created.draftCode}]（${created.llmError || '大模型未返回合法 JSON'}）`,
        'amber'
      )
    }
  } catch (err) {
    if (err instanceof DOMException && err.name === 'AbortError') {
      auth.showToast('已取消本次萃取', 'info')
    } else {
      const intercept = extractIntercept(err)
      if (intercept) auth.setIntercept(intercept)
      else auth.showToast(extractErrorMessage(err, '大模型萃取失败，请检查网络或后端日志'), 'danger')
    }
  } finally {
    extracting.value = false
    streamAbortController = null
    if (extractTimer) {
      clearInterval(extractTimer)
      extractTimer = null
    }
  }
}

async function saveDraftEdits(silent = false) {
  if (!activeDraft.value) return
  savingDraft.value = true
  try {
    const payloadCopy = JSON.parse(JSON.stringify(activeDraft.value.draftPayload || {}))
    payloadCopy.draftTitle = activeDraft.value.draftTitle
    payloadCopy._publishSelection = buildPublishSelectionPayload()
    payloadCopy.rule = {
      ...(payloadCopy.rule || {}),
      enforcementLevel: editableRule.enforcementLevel,
      boundActionCode: editableRule.boundActionCode,
      ruleCode: editableRule.ruleCode,
      ruleName: editableRule.ruleName,
      docRefNo: editableRule.docRefNo,
      originalText: editableRule.originalText,
      spelExpression: editableRule.spelExpression
    }
    const res = await http.put<ApiResponse<DraftRecord>>(
      `/extraction/drafts/${encodeURIComponent(activeDraft.value.draftCode)}`,
      { draftTitle: activeDraft.value.draftTitle, draftPayload: payloadCopy }
    )
    await refreshDrafts()
    bindDraftToEditor(res.data.data)
    if (!silent) {
      auth.showToast('草稿修改与勾选已保存', 'success')
    }
  } catch (err) {
    if (silent) throw err
    auth.showToast(extractErrorMessage(err, '保存草稿失败'), 'danger')
  } finally {
    savingDraft.value = false
  }
}

async function deleteDraftByCode(code: string) {
  try {
    await http.delete(`/extraction/drafts/${encodeURIComponent(code)}`)
    await refreshDrafts()
    if (activeDraft.value?.draftCode === code) {
      activeDraft.value = null
      impactResult.value = null
      viewingFromHistory.value = false
    }
    auth.showToast(`已删除记录 ${code}`, 'info')
  } catch (err) {
    auth.showToast(extractErrorMessage(err, '删除草稿失败'), 'danger')
  }
}

async function runImpactScan() {
  if (!activeDraft.value) return
  scanningImpact.value = true
  try {
    const res = await http.post<ApiResponse<ImpactResult>>(
      `/extraction/drafts/${encodeURIComponent(activeDraft.value.draftCode)}/impact-scan`,
      { spelExpression: editableRule.spelExpression }
    )
    impactResult.value = res.data.data
    auth.showToast(
      `SpEL 扫描完成：命中 ${res.data.data.hitCount} 条在途单（${res.data.data.elapsedMs}ms）`,
      'info'
    )
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast(extractErrorMessage(err, '影响面扫描失败'), 'danger')
  } finally {
    scanningImpact.value = false
  }
}

async function publishDraft() {
  if (!activeDraft.value) return
  const emptyIndex = draftObjectTypes.value.findIndex(ot => {
    const excluded = excludedFields.get(ot.typeCode || '')
    return isObjectSelected(ot.typeCode) && excluded && ot.fieldSchema?.every(field => excluded.has(fieldKey(field)))
  })
  if (emptyIndex >= 0) {
    resultTab.value = 'ontology'
    selectedObjectIdx.value = emptyIndex
    auth.showToast('请至少选择一个字段，或取消发布该本体', 'amber')
    return
  }
  if (totalSelectedPublishCount.value === 0) {
    auth.showToast('请至少勾选一项需要发布的萃取内容', 'amber')
    return
  }
  const hosting=publishSelection.includeHostedInstances && !activeDraft.value.draftPayload?._hostedImport && draftHostedCount.value>0
  if(hosting && sheetBindings.value.some(b=>!importFields(b).length ||
    !importFields(b).some(f=>b.columns[fieldKey(f)]) || importFields(b).some(f=>f.required && !b.columns[fieldKey(f)]))){
    resultTab.value='rule'
    auth.showToast('请在规章页逐表选择目标本体并映射必填列','amber')
    return
  }
  publishing.value = true
  try {
    await saveDraftEdits(true)
    const review:string[]=[]
    let expectedRuleVersion=0
    if(publishSelection.includeRule && activeDraft.value.draftPayload?.rule){
      const {data}=await http.get<ApiResponse<Array<{ruleCode:string;ruleVersion:number;boundActionCode:string;spelExpression:string;industryDomain:string;enforcementLevel:string}>>>('/rules',{params:{includeInactive:true}})
      const prev=data.data.find(r=>r.ruleCode===editableRule.ruleCode.toUpperCase())
      expectedRuleVersion=prev?.ruleVersion || 0
      if(prev) review.push('当前版本 v'+prev.ruleVersion+'　'+prev.industryDomain+'　'+prev.enforcementLevel+'　'+prev.boundActionCode+'\n'+prev.spelExpression)
      review.push('生效版本 v'+(expectedRuleVersion+1)+'　'+activeDraft.value.industryDomain+'　'+editableRule.enforcementLevel+'　'+editableRule.boundActionCode+'\n'+editableRule.ruleCode+'　'+editableRule.spelExpression)
    }
    if(expectedRuleVersion) review.push('发布后可在知识库的规章详情中恢复上一版，恢复将生成新版本。')
    if(hosting) sheetBindings.value.forEach((b,i)=>review.push(sheets.value[i].name+' → '+b.typeCode+'，'+sheets.value[i].count+' 条，'+(auth.deptLabelMap[b.depotId] || '逐行匹配场站')+'，未映射列 '+unmapped(b,i).length+' 个'))
    if(isFallback.value) review.unshift('当前内容为降级模板。请对照原文核实每项内容，确认即记录人工复核。')
    if(review.length && !window.confirm(review.join('\n\n')+'\n\n已核实以上内容，确认发布？')) return
    const res = await http.post<ApiResponse<{
      publishedTypes: number
      publishedLinks: number
      publishedActions: number
      publishedRules: number
      publishedSims: number
      publishedInstances: number
      traceId: string
    }>>(
      `/extraction/drafts/${encodeURIComponent(activeDraft.value.draftCode)}/publish`,
      { ...buildPublishSelectionPayload(), expectedRuleVersion, fallbackReviewed:isFallback.value }
    )
    const d = res.data.data
    await refreshDrafts()
    const refreshed = dbDrafts.value.find((item) => item.draftCode === activeDraft.value?.draftCode)
    if (refreshed) bindDraftToEditor(refreshed)
    auth.showToast(
      `已发布所选项：本体 ${d.publishedTypes} / 关系 ${d.publishedLinks} / 表单 ${d.publishedActions} / 规则 ${d.publishedRules} / 沙盘 ${d.publishedSims} / 入库 ${d.publishedInstances} 条`,
      'success'
    )
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
    else auth.showToast(extractErrorMessage(err, '发布失败，请检查 SpEL 语法或后端日志'), 'danger')
  } finally {
    publishing.value = false
  }
}

async function refreshDrafts() {
  const res = await http.get<ApiResponse<DraftRecord[]>>('/extraction/drafts')
  dbDrafts.value = res.data.data || []
}

async function refreshHistoryAndDomains() {
  loadingHistory.value = true
  try {
    await Promise.all([auth.loadDomainOptions(), refreshDrafts()])
    ensureValidSelectedDomain()
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
  } finally {
    loadingHistory.value = false
  }
}

onMounted(async () => {
  try {
    // 1. 始终实时从 sys_industry_domain 拉取最新行业域（含客户新加的行业域）
    // 2. 加载历史记录计数，但工作台默认保持 100% 空白，不预填示例素材也不自动打开旧草稿
    await Promise.all([auth.loadDomainOptions(), refreshDrafts()])
    ensureValidSelectedDomain()
  } catch (err) {
    const intercept = extractIntercept(err)
    if (intercept) auth.setIntercept(intercept)
  }
})

onUnmounted(() => {
  if (extractTimer) clearInterval(extractTimer)
  if (streamAbortController) streamAbortController.abort()
  if (isRecordingSpeech.value) speechRecognizer?.stop()
  for (const m of uploadedMaterials.value) {
    if (m.localObjectUrl) URL.revokeObjectURL(m.localObjectUrl)
  }
})
</script>
