export interface DistilledThought {
  highlights: string[]
  latestLine: string
  foldedCount: number
  hasMoreRaw: boolean
}

/**
 * 提炼大模型原始思考过程（与萃取工作台保持完全一致的清洗与精炼逻辑）：
 * 剔除代码块、JSON 片段与英文自言自语噪声，提取精炼中文要点，保留原文二级折叠。
 */
export function distillReasoning(raw: string): DistilledThought {
  const trimmed = (raw || '').trim()
  if (!trimmed) {
    return { highlights: [], latestLine: '', foldedCount: 0, hasMoreRaw: false }
  }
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
    if (!hasCjk && cleaned.length > 24) {
      foldedCount++
      continue
    }
    const concise = cleaned.length > 110 ? `${cleaned.slice(0, 108)}…` : cleaned
    if (seen.has(concise)) {
      foldedCount++
      continue
    }
    seen.add(concise)
    highlights.push(concise)
  }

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

export function modelDisplayName(model?: string | null): string {
  if (!model) return '模型'
  if (model === 'deterministic-fallback') return '兜底规则'
  return model
}

export interface SseStreamCallbacks {
  onStage?: (data: { stage: string; label?: string }) => void
  onReasoning?: (delta: string) => void
  onContent?: (delta: string) => void
  onDone?: (data: Record<string, unknown>) => void
  onError?: (message: string) => void
}

/**
 * 通用 SSE POST 流式读取器（适配 JSON 或 FormData 请求体，自动携带 JWT）。
 */
export async function consumePostSseStream(
  url: string,
  body: BodyInit,
  options: {
    contentType?: string
    signal?: AbortSignal
    callbacks: SseStreamCallbacks
  }
): Promise<Record<string, unknown> | null> {
  const token = localStorage.getItem('baize_jwt_token') || ''
  const headers: Record<string, string> = {
    Accept: 'text/event-stream',
    ...(token ? { Authorization: `Bearer ${token}` } : {})
  }
  if (options.contentType) {
    headers['Content-Type'] = options.contentType
  }

  const resp = await fetch(url, {
    method: 'POST',
    headers,
    body,
    signal: options.signal
  })

  if (!resp.ok) {
    let msg = `请求失败 (${resp.status})`
    try {
      const errJson = (await resp.json()) as { message?: string }
      if (errJson?.message) msg = errJson.message
    } catch {
      // ignore non-json error body
    }
    throw new Error(msg)
  }

  if (!resp.body) {
    throw new Error('浏览器未返回可读流')
  }

  const reader = resp.body.getReader()
  const decoder = new TextDecoder('utf-8')
  let buffer = ''
  let donePayload: Record<string, unknown> | null = null
  let streamErrorMsg: string | null = null

  const handleBlock = (block: string) => {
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
    let parsed: Record<string, unknown>
    try {
      parsed = JSON.parse(dataLines.join('\n')) as Record<string, unknown>
    } catch {
      return
    }

    if (eventType === 'stage') {
      options.callbacks.onStage?.({
        stage: String(parsed.stage || ''),
        label: typeof parsed.label === 'string' ? parsed.label : undefined
      })
    } else if (eventType === 'reasoning') {
      const delta = typeof parsed.delta === 'string' ? parsed.delta : ''
      if (delta) options.callbacks.onReasoning?.(delta)
    } else if (eventType === 'content') {
      const delta = typeof parsed.delta === 'string' ? parsed.delta : ''
      if (delta) options.callbacks.onContent?.(delta)
    } else if (eventType === 'done') {
      donePayload = parsed
      options.callbacks.onDone?.(parsed)
    } else if (eventType === 'error') {
      streamErrorMsg = typeof parsed.message === 'string' ? parsed.message : '流式处理异常'
      options.callbacks.onError?.(streamErrorMsg)
    }
  }

  while (true) {
    const { value, done } = await reader.read()
    if (value) {
      buffer += decoder.decode(value, { stream: true })
      const blocks = buffer.split(/\r?\n\r?\n/)
      buffer = blocks.pop() || ''
      for (const blk of blocks) {
        if (blk.trim()) handleBlock(blk)
      }
    }
    if (done) {
      if (buffer.trim()) handleBlock(buffer)
      break
    }
  }

  if (streamErrorMsg) {
    throw new Error(streamErrorMsg)
  }
  return donePayload
}
