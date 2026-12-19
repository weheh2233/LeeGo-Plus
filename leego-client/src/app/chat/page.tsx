'use client';

import React, { useState, useRef, useEffect, useCallback } from 'react';
import { Button } from '@/components/ui/button';
import { Input } from '@/components/ui/input';
import { Send, Trash2, MessageCircle, Sparkles, Loader2, Plus, ChevronLeft, ChevronRight, Clock, Home } from 'lucide-react';
import { cn } from '@/lib/utils';
import { toast } from 'sonner';
import Link from 'next/link';
import ReactMarkdown from 'react-markdown';
import remarkGfm from 'remark-gfm';
import { TOKEN_KEY } from '@/config/api';
import { useRouter } from 'next/navigation';
import { useAuth } from '@/contexts/AuthContext';

interface Message {
  id: string;
  role: 'user' | 'assistant';
  content: string;
  timestamp: Date;
}

interface Conversation {
  id: string;
  title: string;
  messages: Message[];
  createdAt: Date;
  updatedAt: Date;
}

export default function ChatPage() {
  const [conversations, setConversations] = useState<Conversation[]>([]);
  const [activeConversationId, setActiveConversationId] = useState<string | null>(null);
  const [inputValue, setInputValue] = useState('');
  const [isLoading, setIsLoading] = useState(false);
  const [isSidebarOpen, setIsSidebarOpen] = useState(true);
  const [isStreaming, setIsStreaming] = useState(false);
  const messagesEndRef = useRef<HTMLDivElement>(null);
  const textareaRef = useRef<HTMLTextAreaElement>(null);
  const router = useRouter();
  const { user, isLoading: authLoading } = useAuth();

  // 聊天会直接消耗模型额度，未登录不进入页面
  useEffect(() => {
    if (!authLoading && !user) {
      toast.error('请先登录后使用AI助手');
      router.push('/login?redirect=/chat');
    }
  }, [authLoading, user, router]);

  // 获取当前会话
  const activeConversation = conversations.find(c => c.id === activeConversationId);

  // 自动滚动到底部
  const scrollToBottom = useCallback(() => {
    messagesEndRef.current?.scrollIntoView({ behavior: 'smooth' });
  }, []);

  useEffect(() => {
    scrollToBottom();
  }, [activeConversation?.messages, isStreaming, scrollToBottom]);

  // 自动调整输入框高度
  useEffect(() => {
    if (textareaRef.current) {
      textareaRef.current.style.height = 'auto';
      textareaRef.current.style.height = Math.min(textareaRef.current.scrollHeight, 120) + 'px';
    }
  }, [inputValue]);

  // 创建新会话
  const createNewConversation = () => {
    const newConversation: Conversation = {
      id: Date.now().toString(),
      title: '新的对话',
      messages: [],
      createdAt: new Date(),
      updatedAt: new Date(),
    };
    setConversations(prev => [newConversation, ...prev]);
    setActiveConversationId(newConversation.id);
  };

  // 删除会话
  const deleteConversation = (id: string, e: React.MouseEvent) => {
    e.stopPropagation();
    setConversations(prev => prev.filter(c => c.id !== id));
    if (activeConversationId === id) {
      setActiveConversationId(conversations.length > 1 ? conversations[0].id : null);
    }
    toast.success('对话已删除');
  };

  // 发送消息
  const sendMessage = async () => {
    if (!inputValue.trim() || isLoading) return;

    const userMessage: Message = {
      id: Date.now().toString(),
      role: 'user',
      content: inputValue.trim(),
      timestamp: new Date(),
    };

    // 确保有活跃会话
    let currentConvId = activeConversationId;
    if (!currentConvId) {
      const newConv: Conversation = {
        id: Date.now().toString(),
        title: inputValue.trim().slice(0, 20) + (inputValue.length > 20 ? '...' : ''),
        messages: [],
        createdAt: new Date(),
        updatedAt: new Date(),
      };
      setConversations(prev => [newConv, ...prev]);
      currentConvId = newConv.id;
      setActiveConversationId(currentConvId);
    }

    // 添加用户消息
    setConversations(prev => prev.map(conv => {
      if (conv.id === currentConvId) {
        return {
          ...conv,
          messages: [...conv.messages, userMessage],
          updatedAt: new Date(),
        };
      }
      return conv;
    }));

    setInputValue('');
    setIsLoading(true);
    setIsStreaming(true);

    // 添加空的AI消息用于流式更新
    const aiMessageId = (Date.now() + 1).toString();
    setConversations(prev => prev.map(conv => {
      if (conv.id === currentConvId) {
        return {
          ...conv,
          messages: [...conv.messages, {
            id: aiMessageId,
            role: 'assistant' as const,
            content: '',
            timestamp: new Date(),
          }],
        };
      }
      return conv;
    }));

    try {
      // 调用后端API获取流式响应
      const chatToken = typeof window === 'undefined' ? null : localStorage.getItem(TOKEN_KEY);
      const response = await fetch('/api/chat', {
        method: 'POST',
        headers: {
          'Content-Type': 'application/json',
          ...(chatToken ? { Authorization: `Bearer ${chatToken}` } : {}),
        },
        body: JSON.stringify({
          messages: conversations.find(c => c.id === currentConvId)?.messages.concat(userMessage).map(m => ({
            role: m.role,
            content: m.content,
          })) || [userMessage],
        }),
      });

      if (!response.ok) {
        const errorBody = await response.text().catch(() => '');
        let message = '请求失败';
        try {
          const parsed = JSON.parse(errorBody) as { message?: string };
          if (parsed?.message) message = parsed.message;
        } catch {
          // 非 JSON 错误体，保留默认文案
        }
        throw new Error(message);
      }

      const reader = response.body?.getReader();
      const decoder = new TextDecoder();

      if (reader) {
        let fullContent = '';
        let buffer = '';
        
        while (true) {
          const { done, value } = await reader.read();
          if (done) break;

          // 解码数据块
          const chunk = decoder.decode(value, { stream: true });
          buffer += chunk;
          
          // 按行分割处理SSE格式
          const lines = buffer.split('\n');
          // 保留最后一个可能不完整的行
          buffer = lines.pop() || '';
          
          for (const line of lines) {
            const trimmedLine = line.trim();
            // 处理SSE格式的 data: 前缀
            if (trimmedLine.startsWith('data:')) {
              // 只去掉 'data:' 前缀，保留原始内容（包括换行符）
              const data = trimmedLine.substring(5);
              if (data !== '') {
                fullContent += data;
                
                // 实时更新消息内容
                setConversations(prev => prev.map(conv => {
                  if (conv.id === currentConvId) {
                    return {
                      ...conv,
                      messages: conv.messages.map(msg => {
                        if (msg.id === aiMessageId) {
                          return { ...msg, content: fullContent };
                        }
                        return msg;
                      }),
                    };
                  }
                  return conv;
                }));
              }
            }
          }
        }
        
        // 处理缓冲区中剩余的数据
        if (buffer.trim()) {
          const trimmedLine = buffer.trim();
          if (trimmedLine.startsWith('data:')) {
            const data = trimmedLine.substring(5).trim();
            if (data) {
              fullContent += data;
              setConversations(prev => prev.map(conv => {
                if (conv.id === currentConvId) {
                  return {
                    ...conv,
                    messages: conv.messages.map(msg => {
                      if (msg.id === aiMessageId) {
                        return { ...msg, content: fullContent };
                      }
                      return msg;
                    }),
                  };
                }
                return conv;
              }));
            }
          }
        }
      }

      // 更新会话标题（如果还没更新）
      setConversations(prev => prev.map(conv => {
        if (conv.id === currentConvId && conv.title === '新的对话') {
          const firstUserMsg = conv.messages.find(m => m.role === 'user');
          return {
            ...conv,
            title: firstUserMsg ? firstUserMsg.content.slice(0, 20) + (firstUserMsg.content.length > 20 ? '...' : '') : conv.title,
          };
        }
        return conv;
      }));

    } catch (error) {
      console.error('Chat error:', error);
      toast.error(error instanceof Error && error.message ? error.message : '发送消息失败，请重试');

      // 移除失败的AI消息
      setConversations(prev => prev.map(conv => {
        if (conv.id === currentConvId) {
          return {
            ...conv,
            messages: conv.messages.filter(m => m.id !== aiMessageId),
          };
        }
        return conv;
      }));
    } finally {
      setIsLoading(false);
      setIsStreaming(false);
    }
  };

  // 快捷问题
  const quickQuestions = [
    '帮我推荐一款性价比高的手机',
    'iPhone 15 和华为Mate 60怎么选？',
    '最近有什么值得买的数码产品？',
    '如何避免买到假货？',
  ];

  return (
    <div className="flex h-[calc(100vh-64px)] bg-slate-50">
      {/* 侧边栏 */}
      <aside
        className={cn(
          'flex flex-col bg-white border-r border-slate-200 transition-all duration-300',
          isSidebarOpen ? 'w-72' : 'w-0'
        )}
      >
        <div className={cn('flex flex-col h-full', !isSidebarOpen && 'hidden')}>
          {/* 新建对话按钮 */}
          <div className="p-4 border-b border-slate-100 flex justify-between items-center">
            <Button
              onClick={createNewConversation}
              className="w-[calc(100%-40px)] justify-start gap-2 bg-[#1677ff] hover:bg-[#0958d9]"
            >
              <Plus className="w-4 h-4" />
              新建对话
            </Button>
            <Link
              href="/"
              className="p-2 rounded-lg hover:bg-slate-100 transition-colors"
              title="返回首页"
            >
              <Home className="w-5 h-5 text-slate-600" />
            </Link>
          </div>

          {/* 会话列表 */}
          <div className="flex-1 overflow-y-auto p-2">
            {conversations.length === 0 ? (
              <div className="text-center text-slate-400 py-8">
                <MessageCircle className="w-12 h-12 mx-auto mb-2 opacity-50" />
                <p className="text-sm">暂无对话记录</p>
              </div>
            ) : (
              <div className="space-y-1">
                {conversations.map(conv => (
                  <button
                    key={conv.id}
                    onClick={() => setActiveConversationId(conv.id)}
                    className={cn(
                      'w-full flex items-center gap-2 px-3 py-2.5 rounded-lg text-left transition-colors group',
                      activeConversationId === conv.id
                        ? 'bg-[#1677ff]/10 text-[#1677ff]'
                        : 'hover:bg-slate-100 text-slate-700'
                    )}
                  >
                    <MessageCircle className="w-4 h-4 flex-shrink-0" />
                    <span className="flex-1 truncate text-sm">{conv.title}</span>
                    <div
                      onClick={(e) => deleteConversation(conv.id, e)}
                      className="opacity-0 group-hover:opacity-100 p-1 hover:bg-slate-200 rounded transition-opacity cursor-pointer"
                    >
                      <Trash2 className="w-3.5 h-3.5" />
                    </div>
                  </button>
                ))}
              </div>
            )}
          </div>

          {/* 底部信息 */}
          <div className="p-4 border-t border-slate-100 text-xs text-slate-400 text-center">
            <Clock className="w-3 h-3 inline mr-1" />
            灵感点亮购物决策
          </div>
        </div>
      </aside>

      {/* 切换按钮 */}
      <button
        onClick={() => setIsSidebarOpen(!isSidebarOpen)}
        className="absolute left-0 top-1/2 -translate-y-1/2 z-10 bg-white border border-slate-200 rounded-r-lg p-1.5 shadow-md hover:bg-slate-50 transition-colors"
        style={{ left: isSidebarOpen ? '288px' : '0' }}
      >
        {isSidebarOpen ? (
          <ChevronLeft className="w-4 h-4 text-slate-600" />
        ) : (
          <ChevronRight className="w-4 h-4 text-slate-600" />
        )}
      </button>

      {/* 主对话区域 */}
      <main className="flex-1 flex flex-col max-w-4xl mx-auto w-full relative">
        {/* 返回首页按钮 */}
        <div className="absolute top-4 right-4 z-10">
          <Link
            href="/"
            className="flex items-center gap-1 px-3 py-2 bg-white border border-slate-200 rounded-lg hover:bg-slate-50 transition-colors shadow-sm"
          >
            <Home className="w-4 h-4" />
            <span className="text-sm">首页</span>
          </Link>
        </div>
        {activeConversation && activeConversation.messages.length > 0 ? (
          <>
            {/* 消息列表 */}
            <div className="flex-1 overflow-y-auto p-6 space-y-6">
              {activeConversation.messages.map(message => (
                <div
                  key={message.id}
                  className={cn(
                    'flex gap-4',
                    message.role === 'user' && 'flex-row-reverse'
                  )}
                >
                  {/* 头像 */}
                  <div
                    className={cn(
                      'w-10 h-10 rounded-full flex items-center justify-center flex-shrink-0',
                      message.role === 'user'
                        ? 'bg-[#1677ff]'
                        : 'bg-gradient-to-br from-[#1677ff] to-[#0958d9]'
                    )}
                  >
                    {message.role === 'user' ? (
                      <span className="text-white text-sm font-medium">我</span>
                    ) : (
                      <Sparkles className="w-5 h-5 text-white" />
                    )}
                  </div>

                  {/* 消息内容 */}
                  <div
                    className={cn(
                      'flex-1 max-w-[80%]',
                      message.role === 'user' && 'flex flex-col items-end'
                    )}
                  >
                    <div
                      className={cn(
                        'rounded-2xl px-4 py-3',
                        message.role === 'user'
                          ? 'bg-[#1677ff] text-white rounded-tr-sm'
                          : 'bg-white border border-slate-200 text-slate-800 rounded-tl-sm shadow-sm'
                      )}
                    >
                      <div className="text-sm leading-relaxed markdown-content">
                        {message.role === 'assistant' && message.content ? (
                          <ReactMarkdown
                            remarkPlugins={[remarkGfm]}
                            components={{
                              // 自定义样式
                              p: ({ children }) => <p className="mb-3 last:mb-0 min-h-[1.5em]">{children}</p>,
                              ul: ({ children }) => <ul className="list-none mb-3 space-y-2 pl-2">{children}</ul>,
                              ol: ({ children }) => <ol className="list-none mb-3 space-y-2 pl-2">{children}</ol>,
                              li: ({ children }) => (
                                <li className="flex items-start gap-2 ml-2">
                                  <span className="text-[#1677ff] mt-1 flex-shrink-0">•</span>
                                  <span>{children}</span>
                                </li>
                              ),
                              strong: ({ children }) => <strong className="font-semibold text-[#1677ff]">{children}</strong>,
                              h1: ({ children }) => <h1 className="text-lg font-bold mb-3 mt-4">{children}</h1>,
                              h2: ({ children }) => <h2 className="text-base font-bold mb-3 mt-3">{children}</h2>,
                              h3: ({ children }) => <h3 className="text-sm font-bold mb-2 mt-2">{children}</h3>,
                            }}
                          >
                            {message.content}
                          </ReactMarkdown>
                        ) : (
                          <span className="whitespace-pre-wrap">{message.content}</span>
                        )}
                        {message.role === 'assistant' && message.content === '' && (
                          <span className="inline-flex gap-1">
                            <Loader2 className="w-4 h-4 animate-spin" />
                          </span>
                        )}
                      </div>
                    </div>
                    <span className="text-xs text-slate-400 mt-1 px-1">
                      {message.timestamp.toLocaleTimeString('zh-CN', { hour: '2-digit', minute: '2-digit' })}
                    </span>
                  </div>
                </div>
              ))}
              <div ref={messagesEndRef} />
            </div>

            {/* 输入区域 */}
            <div className="p-4 border-t border-slate-200 bg-white">
              <div className="flex gap-3 items-end max-w-4xl mx-auto">
                <div className="flex-1 relative">
                  <textarea
                    ref={textareaRef}
                    value={inputValue}
                    onChange={(e) => setInputValue(e.target.value)}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter' && !e.shiftKey) {
                        e.preventDefault();
                        sendMessage();
                      }
                    }}
                    placeholder="输入您的问题..."
                    className="w-full px-4 py-3 pr-12 border border-slate-200 rounded-xl resize-none focus:outline-none focus:ring-2 focus:ring-[#1677ff]/20 focus:border-[#1677ff] transition-all"
                    rows={1}
                    disabled={isLoading}
                  />
                </div>
                <Button
                  onClick={sendMessage}
                  disabled={!inputValue.trim() || isLoading}
                  className="bg-[#1677ff] hover:bg-[#0958d9] px-6 h-12"
                >
                  {isLoading ? (
                    <Loader2 className="w-5 h-5 animate-spin" />
                  ) : (
                    <Send className="w-5 h-5" />
                  )}
                </Button>
              </div>
              <p className="text-xs text-slate-400 text-center mt-2 max-w-4xl mx-auto">
                按 Enter 发送，Shift + Enter 换行
              </p>
            </div>
          </>
        ) : (
          /* 空状态 */
          <div className="flex-1 flex flex-col items-center justify-center p-8">
            <div className="w-20 h-20 rounded-2xl bg-gradient-to-br from-[#1677ff] to-[#0958d9] flex items-center justify-center mb-6 shadow-xl">
              <Sparkles className="w-10 h-10 text-white" />
            </div>
            <h2 className="text-2xl font-bold text-slate-800 mb-2">理购AI购物助手</h2>
            <p className="text-slate-500 mb-8 text-center max-w-md">
              我是你的智能购物顾问，可以帮你分析商品价格、提供购物建议、预警购物风险
            </p>

            {/* 快捷问题 */}
            <div className="grid grid-cols-2 gap-3 w-full max-w-xl">
              {quickQuestions.map((question, index) => (
                <button
                  key={index}
                  onClick={() => setInputValue(question)}
                  className="text-left px-4 py-3 bg-white border border-slate-200 rounded-xl hover:border-[#1677ff] hover:bg-[#1677ff]/5 transition-colors"
                >
                  <span className="text-sm text-slate-700">{question}</span>
                </button>
              ))}
            </div>

            {/* 输入框 */}
            <div className="w-full max-w-xl mt-8">
              <div className="flex gap-3 items-end">
                <div className="flex-1 relative">
                  <textarea
                    ref={textareaRef}
                    value={inputValue}
                    onChange={(e) => setInputValue(e.target.value)}
                    onKeyDown={(e) => {
                      if (e.key === 'Enter' && !e.shiftKey) {
                        e.preventDefault();
                        sendMessage();
                      }
                    }}
                    placeholder="问我任何关于购物的问题..."
                    className="w-full px-4 py-3 pr-12 border border-slate-200 rounded-xl resize-none focus:outline-none focus:ring-2 focus:ring-[#1677ff]/20 focus:border-[#1677ff] transition-all"
                    rows={1}
                    disabled={isLoading}
                  />
                </div>
                <Button
                  onClick={sendMessage}
                  disabled={!inputValue.trim() || isLoading}
                  className="bg-[#1677ff] hover:bg-[#0958d9] px-6 h-12"
                >
                  {isLoading ? (
                    <Loader2 className="w-5 h-5 animate-spin" />
                  ) : (
                    <Send className="w-5 h-5" />
                  )}
                </Button>
              </div>
            </div>
          </div>
        )}
      </main>
    </div>
  );
}
