'use client';

import { FormEvent, useEffect, useRef, useState } from 'react';
import ReactMarkdown, { type Components } from 'react-markdown';
import remarkGfm from 'remark-gfm';
import {
  ArrowRight,
  Check,
  Loader2,
  LockKeyhole,
  MessageCircle,
  Send,
  Sparkles,
} from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Textarea } from '@/components/ui/textarea';
import {
  AnalysisSessionAction,
  getAnalysisSessionHistory,
  getOrCreateAnalysisSession,
  streamAnalysisSession,
} from '@/lib/api';
import {
  AnalysisSession,
  AnalysisSessionMessage,
  ProductRecommendationPayload,
} from '@/types/api';
import { toast } from 'sonner';
import { RESULT_CODE } from '@/config/api';

type LocalMessage = AnalysisSessionMessage & {
  ephemeral?: boolean;
  recommendation?: ProductRecommendationPayload;
};

function newClientRequestId() {
  return `web_${Date.now()}_${Math.random().toString(36).slice(2, 10)}`;
}

function parseRecommendationPayload(value: unknown): ProductRecommendationPayload | null {
  try {
    const parsed = typeof value === 'string' ? JSON.parse(value) : value;
    if (
      parsed
      && typeof parsed === 'object'
      && Array.isArray((parsed as ProductRecommendationPayload).recommendations)
    ) {
      return parsed as ProductRecommendationPayload;
    }
  } catch {
    // 历史消息可能来自旧版本，无法解析时仍保留普通文本。
  }
  return null;
}

function restoreMessage(message: AnalysisSessionMessage): LocalMessage {
  return {
    ...message,
    recommendation: message.messageType === 'PRODUCT_RECOMMENDATION'
      ? parseRecommendationPayload(message.payloadJson) || undefined
      : undefined,
  };
}

async function loadAllSessionMessages(sessionId: string): Promise<LocalMessage[]> {
  const pages: LocalMessage[][] = [];
  let before: number | undefined;
  let pageCount = 0;

  do {
    const response = await getAnalysisSessionHistory(sessionId, 30, before);
    if (response.code !== RESULT_CODE.SUCCESS || !response.data) {
      throw new Error(response.message || '追问历史读取失败');
    }
    pages.unshift((response.data.list || []).map(restoreMessage));
    before = response.data.hasMore && response.data.nextCursor != null
      ? response.data.nextCursor
      : undefined;
    pageCount += 1;
  } while (before !== undefined && pageCount < 10);

  return pages.flat();
}

function lowestPrice(platforms?: { price?: number | null }[]) {
  const prices = (platforms || [])
    .map((platform) => platform.price)
    .filter((price): price is number => typeof price === 'number' && Number.isFinite(price));
  return prices.length ? Math.min(...prices) : null;
}

const markdownComponents: Components = {
  p: ({ children }) => <p className="mb-2 last:mb-0">{children}</p>,
  ul: ({ children }) => <ul className="mb-2 list-disc space-y-1 pl-5 last:mb-0">{children}</ul>,
  ol: ({ children }) => <ol className="mb-2 list-decimal space-y-1 pl-5 last:mb-0">{children}</ol>,
  li: ({ children }) => <li className="pl-1">{children}</li>,
  strong: ({ children }) => <strong className="font-semibold text-slate-950">{children}</strong>,
  h1: ({ children }) => <h1 className="mb-2 mt-3 text-base font-semibold text-slate-950 first:mt-0">{children}</h1>,
  h2: ({ children }) => <h2 className="mb-2 mt-3 text-sm font-semibold text-slate-950 first:mt-0">{children}</h2>,
  h3: ({ children }) => <h3 className="mb-1.5 mt-2 text-sm font-semibold text-slate-900 first:mt-0">{children}</h3>,
  a: ({ children, href }) => (
    <a
      href={href}
      target="_blank"
      rel="noreferrer"
      className="font-medium text-indigo-600 underline underline-offset-2 hover:text-violet-600"
    >
      {children}
    </a>
  ),
  blockquote: ({ children }) => (
    <blockquote className="my-2 border-l-2 border-indigo-200 pl-3 text-slate-600">
      {children}
    </blockquote>
  ),
  code: ({ children }) => (
    <code className="rounded bg-slate-100 px-1 py-0.5 text-[0.85em] text-slate-800">
      {children}
    </code>
  ),
  pre: ({ children }) => (
    <pre className="my-3 overflow-x-auto rounded-md bg-slate-900 p-3 text-xs leading-5 text-slate-100 [&_code]:bg-transparent [&_code]:p-0 [&_code]:text-slate-100">
      {children}
    </pre>
  ),
  table: ({ children }) => (
    <div className="my-3 overflow-x-auto">
      <table className="w-full border-collapse text-left text-xs">{children}</table>
    </div>
  ),
  th: ({ children }) => <th className="border border-slate-200 bg-slate-50 px-2 py-1 font-semibold text-slate-800">{children}</th>,
  td: ({ children }) => <td className="border border-slate-200 px-2 py-1 text-slate-700">{children}</td>,
};

function MarkdownMessage({ content }: { content: string }) {
  return (
    <div className="markdown-content break-words text-sm leading-7">
      <ReactMarkdown remarkPlugins={[remarkGfm]} components={markdownComponents}>
        {content}
      </ReactMarkdown>
    </div>
  );
}

function RecommendationCards({
  payload,
  sessionId,
  selectingProductId,
  onSelect,
}: {
  payload: ProductRecommendationPayload;
  sessionId: string;
  selectingProductId: number | null;
  onSelect: (sessionId: string, productId: number) => void;
}) {
  return (
    <div className="mt-4 space-y-3">
      <div className="flex items-center justify-between gap-3">
        <div>
          <p className="text-sm font-semibold text-slate-900">待选择的候选商品</p>
          <p className="text-xs text-slate-500">这些商品尚未进行深度分析；选择一个并确认推荐后，才会调用 AI 分析</p>
        </div>
        <Badge variant="outline" className="border-blue-200 bg-blue-50 text-blue-700">
          {payload.recommendations.length} 个候选
        </Badge>
      </div>

      <div className="grid gap-3 md:grid-cols-3">
        {payload.recommendations.map((product) => {
          const price = lowestPrice(product.platforms);
          const selecting = selectingProductId === product.productId;
          return (
            <article
              key={product.productId}
              className="flex min-w-0 flex-col overflow-hidden rounded-lg border border-slate-200 bg-white shadow-sm transition hover:border-blue-300 hover:shadow-md"
            >
              <div className="flex h-32 items-center justify-center bg-slate-50">
                {product.img ? (
                  <img
                    src={product.img}
                    alt={product.name}
                    loading="lazy"
                    className="h-full w-full object-contain"
                  />
                ) : (
                  <Sparkles className="h-8 w-8 text-blue-200" />
                )}
              </div>
              <div className="flex flex-1 flex-col gap-2 p-3">
                <div className="flex items-start justify-between gap-2">
                  <h4 className="line-clamp-2 text-sm font-semibold leading-5 text-slate-900">
                    {product.name}
                  </h4>
                  {product.tag && (
                    <Badge variant="secondary" className="shrink-0 text-[10px]">
                      {product.tag}
                    </Badge>
                  )}
                </div>

                <div className="flex items-baseline gap-1">
                  <span className="text-xs text-slate-500">最低价</span>
                  <span className="text-lg font-bold text-rose-600">
                    {price === null ? '暂无' : `¥${price.toFixed(2)}`}
                  </span>
                </div>

                {product.reason && (
                  <p className="line-clamp-3 text-xs leading-5 text-slate-600">{product.reason}</p>
                )}

                {product.matchReasons && product.matchReasons.length > 0 && (
                  <div className="space-y-1">
                    {product.matchReasons.slice(0, 3).map((reason) => (
                      <div key={reason} className="flex items-start gap-1.5 text-xs text-slate-600">
                        <Check className="mt-0.5 h-3.5 w-3.5 shrink-0 text-emerald-600" />
                        <span className="line-clamp-2">{reason}</span>
                      </div>
                    ))}
                  </div>
                )}

                {product.platforms && product.platforms.length > 0 && (
                  <div className="mt-auto border-t border-slate-100 pt-2">
                    <div className="space-y-1">
                      {product.platforms.slice(0, 2).map((platform) => (
                        <div
                          key={`${platform.platform}-${platform.shopName}`}
                          className="flex items-center justify-between gap-2 text-[11px] text-slate-500"
                        >
                          <span className="truncate">{platform.platform} · {platform.shopName}</span>
                          <span className="shrink-0 text-slate-700">
                            {typeof platform.price === 'number' ? `¥${platform.price.toFixed(2)}` : '暂无'}
                          </span>
                        </div>
                      ))}
                    </div>
                  </div>
                )}

                <Button
                  size="sm"
                  className="mt-2 w-full"
                  disabled={selectingProductId !== null}
                  onClick={() => onSelect(sessionId, product.productId)}
                >
                  {selecting ? <Loader2 className="animate-spin" /> : <ArrowRight />}
                  {selecting ? '正在准备分析' : '选择并推荐'}
                </Button>
              </div>
            </article>
          );
        })}
      </div>

      {(payload.assumptions && payload.assumptions.length > 0)
        || (payload.missingInformation && payload.missingInformation.length > 0) ? (
          <div className="rounded-md border border-amber-100 bg-amber-50/70 p-3 text-xs leading-5 text-amber-900">
            {payload.assumptions && payload.assumptions.length > 0 && (
              <p><span className="font-medium">当前假设：</span>{payload.assumptions.join('；')}</p>
            )}
            {payload.missingInformation && payload.missingInformation.length > 0 && (
              <p className="mt-1"><span className="font-medium">仍缺少：</span>{payload.missingInformation.join('；')}</p>
            )}
          </div>
        ) : null}
    </div>
  );
}

type AnalysisContext = {
  productName?: string;
  score?: number | null;
  summary?: string;
  risks?: string[];
};

export function AnalysisFollowUp({ analysisId, analysisContext }: { analysisId: string; analysisContext?: AnalysisContext }) {
  const [session, setSession] = useState<AnalysisSession | null>(null);
  const [messages, setMessages] = useState<LocalMessage[]>([]);
  const [question, setQuestion] = useState('');
  const [open, setOpen] = useState(false);
  const [loading, setLoading] = useState(false);
  const [sending, setSending] = useState(false);
  const [selectingProductId, setSelectingProductId] = useState<number | null>(null);
  const [error, setError] = useState<string | null>(null);
  const endRef = useRef<HTMLDivElement>(null);
  const sessionLoadingRef = useRef(false);

  useEffect(() => {
    // 每次进入分析页都先取得会话并读取历史；有历史时自动展开聊天区。
    if (session || sessionLoadingRef.current) return;
    sessionLoadingRef.current = true;
    setLoading(true);
    setError(null);
    getOrCreateAnalysisSession(analysisId)
      .then(async (response) => {
        if (!response.data || response.code !== RESULT_CODE.SUCCESS) {
          throw new Error(response.message || '当前账号暂不能开启 VIP 追问');
        }
        setSession(response.data);
        try {
          const restoredMessages = await loadAllSessionMessages(response.data.sessionId);
          setMessages(restoredMessages);
          if (restoredMessages.length > 0) setOpen(true);
        } catch (historyError) {
          // 历史读取失败不应阻断当前会话，用户仍可以继续发送新问题。
          console.warn('读取追问历史失败:', historyError);
          toast.error('历史消息加载失败，当前仍可继续追问');
        }
      })
      .catch((reason: unknown) => {
        const message = reason instanceof Error ? reason.message : 'VIP 追问暂时不可用';
        setError(message);
        if (open) toast.error(message);
      })
      .finally(() => {
        sessionLoadingRef.current = false;
        setLoading(false);
      });
  }, [analysisId, open, session]);

  useEffect(() => {
    if (open) endRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, open]);

  const openFollowUp = () => setOpen(true);

  const selectRecommendedProduct = (sessionId: string, productId: number) => {
    setSelectingProductId(productId);
    // 先进入分析页，让用户看到完整的分析进度；页面会接管耗时的后端分析请求。
    window.location.assign(
      `/analyze?productId=${encodeURIComponent(productId)}&sessionId=${encodeURIComponent(sessionId)}`,
    );
  };

  const sendMessage = async (value: string, action?: AnalysisSessionAction) => {
    if (!value || !session || sending || !session.canSend) return;

    const clientRequestId = newClientRequestId();
    const localUser: LocalMessage = {
      cursor: Date.now(),
      messageId: clientRequestId,
      role: 'USER',
      messageType: 'TEXT',
      content: value,
      status: 'COMPLETED',
      ephemeral: true,
    };
    const localAssistant: LocalMessage = {
      cursor: Date.now() + 1,
      messageId: `${clientRequestId}_assistant`,
      role: 'ASSISTANT',
      messageType: 'TEXT',
      content: '',
      status: 'GENERATING',
      ephemeral: true,
    };
    setMessages((current) => [...current, localUser, localAssistant]);
    setQuestion('');
    setSending(true);
    try {
      await streamAnalysisSession(
        session.sessionId,
        value,
        clientRequestId,
        ({ event: eventName, data }) => {
          if (eventName === 'text_delta') {
            const delta = typeof data.content === 'string' ? data.content : '';
            setMessages((current) => current.map((message) =>
              message.messageId === localAssistant.messageId
                ? { ...message, content: message.content + delta }
                : message,
            ));
          } else if (eventName === 'product_recommendation') {
            const payload = parseRecommendationPayload(data.payload);
            if (!payload) return;
            setMessages((current) => current.map((message) =>
              message.messageId === localAssistant.messageId
                ? { ...message, messageType: 'PRODUCT_RECOMMENDATION', recommendation: payload }
                : message,
            ));
          } else if (eventName === 'done') {
            const messageId = typeof data.messageId === 'string' ? data.messageId : localAssistant.messageId;
            setMessages((current) => current.map((message) =>
              message.messageId === localAssistant.messageId
                ? { ...message, messageId, status: 'COMPLETED', ephemeral: false }
                : message,
            ));
            if (!data.replayed) {
              setSession((current) => current ? {
                ...current,
                userMessageCount: current.userMessageCount + 1,
                canSend: current.userMessageCount + 1 < 30,
              } : current);
            }
          } else if (eventName === 'error') {
            const message = typeof data.message === 'string' ? data.message : '回复生成失败，请稍后重试';
            setMessages((current) => current.map((item) => item.messageId === localAssistant.messageId
              ? { ...item, content: message, status: 'FAILED' }
              : item));
          }
        },
        action,
      );
    } catch (reason: unknown) {
      const message = reason instanceof Error ? reason.message : '追问请求失败，请稍后重试';
      setMessages((current) => current.map((item) => item.messageId === localAssistant.messageId
        ? { ...item, content: message, status: 'FAILED' }
        : item));
      toast.error(message);
    } finally {
      setSending(false);
    }
  };

  const send = async (event: FormEvent) => {
    event.preventDefault();
    await sendMessage(question.trim());
  };

  const startRecommendation = () => {
    void sendMessage('请根据当前分析推荐 3 个更合适的商品', 'START_RECOMMENDATION');
  };

  if (!open) {
    return (
      <button
        type="button"
        onClick={openFollowUp}
        className="group flex w-full max-w-2xl items-center justify-between gap-4 rounded-[18px] border border-indigo-200 bg-white/80 p-3.5 text-left shadow-[0_10px_24px_rgba(79,70,229,0.1)] transition hover:-translate-y-0.5 hover:border-indigo-400 hover:shadow-[0_15px_32px_rgba(79,70,229,0.16)] md:p-4"
      >
        <span className="flex items-center gap-4">
          <span className="flex h-10 w-10 shrink-0 items-center justify-center rounded-xl bg-gradient-to-br from-indigo-600 via-violet-600 to-cyan-500 text-white shadow-lg shadow-indigo-200"><MessageCircle className="h-5 w-5" /></span>
          <span><span className="block text-sm font-semibold text-slate-950 md:text-base">继续追问这份分析</span><span className="mt-0.5 block text-xs text-slate-500">让 AI 解释风险、比较方案，或推荐更合适的商品</span></span>
        </span>
        <span className="flex h-8 w-8 shrink-0 items-center justify-center rounded-full bg-indigo-600 text-white transition group-hover:bg-violet-600"><Sparkles className="h-4 w-4" /></span>
      </button>
    );
  }

  return (
    <div className="w-full overflow-hidden rounded-[24px] border border-indigo-200 bg-white shadow-[0_20px_60px_rgba(79,70,229,0.14)]">
      <div className="bg-gradient-to-r from-indigo-700 via-violet-600 to-cyan-500 px-5 py-5 text-white md:px-7">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div className="flex items-center gap-3"><span className="flex h-10 w-10 items-center justify-center rounded-2xl bg-white/20"><Sparkles className="h-5 w-5" /></span><div><p className="text-base font-semibold">理购 AI 追问</p><p className="mt-0.5 text-xs text-indigo-100">基于当前分析继续对话</p></div></div>
          <div className="flex items-center gap-2">{session && <Badge className="border-white/25 bg-white/15 text-white">{session.userMessageCount}/30 条</Badge>}{session && <Button size="sm" variant="secondary" disabled={!session.canSend || sending} onClick={startRecommendation} className="bg-white text-indigo-700 hover:bg-indigo-50"><Sparkles />开始推荐</Button>}</div>
        </div>
        {analysisContext && <div className="mt-5 grid gap-3 rounded-2xl border border-white/15 bg-white/10 p-4 text-sm md:grid-cols-[1fr_auto]"><div><p className="font-medium text-white">{analysisContext.productName || '当前商品'}</p><p className="mt-1 line-clamp-2 text-xs leading-5 text-indigo-100">{analysisContext.summary || '你可以继续追问这次分析的依据和风险。'}</p>{analysisContext.risks?.length ? <p className="mt-2 line-clamp-1 text-xs text-rose-100">风险提醒：{analysisContext.risks.join('；')}</p> : null}</div>{analysisContext.score != null && <div className="rounded-xl bg-white/15 px-4 py-2 text-center"><p className="text-[10px] uppercase tracking-wider text-indigo-100">理购值</p><p className="font-mono text-2xl font-bold">{analysisContext.score.toFixed(0)}</p></div>}</div>}
      </div>
      {loading && <div className="flex items-center gap-2 px-6 py-12 text-sm text-slate-500"><Loader2 className="h-4 w-4 animate-spin text-indigo-600" />正在连接 AI 追问</div>}
      {error && !loading && <div className="flex items-start gap-3 p-6 text-sm text-slate-600"><LockKeyhole className="mt-0.5 h-4 w-4 text-amber-600" /><div><p>{error}</p><p className="mt-1 text-xs text-slate-400">新的追问需要有效 VIP 或管理员权限。</p></div></div>}
      {session && !loading && <>
        <div className="max-h-[600px] min-h-[260px] space-y-5 overflow-y-auto bg-[#fbfbfe] px-4 py-6 md:px-8">
          {messages.length === 0 && <div className="mx-auto max-w-lg py-10 text-center"><div className="mx-auto flex h-14 w-14 items-center justify-center rounded-2xl bg-indigo-100 text-indigo-600"><MessageCircle className="h-7 w-7" /></div><p className="mt-4 text-sm font-medium text-slate-800">从一个具体问题开始</p><p className="mt-1 text-xs leading-5 text-slate-500">试试问：“这个价格现在值得买吗？”</p></div>}
          {messages.map((message) => {
            const isUser = message.role === 'USER';
            const hasRecommendation = Boolean(message.recommendation);

            return (
              <div
                key={message.messageId}
                className={`flex items-end gap-3 ${isUser ? 'justify-end' : 'justify-start'}`}
              >
                <div className={`flex h-8 w-8 shrink-0 items-center justify-center rounded-xl ${isUser ? 'order-2 bg-indigo-600 text-white' : 'bg-gradient-to-br from-violet-600 to-cyan-500 text-white'}`}>
                  {isUser ? <span className="text-xs font-semibold">我</span> : <Sparkles className="h-4 w-4" />}
                </div>
                <div className={`${hasRecommendation ? 'max-w-[96%] md:max-w-full' : 'max-w-[85%]'} rounded-2xl px-4 py-3 text-sm leading-7 shadow-sm ${isUser ? 'order-1 rounded-br-md bg-indigo-600 text-white' : 'rounded-bl-md border border-slate-200 bg-white text-slate-700'}`}>
                  {message.content && (
                    isUser
                      ? <p className="whitespace-pre-wrap">{message.content}</p>
                      : <MarkdownMessage content={message.content} />
                  )}
                  {!message.content && message.status === 'GENERATING' && <p className="text-slate-400">正在生成回复…</p>}
                  {message.recommendation && (
                    <RecommendationCards
                      payload={message.recommendation}
                      sessionId={session.sessionId}
                      selectingProductId={selectingProductId}
                      onSelect={selectRecommendedProduct}
                    />
                  )}
                </div>
              </div>
            );
          })}
          <div ref={endRef} />
        </div>
        <form onSubmit={send} className="border-t border-slate-100 bg-white p-4 md:p-5"><div className="rounded-2xl border border-slate-200 bg-slate-50 p-2 shadow-inner focus-within:border-indigo-400 focus-within:ring-4 focus-within:ring-indigo-100"><Textarea value={question} onChange={(event) => setQuestion(event.target.value)} placeholder={session.canSend ? '输入你想继续了解的问题…' : '本次分析的追问次数已用完'} maxLength={2000} rows={2} disabled={!session.canSend || sending} className="min-h-16 resize-none border-0 bg-transparent p-2 shadow-none focus-visible:ring-0" /><div className="flex items-center justify-between px-2 pb-1"><span className="text-xs text-slate-400">{session.vipReason}</span><div className="flex items-center gap-3"><span className="text-xs text-slate-400">{question.length}/2000</span><Button type="submit" size="icon" aria-label="发送追问" disabled={!session.canSend || sending || !question.trim()} className="h-9 w-9 rounded-xl bg-indigo-600 hover:bg-violet-600">{sending ? <Loader2 className="animate-spin" /> : <Send />}</Button></div></div></div><p className="mt-2 text-center text-[11px] text-slate-400">AI 生成内容仅供决策参考，请结合商品详情页核实</p></form>
      </>}
    </div>
  );
}
