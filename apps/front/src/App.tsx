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
  FAILED_MESSAGE_STORAGE_KEY,
  TITLE_GENERATION_FAILED_STATUS,
  getChatHistory,
  listChats,
  sendFirstMessageStream,
  sendMessageStream,
  type ChatResponse,
  type FailedMessageDraft,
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

function chatTitle(chat: ChatResponse): string {
  return chat.title?.trim() ?? ''
}

function readFailedMessageDraft(): FailedMessageDraft | null {
  try {
    const raw = localStorage.getItem(FAILED_MESSAGE_STORAGE_KEY)
    if (!raw) return null

    const parsed = JSON.parse(raw) as Partial<FailedMessageDraft>
    if (
      (typeof parsed.chatId !== 'string' && parsed.chatId !== null) ||
      typeof parsed.text !== 'string' ||
      typeof parsed.failedAt !== 'number'
    ) {
      return null
    }
    return { chatId: parsed.chatId, text: parsed.text, failedAt: parsed.failedAt }
  } catch {
    return null
  }
}

function saveFailedMessageDraft(draft: FailedMessageDraft): void {
  try {
    localStorage.setItem(FAILED_MESSAGE_STORAGE_KEY, JSON.stringify(draft))
  } catch {
    // Sem armazenamento disponível, a mensagem continua só na tela atual.
  }
}

function clearFailedMessageDraft(): void {
  try {
    localStorage.removeItem(FAILED_MESSAGE_STORAGE_KEY)
  } catch {
    // Sem armazenamento disponível, nada a limpar.
  }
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

function NewChatIcon() {
  return (
    <svg
      viewBox="0 0 24 24"
      width="20"
      height="20"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      strokeLinejoin="round"
      aria-hidden="true"
      focusable="false"
    >
      <path d="M12 20h9" />
      <path d="M16.5 3.5a2.12 2.12 0 0 1 3 3L7 19l-4 1 1-4Z" />
    </svg>
  )
}

function MenuIcon() {
  return (
    <svg
      viewBox="0 0 24 24"
      width="22"
      height="22"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      aria-hidden="true"
      focusable="false"
    >
      <path d="M4 6h16" />
      <path d="M4 12h16" />
      <path d="M4 18h16" />
    </svg>
  )
}

function PanelIcon() {
  return (
    <svg
      viewBox="0 0 24 24"
      width="20"
      height="20"
      fill="none"
      stroke="currentColor"
      strokeWidth="1.8"
      strokeLinecap="round"
      aria-hidden="true"
      focusable="false"
    >
      <rect x="3" y="4" width="18" height="16" rx="2" />
      <path d="M9.5 4v16" />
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
  const [chats, setChats] = useState<ChatResponse[]>([])
  const [activeChatId, setActiveChatId] = useState<string | null>(null)
  const [isLoadingChats, setIsLoadingChats] = useState(true)
  const [chatsError, setChatsError] = useState<string | null>(null)
  const [isSidebarOpen, setIsSidebarOpen] = useState(
    () => typeof window === 'undefined' || window.innerWidth > 860,
  )

  const chatIdRef = useRef<string | null>(null)
  const loadSeqRef = useRef(0)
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

  const rememberCreatedChat = useCallback((created: ChatResponse) => {
    chatIdRef.current = created.chatId
    setActiveChatId(created.chatId)
    localStorage.setItem(CHAT_ID_STORAGE_KEY, created.chatId)
    setChats((current) =>
      current.some((chat) => chat.chatId === created.chatId)
        ? current
        : [created, ...current],
    )
  }, [])

  const refreshChats = useCallback(async (): Promise<ChatResponse[] | null> => {
    try {
      const list = await listChats()
      setChats(list)
      setChatsError(null)
      return list
    } catch {
      setChatsError('Não foi possível carregar suas conversas anteriores.')
      return null
    }
  }, [])

  const loadChatById = useCallback(
    async (chatId: string): Promise<boolean> => {
      const seq = ++loadSeqRef.current

      chatIdRef.current = chatId
      setActiveChatId(chatId)
      localStorage.setItem(CHAT_ID_STORAGE_KEY, chatId)
      setMessages([])
      setNotice(null)
      setIsLoadingHistory(true)

      try {
        const history = await getChatHistory(chatId)
        if (seq !== loadSeqRef.current) return false

        setMessages(
          history.map((item) => ({
            id: item.id,
            role: item.sender === 'USER' ? 'user' : 'assistant',
            content: item.content,
          })),
        )

        const failedDraft = readFailedMessageDraft()
        if (failedDraft?.chatId === chatId) {
          setInput(failedDraft.text)
        }
        return true
      } catch (error) {
        if (seq !== loadSeqRef.current) return false

        if (error instanceof ApiError && error.status === 404) {
          setChats((current) =>
            current.filter((chat) => chat.chatId !== chatId),
          )
          chatIdRef.current = null
          setActiveChatId(null)
          localStorage.removeItem(CHAT_ID_STORAGE_KEY)
          if (readFailedMessageDraft()?.chatId === chatId) {
            clearFailedMessageDraft()
          }
          return true
        }

        throw error
      } finally {
        if (seq === loadSeqRef.current) setIsLoadingHistory(false)
      }
    },
    [],
  )

  useEffect(() => {
    let cancelled = false

    async function loadInitial() {
      try {
        await refreshChats()
        if (cancelled) return

        const storedChatId = localStorage.getItem(CHAT_ID_STORAGE_KEY)

        if (!storedChatId) {
          const failedDraft = readFailedMessageDraft()
          if (failedDraft?.chatId === null) {
            setInput(failedDraft.text)
          }
          return
        }

        await loadChatById(storedChatId)
      } catch {
        if (!cancelled) {
          setNotice(
            'Não foi possível conectar ao servidor. Verifique se a API está no ar e tente enviar uma mensagem novamente.',
          )
        }
      } finally {
        if (!cancelled) {
          setIsLoadingHistory(false)
          setIsLoadingChats(false)
        }
      }
    }

    void loadInitial()

    return () => {
      cancelled = true
      loadSeqRef.current += 1
      abortControllerRef.current?.abort()
    }
  }, [loadChatById, refreshChats])

  useEffect(() => {
    const textarea = textareaRef.current
    if (!textarea) return
    textarea.style.height = 'auto'
    const minHeight =
      Number.parseFloat(window.getComputedStyle(textarea).minHeight) || 0
    textarea.style.height = `${Math.min(
      Math.max(textarea.scrollHeight, minHeight),
      200,
    )}px`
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

  const adoptCreatedChatId = useCallback(
    (chatId: string) => {
      rememberCreatedChat({
        chatId,
        title: null,
        createdAt: new Date().toISOString(),
      })
    },
    [rememberCreatedChat],
  )

  const streamAssistantReply = useCallback(
    async (userText: string, assistantId: string) => {
      const controller = new AbortController()
      abortControllerRef.current = controller
      const appendChunk = (chunk: MessageStreamChunk) =>
        appendToAssistantMessage(assistantId, chunk)

      const currentChatId = chatIdRef.current
      if (!currentChatId) {
        await sendFirstMessageStream(
          userText,
          appendChunk,
          controller.signal,
          adoptCreatedChatId,
        )
        return
      }

      try {
        await sendMessageStream(
          currentChatId,
          userText,
          appendChunk,
          controller.signal,
        )
      } catch (error) {
        if (!(error instanceof ApiError) || error.status !== 404) {
          throw error
        }

        // O chat sumiu no servidor: a conversa volta a ser uma ainda não criada.
        chatIdRef.current = null
        setActiveChatId(null)
        localStorage.removeItem(CHAT_ID_STORAGE_KEY)
        await sendFirstMessageStream(
          userText,
          appendChunk,
          controller.signal,
          adoptCreatedChatId,
        )
      }
    },
    [adoptCreatedChatId, appendToAssistantMessage],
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
        await streamAssistantReply(text, assistantMessage.id)

        clearFailedMessageDraft()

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
      } catch (error) {
        if (
          error instanceof ApiError &&
          error.status === TITLE_GENERATION_FAILED_STATUS
        ) {
          saveFailedMessageDraft({
            chatId: chatIdRef.current,
            text,
            failedAt: Date.now(),
          })
        }

        markAssistantMessageAsError(
          assistantMessage.id,
          'Não foi possível enviar sua mensagem. Verifique se a API está no ar e tente novamente.',
        )
      } finally {
        setIsStreaming(false)
        abortControllerRef.current = null
        void refreshChats()
        textareaRef.current?.focus()
      }
    },
    [
      isStreaming,
      markAssistantMessageAsError,
      refreshChats,
      streamAssistantReply,
    ],
  )

  const closeSidebarOnMobile = useCallback(() => {
    if (window.innerWidth <= 860) setIsSidebarOpen(false)
  }, [])

  const handleNewChat = useCallback(() => {
    if (isStreaming || isLoadingHistory) return

    closeSidebarOnMobile()

    // Já está numa conversa vazia (criada ou ainda não criada): reaproveita.
    if (messages.length === 0) {
      textareaRef.current?.focus()
      return
    }

    // Nada é persistido ainda: o chat só nasce no backend quando a primeira
    // mensagem for enviada e o título for gerado.
    loadSeqRef.current += 1
    chatIdRef.current = null
    setActiveChatId(null)
    localStorage.removeItem(CHAT_ID_STORAGE_KEY)
    setMessages([])
    setInput('')
    setNotice(null)
    setIsLoadingHistory(false)

    const failedDraft = readFailedMessageDraft()
    if (failedDraft?.chatId === null) {
      setInput(failedDraft.text)
    }

    textareaRef.current?.focus()
  }, [closeSidebarOnMobile, isLoadingHistory, isStreaming, messages.length])

  const handleOpenChat = useCallback(
    async (chatId: string) => {
      closeSidebarOnMobile()

      if (isStreaming || isLoadingHistory) return
      if (chatId === activeChatId && messages.length > 0) {
        textareaRef.current?.focus()
        return
      }

      try {
        await loadChatById(chatId)
      } catch {
        setNotice(
          'Não foi possível carregar essa conversa. Verifique se a API está no ar e tente novamente.',
        )
      }
      textareaRef.current?.focus()
    },
    [
      activeChatId,
      closeSidebarOnMobile,
      isLoadingHistory,
      isStreaming,
      loadChatById,
      messages.length,
    ],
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

  const activeChat = chats.find((chat) => chat.chatId === activeChatId)

  return (
    <div
      className={`chat-shell${isSidebarOpen ? ' chat-shell--sidebar-open' : ' chat-shell--sidebar-closed'}`}
    >
      <aside className="sidebar" aria-label="Conversas">
        <div className="sidebar-top">
          <span className="sidebar-brand">Fut Chatbot</span>
          <button
            type="button"
            className="icon-button"
            onClick={() => setIsSidebarOpen(false)}
            aria-label="Fechar barra lateral"
          >
            <PanelIcon />
          </button>
        </div>

        <button
          type="button"
          className="new-chat-button"
          onClick={handleNewChat}
          disabled={isStreaming || isLoadingHistory}
        >
          <NewChatIcon />
          <span>Novo chat</span>
        </button>

        <div className="chat-list-section">
          <h2 className="chat-list-heading">Recentes</h2>
          <nav className="chat-list" aria-label="Conversas anteriores">
            {isLoadingChats && chats.length === 0 ? (
              <p className="chat-list-status">Carregando conversas…</p>
            ) : chats.length === 0 ? (
              <>
                <p className="chat-list-status">
                  {chatsError ??
                    'Nenhuma conversa ainda. Envie uma mensagem para começar.'}
                </p>
                {chatsError && (
                  <button
                    type="button"
                    className="chat-list-retry"
                    onClick={() => {
                      setIsLoadingChats(true)
                      void refreshChats().finally(() =>
                        setIsLoadingChats(false),
                      )
                    }}
                  >
                    Tentar de novo
                  </button>
                )}
              </>
            ) : (
              <>
                <ul className="chat-list-items">
                  {chats.map((chat) => (
                    <li key={chat.chatId}>
                      <button
                        type="button"
                        className={`chat-list-item${
                          chat.chatId === activeChatId
                            ? ' chat-list-item--active'
                            : ''
                        }`}
                        onClick={() => void handleOpenChat(chat.chatId)}
                        disabled={isStreaming || isLoadingHistory}
                        aria-current={
                          chat.chatId === activeChatId ? 'true' : undefined
                        }
                        aria-label={
                          chatTitle(chat) ? undefined : 'Conversa sem título'
                        }
                        title={chatTitle(chat) || undefined}
                      >
                        <span className="chat-list-item-title">
                          {chatTitle(chat)}
                        </span>
                      </button>
                    </li>
                  ))}
                </ul>
                {chatsError && (
                  <p className="chat-list-status chat-list-status--error">
                    {chatsError}
                  </p>
                )}
              </>
            )}
          </nav>
        </div>
      </aside>

      {isSidebarOpen && (
        <button
          type="button"
          className="sidebar-backdrop"
          aria-label="Fechar barra lateral"
          onClick={() => setIsSidebarOpen(false)}
        />
      )}

      <div className="chat-area">
        <header className="chat-header">
          <button
            type="button"
            className="icon-button"
            onClick={() => setIsSidebarOpen((open) => !open)}
            aria-expanded={isSidebarOpen}
            aria-label={
              isSidebarOpen ? 'Fechar barra lateral' : 'Abrir barra lateral'
            }
          >
            <MenuIcon />
          </button>
          <span className="chat-header-title">
            {activeChat && chatTitle(activeChat)
              ? chatTitle(activeChat)
              : 'Fut Chatbot'}
          </span>
        </header>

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
                rows={1}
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
    </div>
  )
}

export default App
