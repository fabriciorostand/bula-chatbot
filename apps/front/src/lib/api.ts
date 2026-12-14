const API_BASE_URL = (
  import.meta.env.VITE_API_URL ?? 'http://localhost:8080'
).replace(/\/$/, '')

export const CHAT_ID_STORAGE_KEY = 'bula-chat-id'

export interface CreateChatResponse {
  chatId: string
  createdAt: string
}

export interface MessageHistoryResponse {
  id: string
  sender: 'USER' | 'ASSISTANT'
  content: string
  sentAt: string
}

interface PageResponse<T> {
  content: T[]
  last?: boolean
  totalPages?: number
}

export interface MessageStreamChunk {
  content: string
  sources: string[]
  done: boolean
}

export class ApiError extends Error {
  status: number

  constructor(status: number, message: string) {
    super(message)
    this.status = status
  }
}

async function handleResponse<T>(response: Response): Promise<T> {
  if (!response.ok) {
    throw new ApiError(
      response.status,
      `A requisição falhou com status ${response.status}.`,
    )
  }
  return (await response.json()) as T
}

/** Cria um novo chat no backend e retorna o chatId. */
export async function createChat(): Promise<CreateChatResponse> {
  const response = await fetch(`${API_BASE_URL}/api/chats`, {
    method: 'POST',
  })
  return handleResponse<CreateChatResponse>(response)
}

/** Carrega todo o histórico paginado do chat, do mais antigo ao mais recente. */
export async function getChatHistory(chatId: string): Promise<MessageHistoryResponse[]> {
  const messages: MessageHistoryResponse[] = []
  let page = 0
  const size = 100

  for (;;) {
    const params = new URLSearchParams({
      page: String(page),
      size: String(size),
      sort: 'sentAt,asc',
    })
    const response = await fetch(
      `${API_BASE_URL}/api/chats/${chatId}/messages?${params.toString()}`,
    )
    const data = await handleResponse<PageResponse<MessageHistoryResponse>>(response)
    messages.push(...data.content)

    const isLastPage =
      data.last ??
      (data.totalPages === undefined ||
        page >= data.totalPages - 1 ||
        data.content.length < size)
    if (isLastPage) break
    page += 1
  }

  return messages
}

/**
 * Envia uma mensagem e consome o streaming (SSE) da resposta.
 * `onChunk` é chamado a cada evento recebido com o pedaço de texto (`content`).
 */
export async function sendMessageStream(
  chatId: string,
  message: string,
  onChunk: (chunk: MessageStreamChunk) => void,
  signal?: AbortSignal,
): Promise<MessageStreamChunk[]> {
  const response = await fetch(`${API_BASE_URL}/api/chats/${chatId}/messages`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'text/event-stream',
    },
    body: JSON.stringify({ message }),
    signal,
  })

  if (!response.ok) {
    throw new ApiError(
      response.status,
      `A requisição falhou com status ${response.status}.`,
    )
  }
  if (!response.body) {
    throw new Error('O servidor não retornou o corpo da resposta.')
  }

  const reader = response.body.getReader()
  const decoder = new TextDecoder()
  const received: MessageStreamChunk[] = []
  let buffer = ''

  const emitEvent = (rawEvent: string) => {
    const dataLines = rawEvent
      .split(/\r?\n/)
      .filter((line) => line.startsWith('data:'))
      .map((line) => line.slice('data:'.length).trimStart())

    if (dataLines.length === 0) return

    const payload = dataLines.join('\n')
    if (!payload || payload === '[DONE]') return

    try {
      const chunk = JSON.parse(payload) as MessageStreamChunk
      received.push(chunk)
      onChunk(chunk)
    } catch {
      // Evento parcial ou heartbeat do servidor: ignora.
    }
  }

  for (;;) {
    const { done, value } = await reader.read()
    if (done) break

    buffer += decoder.decode(value, { stream: true })

    let separatorIndex = buffer.indexOf('\n\n')
    while (separatorIndex !== -1) {
      emitEvent(buffer.slice(0, separatorIndex))
      buffer = buffer.slice(separatorIndex + 2)
      separatorIndex = buffer.indexOf('\n\n')
    }
  }

  buffer += decoder.decode()
  if (buffer.trim()) emitEvent(buffer)

  return received
}
