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
            <div class="bz-segmented shrink-0" role="group" aria-label="切换大模型">
              <!-- DeepSeek (deep) -->
              <button
                type="button"
                class="bz-seg-btn h-6 w-7 flex items-center justify-center"
                :class="{ active: selectedModel === 'deep' }"
                title="DeepSeek（深度推理模型）"
                aria-label="DeepSeek"
                @click="selectedModel = 'deep'"
              >
                <svg class="w-4 h-4" viewBox="0 0 24 24" fill="none" aria-hidden="true">
                  <path
                    d="M21.2 9.4c-.9-.4-2-.1-2.8.4-.5-2.6-2.8-4.7-6.1-4.8-3.8-.1-7.2 2.4-8.3 5.8-.5 1.5-.5 3.1.1 4.4.9 2.1 3.1 3.7 6.3 3.8 3.6.1 6.7-1.6 7.8-4.5.2-.5.4-1.1.4-1.6.9-.1 1.9-.6 2.5-1.4.4-.5.6-1.3.1-2.1zm-11.9 3.1c-.6 0-1.1-.5-1.1-1.1s.5-1.1 1.1-1.1 1.1.5 1.1 1.1-.5 1.1-1.1 1.1zm4.6 3.5c-1.8.2-3.5-.3-4.6-1.2-.3-.2-.3-.7 0-.9.3-.2.7-.2 1 0 .8.6 2.1 1 3.5.8.4 0 .7.2.8.6 0 .4-.3.7-.7.7z"
                    :fill="selectedModel === 'deep' ? '#4D6BFE' : '#64748B'"
                  />
                  <path
                    d="M11.6 3.4c.5-.6 1.4-.9 2.2-.8-.3.7-.9 1.3-1.7 1.5-.3.1-.7-.3-.5-.7z"
                    :fill="selectedModel === 'deep' ? '#4D6BFE' : '#64748B'"
                  />
                </svg>
              </button>
              <!-- GLM / 智谱 (fast) -->
              <button
                type="button"
                class="bz-seg-btn h-6 w-7 flex items-center justify-center"
                :class="{ active: selectedModel === 'fast' }"
                title="GLM 智谱（快速萃取模型）"
                aria-label="GLM"
                @click="selectedModel = 'fast'"
              >
                <svg class="w-4 h-4" viewBox="0 0 24 24" fill="none" aria-hidden="true">
                  <rect
                    x="2.5"
                    y="2.5"
                    width="19"
                    height="19"
                    rx="5"
                    :fill="selectedModel === 'fast' ? '#2D5CF6' : '#64748B'"
                  />
                  <path
                    d="M7.5 8.2h9l-7.2 7.6h7.2"
                    stroke="#FFFFFF"
                    stroke-width="2.2"
                    stroke-linecap="round"
                    stroke-linejoin="round"
                  />
                  <circle cx="16.8" cy="15.8" r="1.15" fill="#93C5FD" />
                </svg>
              </button>
            </div>
          </div>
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
                  ? `${modelDisplayName(selectedModel)} 萃取中 · ${extractElapsedSec}s`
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
                  {{ streamStageLabel || `${modelDisplayName(selectedModel)} 正在萃取` }}
                </span>
              </div>
              <div class="flex items-center gap-2 shrink-0">
                <span class="bz-tag tabular">{{ modelDisplayName(selectedModel) }} · {{ extractElapsedSec }}s</span>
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

          <!-- Live Thinking Process + JSON Output Body -->
          <div class="p-4 flex-1 min-h-0 overflow-y-auto space-y-3 bg-slate-50/40">
            <!-- Reasoning / Thinking Card -->
            <div class="bz-card overflow-hidden">
              <div class="px-3.5 py-2 border-b border-slate-100 bg-white flex items-center justify-between gap-2">
                <div class="flex items-center gap-2 min-w-0">
                  <span
                    class="w-1.5 h-1.5 rounded-full shrink-0"
                    :class="streamStage === 'THINKING' ? 'bg-blue-600 animate-pulse' : 'bg-emerald-500'"
                  ></span>
                  <span class="text-[12.5px] font-semibold text-slate-900">思考过程</span>
                </div>
                <span class="text-[11px] text-slate-400 tabular">
                  {{ streamReasoning.length > 0 ? `${streamReasoning.length} 字` : '等待模型返回推理流...' }}
                </span>
              </div>

              <div
                ref="reasoningBoxRef"
                class="p-3.5 max-h-[340px] overflow-y-auto border-l-2 border-blue-600 bg-slate-50/70 text-[12px] text-slate-700 leading-relaxed whitespace-pre-wrap"
              >
                <template v-if="streamReasoning">
                  {{ streamReasoning }}<span v-if="streamStage === 'THINKING'" class="inline-block w-1.5 h-3.5 bg-blue-600 ml-0.5 align-middle animate-pulse"></span>
                </template>
                <div v-else class="text-slate-400 flex items-center gap-2 py-2">
                  <svg class="w-3.5 h-3.5 animate-spin text-blue-600" fill="none" viewBox="0 0 24 24">
                    <circle class="opacity-25" cx="12" cy="12" r="10" stroke="currentColor" stroke-width="3" />
                    <path class="opacity-75" fill="currentColor" d="M4 12a8 8 0 018-8v3a5 5 0 00-5 5H4z" />
                  </svg>
                  <span>正在连接 {{ modelDisplayName(selectedModel) }} 并建立推理流...</span>
                </div>
              </div>
            </div>

            <!-- Live JSON Generation Stream (appears once model emits structured JSON) -->
            <div v-if="streamContent.length > 0" class="rounded-[10px] border border-slate-800 bg-slate-950 overflow-hidden">
              <div class="px-3.5 py-2 bg-slate-900 border-b border-slate-800 flex items-center justify-between gap-2">
                <div class="flex items-center gap-2">
                  <span class="w-1.5 h-1.5 rounded-full bg-emerald-400 animate-pulse"></span>
                  <span class="text-[12px] font-medium text-slate-200">结构化 JSON 输出中</span>
                </div>
                <span class="text-[11px] font-mono text-slate-400 tabular">{{ streamContent.length }} chars</span>
              </div>
              <pre
                ref="contentBoxRef"
                class="p-3.5 max-h-[220px] overflow-y-auto font-mono text-[11.5px] text-slate-200 leading-relaxed whitespace-pre-wrap break-all m-0"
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

            <!-- Concise 1-line Summary + Collapsible Reasoning Process -->
            <div v-if="draftSummary || draftReasoningText" class="pb-2 space-y-2">
              <div class="flex items-center justify-between gap-2">
                <div
                  v-if="draftSummary"
                  class="text-[12px] text-slate-500 truncate min-w-0 flex-1"
                  :title="draftSummary"
                >
                  {{ draftSummary }}
                </div>
                <span v-else class="flex-1"></span>
                <button
                  v-if="draftReasoningText"
                  type="button"
                  class="bz-btn-ghost h-6 px-2 text-[11.5px] text-blue-700 hover:bg-blue-50 shrink-0"
                  @click="showDraftReasoning = !showDraftReasoning"
                >
                  <span>{{ showDraftReasoning ? '收起思考过程' : '查看思考过程' }}</span>
                  <span class="text-[10.5px] text-slate-400 tabular">({{ draftReasoningText.length }}字)</span>
                </button>
              </div>

              <div
                v-if="showDraftReasoning && draftReasoningText"
                class="rounded-lg border border-slate-200 border-l-2 border-l-blue-600 bg-slate-50/80 px-3 py-2.5 max-h-48 overflow-y-auto text-[11.5px] text-slate-600 leading-relaxed whitespace-pre-wrap"
              >
                {{ draftReasoningText }}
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
                        <th class="py-2 px-3.5 w-[32%]">字段名</th>
                        <th class="py-2 px-3 w-[32%]">字段键</th>
                        <th class="py-2 px-3 w-[20%]">类型</th>
                        <th class="py-2 px-3 w-[16%]">约束</th>
                      </tr>
                    </thead>
                    <tbody class="divide-y divide-slate-100">
                      <tr v-for="(f, fIdx) in currentObjectType.fieldSchema || []" :key="f.key || fIdx" class="hover:bg-slate-50">
                        <td class="py-2 px-3.5 font-medium text-slate-800 truncate" :title="f.label">{{ f.label || f.key }}</td>
                        <td class="py-2 px-3 font-mono text-[11.5px] text-slate-600 truncate" :title="f.key">{{ f.key }}</td>
                        <td class="py-2 px-3 font-mono text-[11px] text-slate-500 whitespace-nowrap">
                          {{ f.type || 'string' }}{{ f.unit ? ` (${f.unit})` : '' }}
                        </td>
                        <td class="py-2 px-3 whitespace-nowrap">
                          <span class="bz-tag text-[10.5px]">{{ f.required ? '必填' : '选填' }}</span>
                        </td>
                      </tr>
                    </tbody>
                  </table>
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
                    <div v-if="currentAction.sceneDescription" class="text-[12px] text-slate-600">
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
                  <div v-else class="text-[11.5px] text-emerald-700">当前在途单无冲突命中，可安全发布。</div>
                </div>
              </div>

              <div
                v-if="draftHostedCount > 0"
                class="bz-card p-3.5 flex items-center justify-between gap-2 bg-emerald-50/40 border-emerald-200 transition"
                :class="!publishSelection.includeHostedInstances ? 'opacity-60' : ''"
              >
                <label class="flex items-center gap-2 text-[12px] text-emerald-900 cursor-pointer select-none">
                  <input
                    v-model="publishSelection.includeHostedInstances"
                    type="checkbox"
                    class="w-3.5 h-3.5 rounded accent-blue-700 cursor-pointer shrink-0"
                  />
                  <span>
                    <strong>轻托管台账待入库：</strong>已附带 {{ draftHostedCount }} 条清洗通过的表格记录，勾选后发布将同步写入活本体实例库。
                  </span>
                </label>
                <span class="bz-tag bz-tag-status-ok tabular shrink-0">{{ draftHostedCount }} 条</span>
              </div>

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
                v-if="totalSelectedPublishCount < totalAvailablePublishCount"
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
import { ref, reactive, computed, nextTick, onMounted, onUnmounted } from 'vue'
import { useRouter } from 'vue-router'
import http, { extractErrorMessage, extractIntercept, type ApiResponse } from '@/api/http'
import { useAuthStore, type IndustryDomainOption } from '@/stores/auth'
import DialogFormPreview, {
  type ActionPreviewInput,
  type OntologyPreviewInput,
  type SimulationPreviewInput
} from '@/components/DialogFormPreview.vue'
import JsonCodeViewerEditor from '@/components/JsonCodeViewerEditor.vue'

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

// Selected Company LLM Model ('deep' = DeepSeek, 'fast' = GLM)
const selectedModel = ref<'deep' | 'fast'>('deep')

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
const streamStageLabel = ref('')
const streamReasoning = ref('')
const streamContent = ref('')
const reasoningBoxRef = ref<HTMLElement | null>(null)
const contentBoxRef = ref<HTMLElement | null>(null)
const showDraftReasoning = ref(false)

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
  includeSimulation: true,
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

const selectedOntologyPreview = computed<OntologyPreviewInput | null>(() => {
  const ot = currentObjectType.value
  if (!ot) return null
  return {
    ...ot,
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
  publishSelection.includeHostedInstances = true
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
    publishSelection.includeSimulation = saved.includeSimulation !== false
    publishSelection.includeHostedInstances = saved.includeHostedInstances !== false
  } else {
    publishSelection.objectTypeCodes = [...allObjCodes]
    publishSelection.linkCodes = [...allLinkCodes]
    publishSelection.actionCodes = [...allActionCodes]
    publishSelection.includeRule = true
    publishSelection.includeSimulation = true
    publishSelection.includeHostedInstances = true
  }
}

function buildPublishSelectionPayload() {
  return {
    objectTypeCodes: [...publishSelection.objectTypeCodes],
    linkCodes: [...publishSelection.linkCodes],
    actionCodes: [...publishSelection.actionCodes],
    includeRule: publishSelection.includeRule,
    includeSimulation: publishSelection.includeSimulation,
    includeHostedInstances: publishSelection.includeHostedInstances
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
  if (model === 'deep') return 'DeepSeek'
  if (model === 'fast') return 'GLM'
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
    const prevMeta = activeDraft.value.draftPayload?._extractMeta
    if (prevMeta && !parsed._extractMeta) {
      parsed._extractMeta = prevMeta
    }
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
  streamAbortController = new AbortController()

  extractTimer = setInterval(() => {
    extractElapsedSec.value += 1
  }, 1000)

  try {
    const cleanedRows: Record<string, unknown>[] = []
    for (const mat of uploadedMaterials.value) {
      if (mat.excelReport?.cleanedRows?.length) {
        cleanedRows.push(...mat.excelReport.cleanedRows)
      }
    }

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
        model: selectedModel.value,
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
          transcript: m.transcript
        })),
        cleanedRows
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
  if (totalSelectedPublishCount.value === 0) {
    auth.showToast('请至少勾选一项需要发布的萃取内容', 'amber')
    return
  }
  publishing.value = true
  try {
    await saveDraftEdits(true)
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
      buildPublishSelectionPayload()
    )
    const d = res.data.data
    await refreshDrafts()
    const refreshed = dbDrafts.value.find((item) => item.draftCode === activeDraft.value?.draftCode)
    if (refreshed) bindDraftToEditor(refreshed)
    auth.showToast(
      `已发布所选项：本体 ${d.publishedTypes} / 关系 ${d.publishedLinks} / 表单 ${d.publishedActions} / 规则 ${d.publishedRules} / 沙盘 ${d.publishedSims}`,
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
