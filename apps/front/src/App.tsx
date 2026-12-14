import {
  useCallback,
  useEffect,
  useRef,
  useState,
  type FormEvent,
  type KeyboardEvent,
} from 'react'
import ReactMarkdown from 'react-markdown'
import remarkGfm from 'remark-gfm'
import {
  ApiError,
  CHAT_ID_STORAGE_KEY,
  createChat,
  getChatHistory,
  sendMessageStream,
  type MessageStreamChunk,
} from './lib/api'
import './App.css'

interface ChatMessage {
  id: string
  role: 'user' | 'assistant'
  content: string
  sources?: string[]
  pending?: boolean
  error?: boolean
}

function createLocalId(): string {
  if (typeof crypto !== 'undefined' && 'randomUUID' in crypto) {
    return crypto.randomUUID()
  }
  return `${Date.now()}-${Math.random().toString(36).slice(2)}`
}

function SendIcon() {
  return (
    <svg
      viewBox="0 0 24 24"
      width="24"
      height="24"
      fill="currentColor"
      aria-hidden="true"
      focusable="false"
    >
      <path d="M3.4 20.4 21.85 12 3.4 3.6l-.01 6.53L14 12 3.39 13.87l.01 6.53Z" />
    </svg>
  )
}

function TypingIndicator() {
  return (
    <span className="typing-indicator" aria-label="Digitando">
      <span />
      <span />
      <span />
    </span>
  )
}

function AssistantMessage({ message }: { message: ChatMessage }) {
  const isTyping = message.pending && message.content.length === 0

  return (
    <div className="assistant-content">
      {isTyping ? (
        <TypingIndicator />
      ) : (
        <div className={`markdown${message.error ? ' markdown--error' : ''}`}>
          <ReactMarkdown remarkPlugins={[remarkGfm]}>
            {message.content}
          </ReactMarkdown>
        </div>
      )}

      {message.sources && message.sources.length > 0 && (
        <div className="message-sources">
          <span>Fontes:</span>
          <ul>
            {message.sources.map((source, index) => (
              <li key={`${source}-${index}`}>{source}</li>
            ))}
          </ul>
        </div>
      )}
    </div>
  )
}

function App() {
  const [messages, setMessages] = useState<ChatMessage[]>([])
  const [input, setInput] = useState('')
  const [isLoadingHistory, setIsLoadingHistory] = useState(true)
  const [isStreaming, setIsStreaming] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)

  const chatIdRef = useRef<string | null>(null)
  const messagesEndRef = useRef<HTMLDivElement>(null)
  const textareaRef = useRef<HTMLTextAreaElement>(null)
  const abortControllerRef = useRef<AbortController | null>(null)

  const scrollToBottom = useCallback(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'auto', block: 'end' })
  }, [])

  useEffect(() => {
    scrollToBottom()
  }, [messages, isLoadingHistory, scrollToBottom])

  useEffect(() => {
    textareaRef.current?.focus()
  }, [])

  const ensureChat = useCallback(async (): Promise<string> => {
    if (chatIdRef.current) return chatIdRef.current

    const { chatId } = await createChat()
    chatIdRef.current = chatId
    localStorage.setItem(CHAT_ID_STORAGE_KEY, chatId)
    return chatId
  }, [])

  // Recupera (ou cria) o chat e carrega o histórico ao abrir a página.
  useEffect(() => {
    let cancelled = false

    async function loadChat() {
      try {
        const storedChatId = localStorage.getItem(CHAT_ID_STORAGE_KEY)

        if (!storedChatId) {
          await ensureChat()
          return
        }

        chatIdRef.current = storedChatId

        try {
          const history = await getChatHistory(storedChatId)
          if (cancelled) return
          setMessages(
            history.map((item) => ({
              id: item.id,
              role: item.sender === 'USER' ? 'user' : 'assistant',
              content: item.content,
            })),
          )
        } catch (error) {
          if (cancelled) return
          // Chat salvo não existe mais no servidor: começa um novo.
          if (error instanceof ApiError && error.status === 404) {
            chatIdRef.current = null
            localStorage.removeItem(CHAT_ID_STORAGE_KEY)
            await ensureChat()
            return
          }
          throw error
        }
      } catch {
        if (!cancelled) {
          setNotice(
            'Não foi possível conectar ao servidor. Verifique se a API está no ar e tente enviar uma mensagem novamente.',
          )
        }
      } finally {
        if (!cancelled) setIsLoadingHistory(false)
      }
    }

    void loadChat()

    return () => {
      cancelled = true
      abortControllerRef.current?.abort()
    }
  }, [ensureChat])

  // Cresce o campo de texto conforme o usuário digita (até um limite).
  useEffect(() => {
    const textarea = textareaRef.current
    if (!textarea) return
    textarea.style.height = 'auto'
    textarea.style.height = `${Math.min(textarea.scrollHeight, 200)}px`
  }, [input])

  const appendToAssistantMessage = useCallback(
    (assistantId: string, chunk: MessageStreamChunk) => {
      setMessages((current) =>
        current.map((message) => {
          if (message.id !== assistantId) return message
          return {
            ...message,
            content: message.content + chunk.content,
            sources:
              chunk.sources && chunk.sources.length > 0
                ? chunk.sources
                : message.sources,
            pending: !chunk.done,
          }
        }),
      )
    },
    [],
  )

  const markAssistantMessageAsError = useCallback(
    (assistantId: string, text: string) => {
      setMessages((current) =>
        current.map((message) =>
          message.id === assistantId
            ? { ...message, content: text, pending: false, error: true }
            : message,
        ),
      )
    },
    [],
  )

  const streamAssistantReply = useCallback(
    async (chatId: string, userText: string, assistantId: string) => {
      const controller = new AbortController()
      abortControllerRef.current = controller
      await sendMessageStream(
        chatId,
        userText,
        (chunk) => appendToAssistantMessage(assistantId, chunk),
        controller.signal,
      )
    },
    [appendToAssistantMessage],
  )

  const handleSend = useCallback(
    async (rawText: string) => {
      const text = rawText.trim()
      if (!text || isStreaming) return

      const userMessage: ChatMessage = {
        id: createLocalId(),
        role: 'user',
        content: text,
      }
      const assistantMessage: ChatMessage = {
        id: createLocalId(),
        role: 'assistant',
        content: '',
        pending: true,
      }

      setMessages((current) => [...current, userMessage, assistantMessage])
      setInput('')
      setNotice(null)
      setIsStreaming(true)

      try {
        const chatId = await ensureChat()
        try {
          await streamAssistantReply(chatId, text, assistantMessage.id)
        } catch (error) {
          // Chat salvo pode ter sido removido do servidor: cria um novo e retenta uma vez.
          if (error instanceof ApiError && error.status === 404) {
            chatIdRef.current = null
            localStorage.removeItem(CHAT_ID_STORAGE_KEY)
            const newChatId = await ensureChat()
            await streamAssistantReply(newChatId, text, assistantMessage.id)
          } else {
            throw error
          }
        }

        setMessages((current) =>
          current.map((message) => {
            if (message.id !== assistantMessage.id) return message
            if (!message.pending) return message
            return message.content
              ? { ...message, pending: false }
              : {
                  ...message,
                  pending: false,
                  error: true,
                  content:
                    'Não recebi uma resposta. Tente enviar a mensagem novamente.',
                }
          }),
        )
      } catch {
        markAssistantMessageAsError(
          assistantMessage.id,
          'Não foi possível enviar sua mensagem. Verifique se a API está no ar e tente novamente.',
        )
      } finally {
        setIsStreaming(false)
        abortControllerRef.current = null
        textareaRef.current?.focus()
      }
    },
    [ensureChat, isStreaming, markAssistantMessageAsError, streamAssistantReply],
  )

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault()
    void handleSend(input)
  }

  const handleKeyDown = (event: KeyboardEvent<HTMLTextAreaElement>) => {
    if (event.key === 'Enter' && !event.shiftKey) {
      event.preventDefault()
      void handleSend(input)
    }
  }

  return (
    <div className="chat-shell">
      <main className="chat-main">
        <div className="messages-scroll">
          <div className="messages-column">
            {messages.length === 0 ? (
              <div className="welcome">
                <h1>Como posso ajudar?</h1>
                {isLoadingHistory && (
                  <p className="welcome-loading">Carregando conversa…</p>
                )}
              </div>
            ) : (
              messages.map((message) =>
                message.role === 'user' ? (
                  <div key={message.id} className="message message--user">
                    <div className="user-bubble">{message.content}</div>
                  </div>
                ) : (
                  <div key={message.id} className="message message--assistant">
                    <AssistantMessage message={message} />
                  </div>
                ),
              )
            )}
            <div ref={messagesEndRef} />
          </div>
        </div>
      </main>

      <footer className="composer-area">
        <div className="composer-column">
          {notice && messages.length > 0 && (
            <p className="composer-notice" role="status">
              {notice}
            </p>
          )}

          <form className="composer-form" onSubmit={handleSubmit}>
            <div className="composer-field">
              <label htmlFor="chat-input" className="sr-only">
                Escreva sua mensagem
              </label>
              <textarea
                ref={textareaRef}
                id="chat-input"
                value={input}
                onChange={(event) => setInput(event.target.value)}
                onKeyDown={handleKeyDown}
                placeholder="Escreva sua mensagem..."
                rows={3}
                disabled={isLoadingHistory}
                autoComplete="off"
              />
            </div>

            <button
              type="submit"
              className="send-button"
              aria-label="Enviar mensagem"
              disabled={!input.trim() || isStreaming || isLoadingHistory}
            >
              <SendIcon />
            </button>
          </form>

          <p className="disclaimer">
            <span aria-hidden="true">•</span> O chatbot pode cometer erros.
            Verifique informações importantes.
          </p>

          {notice && messages.length === 0 && (
            <p className="composer-notice" role="status">
              {notice}
            </p>
          )}
        </div>
      </footer>
    </div>
  )
}

export default App
