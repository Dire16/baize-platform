import axios from 'axios'

export interface ApiResponse<T = unknown> {
  success: boolean
  code: string
  message: string
  data: T
  auditMeta?: {
    traceId?: string
    dimension?: string
    target?: string
    recordedInAuditLog?: boolean
  }
  timestamp: string
}

export interface RedCardIntercept {
  code: string
  message: string
  traceId?: string
  dimension?: string
  target?: string
  timestamp: string
}

let unauthorizedHandler: (() => void) | null = null

export function registerUnauthorizedHandler(handler: () => void) {
  unauthorizedHandler = handler
}

const http = axios.create({
  baseURL: '/api',
  timeout: 15000
})

http.interceptors.request.use((config) => {
  const token = localStorage.getItem('baize_jwt_token')
  if (token) {
    config.headers.Authorization = `Bearer ${token}`
  }
  return config
})

http.interceptors.response.use(
  (response) => response,
  (error) => {
    if (axios.isAxiosError(error) && error.response?.status === 401) {
      const reqUrl = error.config?.url || ''
      if (!reqUrl.includes('/auth/login') && !reqUrl.includes('/auth/change-password')) {
        localStorage.removeItem('baize_jwt_token')
        if (unauthorizedHandler) {
          unauthorizedHandler()
        }
      }
    }
    return Promise.reject(error)
  }
)

export function extractIntercept(err: unknown): RedCardIntercept | null {
  if (axios.isAxiosError(err) && err.response?.data) {
    const body = err.response.data as ApiResponse
    if (body && body.success === false) {
      return {
        code: body.code,
        message: body.message,
        traceId: body.auditMeta?.traceId,
        dimension: body.auditMeta?.dimension,
        target: body.auditMeta?.target,
        timestamp: body.timestamp || new Date().toISOString()
      }
    }
  }
  return null
}

export function extractErrorMessage(err: unknown, fallback = '请求失败，请稍后重试'): string {
  if (axios.isAxiosError(err) && err.response?.data) {
    const body = err.response.data as Partial<ApiResponse>
    if (body?.message) {
      return body.message
    }
  }
  if (err instanceof Error && err.message) {
    return err.message
  }
  return fallback
}

export default http
