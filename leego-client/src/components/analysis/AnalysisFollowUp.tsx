// Lucian UX/UI Prompt #215 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#215
// Lucian UX/UI Prompt #452 · MIT License (c) 2026 Seokwoooo · https://lucianlabs.dev/uxui-prompt/#452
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
  Scale,
  Sparkles,
  X,
} from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Textarea } from '@/components/ui/textarea';
import './AnalysisFollowUpLucian.css';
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

function recommendationPrice(product: ProductRecommendationPayload['recommendations'][number]) {
  return lowestPrice(product.platforms);
}

function comparePriceLabel(value: number | null) {
  return value === null ? '暂无报价' : `¥${value.toFixed(2)}`;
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
  messageId,
  selectingProductId,
  selectedProductIds,
  compareOpen,
  onSelect,
  onToggleCompare,
  onToggleCompareOpen,
}: {
  payload: ProductRecommendationPayload;
  sessionId: string;
  messageId: string;
  selectingProductId: number | null;
  selectedProductIds: number[];
  compareOpen: boolean;
  onSelect: (sessionId: string, productId: number) => void;
  onToggleCompare: (messageId: string, productId: number) => void;
  onToggleCompareOpen: (messageId: string) => void;
}) {
  const selectedProducts = payload.recommendations.filter((product) =>
    selectedProductIds.includes(product.productId),
  );
  const selectedPrices = selectedProducts.map(recommendationPrice);
  const pricedSelected = selectedPrices.filter((value): value is number => value !== null);
  const bestPrice = pricedSelected.length ? Math.min(...pricedSelected) : null;

  return (
    <div className="lx293 mt-4 space-y-3">
      <div className="flex items-center justify-between gap-3">
        <div>
          <p className="text-sm font-semibold text-slate-900">待选择的候选商品</p>
          <p className="text-xs text-slate-500">可多选 2-3 个候选先做并排比较，也可以直接深入分析其中一个</p>
        </div>
        <Badge variant="outline" className="border-blue-200 bg-blue-50 text-blue-700">
          {payload.recommendations.length} 个候选
        </Badge>
      </div>

      <div className="lx293-products">
        {payload.recommendations.map((product) => {
          const price = lowestPrice(product.platforms);
          const selecting = selectingProductId === product.productId;
          const selected = selectedProductIds.includes(product.productId);
          return (
            <article
              key={product.productId}
              className={`lx293-product ${selected ? 'is-selected' : ''}`}
            >
              <div className="lx293-product-image">
                {product.img ? (
                  <img
                    src={product.img}
                    alt={product.name}
                    loading="lazy"
                    className="h-full w-full object-contain"
                  />
                ) : (
                  <Sparkles className="h-8 w-8" aria-hidden="true" />
                )}
              </div>
              <div className="lx293-product-info">
                <div className="lx293-product-heading">
                  <h4>{product.name}</h4>
                  {product.tag && (
                    <Badge variant="secondary" className="lx293-product-tag">{product.tag}</Badge>
                  )}
                </div>

                <button
                  type="button"
                  aria-label={`${selected ? '移出比较' : '加入比较'}：${product.name}`}
                  aria-pressed={selected}
                  onClick={() => onToggleCompare(messageId, product.productId)}
                  className="lx293-check"
                >
                  <span aria-hidden="true">{selected && <Check className="h-3 w-3" />}</span>
                  {selected ? '已选中' : '加入比较'}
                </button>

                <div className="lx293-product-price">
                  <span>最低价</span>
                  <strong>{price === null ? '暂无报价' : `¥${price.toFixed(2)}`}</strong>
                </div>

                <p className="lx293-product-reason">
                  {product.matchReasons?.[0] || product.reason || product.matchedConditions?.[0] || '可继续深入分析商品表现与购买风险'}
                </p>

                {product.platforms && product.platforms.length > 0 && (
                  <p className="lx293-product-platform">
                    {product.platforms.slice(0, 2).map((platform) => platform.platform).filter(Boolean).join('、')}
                  </p>
                )}

                <Button
                  size="sm"
                  variant="secondary"
                  className="lx293-analyze"
                  disabled={selectingProductId !== null}
                  onClick={() => onSelect(sessionId, product.productId)}
                >
                  {selecting ? <Loader2 className="h-4 w-4 animate-spin" /> : <ArrowRight className="h-4 w-4" />}
                  {selecting ? '正在准备分析' : '深入分析'}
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

      <div className={`lx293-tray ${selectedProducts.length > 0 ? 'is-visible' : ''}`} aria-live="polite">
        <div className="lx293-slots" aria-label={`已选择 ${selectedProducts.length} 个候选`}>
          {[0, 1, 2].map((slot) => {
            const product = selectedProducts[slot];
            return (
              <span key={slot} className={`lx293-slot ${product ? 'is-on' : ''}`}>
                {product?.img ? <img src={product.img} alt="" /> : product ? <span className="lx293-slot-fallback" /> : null}
              </span>
            );
          })}
        </div>
        <div className="lx293-summary">
          <strong>{selectedProducts.length ? `${selectedProducts.length} 个候选已加入比较` : '选择候选商品'}</strong>
          <span>{selectedProducts.length < 2 ? '再选 1 个即可比较' : '比较价格、匹配理由和可用平台'}</span>
        </div>
        <button
          type="button"
          className="lx293-go"
          disabled={selectedProducts.length < 2}
          onClick={() => onToggleCompareOpen(messageId)}
        >
          <Scale className="mr-1 inline h-3.5 w-3.5" />
          {compareOpen ? '收起比较' : '比较所选'}
        </button>
      </div>

      {compareOpen && selectedProducts.length >= 2 && (
        <div className="lx293-compare">
          <div className="lx293-compare-head">
            <div>
              <p className="lx293-compare-title">候选对比</p>
              <p className="text-[10px] text-slate-500">基于当前候选卡片里的价格和匹配信息</p>
            </div>
            <button
              type="button"
              className="lx293-compare-close"
              aria-label="收起候选对比"
              onClick={() => onToggleCompareOpen(messageId)}
            >
              <X className="h-3.5 w-3.5" />
            </button>
          </div>
          <div className="lx293-table-wrap">
            <table className="lx293-table">
              <thead>
                <tr>
                  <th scope="col">比较项</th>
                  {selectedProducts.map((product) => <th key={product.productId} scope="col">{product.name}</th>)}
                </tr>
              </thead>
              <tbody>
                <tr>
                  <td>最低价</td>
                  {selectedProducts.map((product) => {
                    const currentPrice = recommendationPrice(product);
                    return (
                      <td key={product.productId} className={currentPrice !== null && currentPrice === bestPrice ? 'lx293-best' : ''}>
                        {comparePriceLabel(currentPrice)}
                      </td>
                    );
                  })}
                </tr>
                <tr>
                  <td>匹配理由</td>
                  {selectedProducts.map((product) => (
                    <td key={product.productId}>
                      {(product.matchReasons || product.matchedConditions || []).slice(0, 2).join('；') || product.reason || '暂无补充说明'}
                    </td>
                  ))}
                </tr>
                <tr>
                  <td>可用平台</td>
                  {selectedProducts.map((product) => (
                    <td key={product.productId}>
                      {(product.platforms || []).slice(0, 3).map((platform) => platform.platform).filter(Boolean).join('、') || '暂无平台信息'}
                    </td>
                  ))}
                </tr>
              </tbody>
            </table>
          </div>
        </div>
      )}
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
  const [selectedRecommendationIds, setSelectedRecommendationIds] = useState<Record<string, number[]>>({});
  const [compareMessageId, setCompareMessageId] = useState<string | null>(null);
  const [error, setError] = useState<string | null>(null);
  const launcherRef = useRef<HTMLButtonElement>(null);
  const endRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLTextAreaElement>(null);
  const sessionLoadingRef = useRef(false);

  useEffect(() => {
    // 会话和历史在后台预载，聊天窗保持收起，避免遮挡分析结果。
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
        } catch (historyError) {
          // 历史读取失败不应阻断当前会话，用户仍可以继续发送新问题。
          console.warn('读取追问历史失败:', historyError);
          toast.error('历史消息加载失败，当前仍可继续追问');
        }
      })
      .catch((reason: unknown) => {
        const message = reason instanceof Error ? reason.message : 'VIP 追问暂时不可用';
        setError(message);
      })
      .finally(() => {
        sessionLoadingRef.current = false;
        setLoading(false);
      });
  }, [analysisId, open, session]);

  useEffect(() => {
    if (open) endRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, open]);

  useEffect(() => {
    if (open) inputRef.current?.focus({ preventScroll: true });
  }, [open]);

  useEffect(() => {
    if (!open) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') {
        setOpen(false);
        launcherRef.current?.focus({ preventScroll: true });
      }
    };
    window.addEventListener('keydown', onKeyDown);
    return () => window.removeEventListener('keydown', onKeyDown);
  }, [open]);

  const selectRecommendedProduct = (sessionId: string, productId: number) => {
    setSelectingProductId(productId);
    // 先进入分析页，让用户看到完整的分析进度；页面会接管耗时的后端分析请求。
    window.location.assign(
      `/analyze?productId=${encodeURIComponent(productId)}&sessionId=${encodeURIComponent(sessionId)}`,
    );
  };

  const toggleRecommendation = (messageId: string, productId: number) => {
    setSelectedRecommendationIds((current) => {
      const selected = current[messageId] || [];
      if (selected.includes(productId)) {
        return { ...current, [messageId]: selected.filter((id) => id !== productId) };
      }
      if (selected.length >= 3) {
        toast.warning('最多比较 3 个候选商品');
        return current;
      }
      return { ...current, [messageId]: [...selected, productId] };
    });
  };

  const toggleCompare = (messageId: string) => {
    setCompareMessageId((current) => current === messageId ? null : messageId);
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

  const handleQuestionKeyDown = (event: React.KeyboardEvent<HTMLTextAreaElement>) => {
    if (event.key === 'Enter' && !event.shiftKey && !event.nativeEvent.isComposing) {
      event.preventDefault();
      void sendMessage(question.trim());
    }
  };

  const followUpSuggestions = [
    '这个价格现在值得买吗？',
    '这份分析里最大的风险是什么？',
    '推荐 3 个更合适的商品',
  ];

  const startRecommendation = () => {
    void sendMessage('请根据当前分析推荐 3 个更合适的商品', 'START_RECOMMENDATION');
  };

  return (
    <div className={`ux u215 u452 ${open ? 'is-open' : ''} ${sending ? 'is-gen' : ''}`}>
      <div className="u215-wg" role="dialog" aria-label="理购 AI 追问" aria-hidden={!open} inert={!open}>
      <div className="u215-wh">
        <div className="u215-top">
          <span className="u215-fs" aria-hidden="true"><Sparkles /></span>
          <div className="u215-title"><b>理购 AI 追问</b><small>{loading ? '正在连接分析会话' : '围绕这件商品继续聊'}</small></div>
          <div className="u215-head-actions">
            {session && <Badge className="u215-count">{session.userMessageCount}/30</Badge>}
            {session && <Button size="sm" variant="secondary" disabled={!session.canSend || sending} onClick={startRecommendation} className="u215-recommend"><Sparkles />推荐商品</Button>}
          </div>
        </div>
        {analysisContext?.productName && <p className="u215-context" title={analysisContext.productName}>{analysisContext.productName}{analysisContext.score != null ? ` · 理购值 ${analysisContext.score.toFixed(0)}` : ''}</p>}
      </div>
      {loading && <div className="flex items-center gap-2 px-6 py-12 text-sm text-slate-500"><Loader2 className="h-4 w-4 animate-spin text-indigo-600" />正在连接 AI 追问</div>}
      {error && !loading && <div className="flex items-start gap-3 p-6 text-sm text-slate-600"><LockKeyhole className="mt-0.5 h-4 w-4 text-amber-600" /><div><p>{error}</p><p className="mt-1 text-xs text-slate-400">新的追问需要有效 VIP 或管理员权限。</p></div></div>}
      {session && !loading && <>
        <div className="u215-ms">
          {messages.length === 0 && <div className="mx-auto max-w-lg py-10 text-center"><div className="mx-auto flex h-14 w-14 items-center justify-center rounded-2xl bg-indigo-100 text-indigo-600"><MessageCircle className="h-7 w-7" /></div><p className="mt-4 text-sm font-medium text-slate-800">从一个具体问题开始</p><p className="mt-1 text-xs leading-5 text-slate-500">你可以直接输入，也可以先点一个常见问题</p><div className="mt-4 flex flex-wrap justify-center gap-2">{followUpSuggestions.map((suggestion) => <button key={suggestion} type="button" disabled={!session.canSend || sending} onClick={() => void sendMessage(suggestion)} className="rounded-full border border-indigo-100 bg-white px-3 py-2 text-xs font-medium text-indigo-700 shadow-sm transition hover:border-indigo-300 hover:bg-indigo-50 disabled:cursor-not-allowed disabled:opacity-50">{suggestion}</button>)}</div></div>}
          {messages.map((message) => {
            const isUser = message.role === 'USER';
            const hasRecommendation = Boolean(message.recommendation);

            return (
              <div
                key={message.messageId}
                className={`u215-row ${isUser ? 'is-user' : ''}`}
              >
                {!isUser && <span className="u215-avatar"><Sparkles /></span>}
                <div className={`u215-b ${isUser ? 'me' : 'bt'} ${hasRecommendation ? 'has-recommendation' : ''}`}>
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
                      messageId={message.messageId}
                      selectingProductId={selectingProductId}
                      selectedProductIds={selectedRecommendationIds[message.messageId] || []}
                      compareOpen={compareMessageId === message.messageId}
                      onSelect={selectRecommendedProduct}
                      onToggleCompare={toggleRecommendation}
                      onToggleCompareOpen={toggleCompare}
                    />
                  )}
                </div>
              </div>
            );
          })}
          <div ref={endRef} />
        </div>
        <form onSubmit={send} className="u215-ip">
          <div className="u452-box">
            <i className="u452-glow" aria-hidden="true" />
            <Textarea
              ref={inputRef}
              value={question}
              onChange={(event) => {
                setQuestion(event.target.value);
                event.currentTarget.style.height = '24px';
                event.currentTarget.style.height = `${Math.min(Math.max(event.currentTarget.scrollHeight, 24), 96)}px`;
              }}
              onKeyDown={handleQuestionKeyDown}
              placeholder={session.canSend ? '继续问这份分析…' : '本次追问次数已用完'}
              maxLength={2000}
              rows={1}
              disabled={!session.canSend || sending}
              className="u452-ta"
              aria-label="追问内容"
            />
            <div className="u452-bar">
              <span className="u452-hint">{session.vipReason} · {question.length}/2000</span>
              <Button type="submit" size="icon" aria-label="发送追问" disabled={!session.canSend || sending || !question.trim()} className="u452-send">
                {sending ? <Loader2 className="h-4 w-4 animate-spin" /> : <Send className="h-4 w-4" />}
              </Button>
            </div>
          </div>
          <p className="u215-disclaimer">AI 建议仅供参考，请结合商品详情核实</p>
        </form>
      </>}
      </div>
      <button
        ref={launcherRef}
        type="button"
        className="u215-ln"
        aria-label={open ? '关闭理购 AI 追问' : '打开理购 AI 追问'}
        aria-expanded={open}
        onClick={() => setOpen((current) => !current)}
      >
        {!open && messages.length > 0 && <span className="u215-unread" aria-label={`${messages.length} 条历史消息`}>{messages.length > 99 ? '99+' : messages.length}</span>}
        <MessageCircle className="u215-chat-icon" />
        <X className="u215-close-icon" />
      </button>
    </div>
  );
}
