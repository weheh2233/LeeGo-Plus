'use client';

import { FormEvent, useEffect, useRef, useState } from 'react';
import { Loader2, LockKeyhole, MessageCircle, Send, Sparkles } from 'lucide-react';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardHeader, CardTitle } from '@/components/ui/card';
import { Textarea } from '@/components/ui/textarea';
import {
  getAnalysisSessionHistory,
  getOrCreateAnalysisSession,
  streamAnalysisSession,
} from '@/lib/api';
import { AnalysisSession, AnalysisSessionMessage } from '@/types/api';
import { toast } from 'sonner';

type LocalMessage = AnalysisSessionMessage & { ephemeral?: boolean };

function newClientRequestId() {
  return `web_${Date.now()}_${Math.random().toString(36).slice(2, 10)}`;
}

export function AnalysisFollowUp({ analysisId }: { analysisId: string }) {
  const [session, setSession] = useState<AnalysisSession | null>(null);
  const [messages, setMessages] = useState<LocalMessage[]>([]);
  const [question, setQuestion] = useState('');
  const [open, setOpen] = useState(false);
  const [loading, setLoading] = useState(false);
  const [sending, setSending] = useState(false);
  const [error, setError] = useState<string | null>(null);
  const endRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open || session || loading) return;
    setLoading(true);
    setError(null);
    getOrCreateAnalysisSession(analysisId)
      .then(async (response) => {
        if (!response.data || response.code !== 200) {
          throw new Error(response.message || '当前账号暂不能开启 VIP 追问');
        }
        setSession(response.data);
        const history = await getAnalysisSessionHistory(response.data.sessionId);
        if (history.data && (history.code === 200 || history.code === 0)) {
          setMessages(history.data.list || []);
        }
      })
      .catch((reason: unknown) => {
        const message = reason instanceof Error ? reason.message : 'VIP 追问暂时不可用';
        setError(message);
        toast.error(message);
      })
      .finally(() => setLoading(false));
  }, [analysisId, loading, open, session]);

  useEffect(() => {
    if (open) endRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, [messages, open]);

  const openFollowUp = () => setOpen(true);

  const send = async (event: FormEvent) => {
    event.preventDefault();
    const value = question.trim();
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
      await streamAnalysisSession(session.sessionId, value, clientRequestId, ({ event: eventName, data }) => {
        if (eventName === 'text_delta') {
          const delta = typeof data.content === 'string' ? data.content : '';
          setMessages((current) => current.map((message) =>
            message.messageId === localAssistant.messageId
              ? { ...message, content: message.content + delta }
              : message,
          ));
        } else if (eventName === 'done') {
          const messageId = typeof data.messageId === 'string' ? data.messageId : localAssistant.messageId;
          setMessages((current) => current.map((message) =>
            message.messageId === localAssistant.messageId
              ? { ...message, messageId, status: 'COMPLETED', ephemeral: false }
              : message,
          ));
          setSession((current) => current ? {
            ...current,
            userMessageCount: current.userMessageCount + 1,
            canSend: current.userMessageCount + 1 < 30,
          } : current);
        } else if (eventName === 'error') {
          const message = typeof data.message === 'string' ? data.message : '回复生成失败，请稍后重试';
          setMessages((current) => current.map((item) => item.messageId === localAssistant.messageId
            ? { ...item, content: message, status: 'FAILED' }
            : item));
        }
      });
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

  return (
    <Card className="overflow-hidden border-slate-200 shadow-sm">
      <CardHeader className="border-b border-slate-100 bg-slate-50/70">
        <div className="flex flex-wrap items-center justify-between gap-3">
          <div>
            <CardTitle className="flex items-center gap-2 text-base">
              <MessageCircle className="h-4 w-4 text-[#1677ff]" />
              VIP 继续追问
            </CardTitle>
            <p className="mt-1 text-xs text-slate-500">围绕这次分析，继续核对结论、风险和资料缺口</p>
          </div>
          {!open && <Button size="sm" onClick={openFollowUp}><Sparkles className="h-4 w-4" />打开追问</Button>}
          {open && session && (
            <Badge variant="outline" className="border-blue-200 bg-blue-50 text-blue-700">
              {session.userMessageCount}/30 条
            </Badge>
          )}
        </div>
      </CardHeader>
      {open && (
        <CardContent className="p-0">
          {loading && <div className="flex items-center gap-2 p-6 text-sm text-slate-500"><Loader2 className="h-4 w-4 animate-spin" />正在打开追问会话</div>}
          {error && !loading && (
            <div className="flex items-start gap-3 p-6 text-sm text-slate-600">
              <LockKeyhole className="mt-0.5 h-4 w-4 text-amber-600" />
              <div><p>{error}</p><p className="mt-1 text-xs text-slate-400">已有会话仍可查看历史，新的追问需要有效 VIP 或管理员权限。</p></div>
            </div>
          )}
          {session && !loading && (
            <>
              <div className="max-h-[420px] space-y-4 overflow-y-auto p-4 md:p-6">
                {messages.length === 0 && <p className="py-8 text-center text-sm text-slate-400">从一个具体问题开始，例如“这个风险会影响什么？”</p>}
                {messages.map((message) => (
                  <div key={message.messageId} className={`flex ${message.role === 'USER' ? 'justify-end' : 'justify-start'}`}>
                    <div className={message.role === 'USER'
                      ? 'max-w-[88%] rounded-lg bg-[#1677ff] px-4 py-3 text-sm leading-6 text-white'
                      : 'max-w-[92%] border-l-2 border-[#1677ff] bg-slate-50 px-4 py-3 text-sm leading-6 text-slate-700'}>
                      <p className="whitespace-pre-wrap">{message.content || (message.status === 'GENERATING' ? '正在生成回复…' : '')}</p>
                    </div>
                  </div>
                ))}
                <div ref={endRef} />
              </div>
              <form onSubmit={send} className="border-t border-slate-100 p-4">
                <div className="flex items-end gap-2">
                  <Textarea
                    value={question}
                    onChange={(event) => setQuestion(event.target.value)}
                    placeholder={session.canSend ? '问问这次分析中你最在意的地方…' : '本次分析的追问次数已用完'}
                    maxLength={2000}
                    rows={2}
                    disabled={!session.canSend || sending}
                    className="min-h-16 resize-none border-slate-200 bg-white"
                  />
                  <Button type="submit" size="icon-lg" aria-label="发送追问" disabled={!session.canSend || sending || !question.trim()}>
                    {sending ? <Loader2 className="animate-spin" /> : <Send />}
                  </Button>
                </div>
                <div className="mt-2 flex justify-between text-xs text-slate-400"><span>{session.vipReason}</span><span>{question.length}/2000</span></div>
              </form>
            </>
          )}
        </CardContent>
      )}
    </Card>
  );
}
