import http from '@/utils/http'
import type { AiCopyRequest, AiCopyResponse } from '@/types/aiCopy'

/** AI 文案生成（走 admin 转发） */
export function generateAiCopyAPI(data: AiCopyRequest) {
  return http<AiCopyResponse>({
    url: '/admin/ai/copy',
    method: 'post',
    data,
    timeout: 10000,
  })
}
