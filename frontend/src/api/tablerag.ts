export interface ColumnInfo {
  name: string
  kind: 'numeric' | 'datetime' | 'categorical' | 'text'
  dtype: string
  min?: string
  max?: string
  topValues?: string[]
}

export interface UploadResponse {
  fileId: string
  originalName: string
  sheetName: string
  rowCount: number
  colCount: number
  columns: ColumnInfo[]
}

export interface FileRecord {
  fileId: string
  originalName: string
  sheetName: string
  rowCount: number | null
  colCount: number | null
  createTime: string
  status: 'ACTIVE' | 'UPDATING'
}

export interface FileDetailResponse {
  fileId: string
  originalName: string
  sheetName: string
  rowCount: number | null
  colCount: number | null
  columns: ColumnInfo[]
  rows: Record<string, string>[]
}

export interface ReasoningStep {
  thoughtAction: string
  observation: string
}

export interface QueryCallbacks {
  onStep: (step: ReasoningStep) => void
  onAnswer: (answer: string, stepCount: number, success: boolean) => void
  onError: (message: string) => void
}

export async function uploadFile(file: File, sheetIndex = 0): Promise<UploadResponse> {
  const form = new FormData()
  form.append('file', file)
  form.append('sheetIndex', String(sheetIndex))

  const res = await fetch('/api/upload', { method: 'POST', body: form })
  const text = await res.text()
  let data: any
  try {
    data = JSON.parse(text)
  } catch {
    throw new Error(`Server error (${res.status}): ${text.slice(0, 200) || 'empty response'}`)
  }
  if (!res.ok) throw new Error(data.error || 'Upload failed')
  return data as UploadResponse
}

const QUERY_TIMEOUT_MS = 120_000 // 2 min, matches server SseEmitter timeout

export function queryStream(fileId: string, query: string, callbacks: QueryCallbacks): () => void {
  const controller = new AbortController()
  const timeoutId = setTimeout(() => {
    controller.abort()
    callbacks.onError('Request timed out')
  }, QUERY_TIMEOUT_MS)

  fetch('/api/query', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ fileId, query }),
    signal: controller.signal
  }).then(async res => {
    if (!res.ok || !res.body) {
      callbacks.onError('Request failed')
      return
    }

    const reader = res.body.getReader()
    const decoder = new TextDecoder()
    let buffer = ''

    while (true) {
      const { done, value } = await reader.read()
      if (done) break

      buffer += decoder.decode(value, { stream: true })
      const lines = buffer.split('\n')
      buffer = lines.pop() ?? ''

      let eventName = ''
      let dataLine = ''

      for (const line of lines) {
        if (line.startsWith('event:')) {
          eventName = line.slice(6).trim()
        } else if (line.startsWith('data:')) {
          dataLine = line.slice(5).trim()
        } else if (line === '' && eventName && dataLine) {
          try {
            const payload = JSON.parse(dataLine)
            if (eventName === 'step') {
              callbacks.onStep({ thoughtAction: payload.thoughtAction, observation: payload.observation })
            } else if (eventName === 'answer') {
              callbacks.onAnswer(payload.answer, payload.stepCount, payload.success)
            } else if (eventName === 'error') {
              callbacks.onError(payload.message)
            }
          } catch {
            // ignore malformed event
          }
          eventName = ''
          dataLine = ''
        }
      }
    }
  }).catch(err => {
    if (err.name !== 'AbortError') callbacks.onError(err.message)
  }).finally(() => {
    clearTimeout(timeoutId)
  })

  return () => {
    clearTimeout(timeoutId)
    controller.abort()
  }
}

export async function listFiles(): Promise<FileRecord[]> {
  const res = await fetch('/api/files')
  const text = await res.text()
  let data: any
  try {
    data = JSON.parse(text)
  } catch {
    throw new Error(`Server error (${res.status}): ${text.slice(0, 200) || 'empty response'}`)
  }
  if (!res.ok) throw new Error(data?.error || 'Failed to load files')
  return data as FileRecord[]
}

export async function getFileDetail(fileId: string): Promise<FileDetailResponse> {
  const res = await fetch(`/api/files/${encodeURIComponent(fileId)}/detail`)
  const text = await res.text()
  let data: any
  try {
    data = JSON.parse(text)
  } catch {
    throw new Error(`Server error (${res.status}): ${text.slice(0, 200) || 'empty response'}`)
  }
  if (!res.ok) throw new Error(data?.error || 'Failed to load file detail')
  return data as FileDetailResponse
}

/**
 * Uploads a new version of an existing document and starts background re-indexing.
 * Returns immediately (202 Accepted); poll getFileStatus() to track completion.
 */
export async function updateFile(fileId: string, file: File, sheetIndex = 0): Promise<void> {
  const form = new FormData()
  form.append('file', file)
  form.append('sheetIndex', String(sheetIndex))

  const res = await fetch(`/api/files/${encodeURIComponent(fileId)}`, {
    method: 'PUT',
    body: form
  })
  const text = await res.text()
  let data: any
  try {
    data = JSON.parse(text)
  } catch {
    throw new Error(`Server error (${res.status}): ${text.slice(0, 200) || 'empty response'}`)
  }
  // 202 Accepted and 200 No-Change are both success
  if (!res.ok && res.status !== 202) throw new Error(data?.error || 'Update failed')
}

/**
 * Returns the current lifecycle status of a file: ACTIVE or UPDATING.
 * Throws if the fileId no longer exists (update completed and old record was hidden).
 */
export async function getFileStatus(fileId: string): Promise<'ACTIVE' | 'UPDATING'> {
  const res = await fetch(`/api/files/${encodeURIComponent(fileId)}/status`)
  if (res.status === 404) throw new Error('NOT_FOUND')
  const text = await res.text()
  let data: any
  try {
    data = JSON.parse(text)
  } catch {
    throw new Error(`Server error (${res.status}): ${text.slice(0, 200) || 'empty response'}`)
  }
  if (!res.ok) throw new Error(data?.error || 'Failed to get status')
  return data.status as 'ACTIVE' | 'UPDATING'
}

export async function deleteFile(fileId: string): Promise<void> {
  const res = await fetch(`/api/files/${encodeURIComponent(fileId)}`, { method: 'DELETE' })
  if (!res.ok) {
    const text = await res.text()
    let data: any
    try {
      data = JSON.parse(text)
    } catch {
      throw new Error(`Delete failed (${res.status}): ${text.slice(0, 200)}`)
    }
    throw new Error(data?.error || 'Delete failed')
  }
}
