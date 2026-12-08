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

export default http
