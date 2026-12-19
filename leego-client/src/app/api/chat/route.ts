import { NextRequest, NextResponse } from 'next/server';

// 后端API地址 - 容器内使用服务名，本地开发使用 localhost
const BACKEND_API_BASE_URL = process.env.INTERNAL_API_BASE_URL || 'http://localhost:8080';
const CHAT_ENDPOINT = `${BACKEND_API_BASE_URL}/api/v1/chat`;

export async function POST(request: NextRequest) {
  try {
    const { messages } = await request.json();

    // 直接转发消息列表，不再添加系统提示词（后端会从文件读取）
    const chatMessages = messages.map((m: { role: string; content: string }) => ({
      role: m.role,
      content: m.content,
    }));

    // 调用后端
    const response = await fetch(CHAT_ENDPOINT, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        ...(request.headers.get('authorization')
          ? { Authorization: request.headers.get('authorization') as string }
          : {}),
      },
      body: JSON.stringify({
        messages: chatMessages,
        temperature: 0.7,
      }),
    });

    if (!response.ok) {
      // 把后端的 429/401 和具体文案原样转给浏览器，别统一吞成 500
      const errorBody = await response.text().catch(() => '');
      return new Response(errorBody || JSON.stringify({ code: response.status, message: 'AI 服务暂时不可用' }), {
        status: response.status,
        headers: { 'Content-Type': response.headers.get('content-type') || 'application/json' },
      });
    }

    // 获取流式响应
    const reader = response.body?.getReader();
    const encoder = new TextEncoder();

    if (!reader) {
      throw new Error('No response body');
    }

    // 创建流式响应
    const streamResponse = new ReadableStream({
      async start(controller) {
        try {
          while (true) {
            const { done, value } = await reader.read();
            if (done) break;
            controller.enqueue(value);
          }
        } catch (error) {
          console.error('Stream error:', error);
        } finally {
          controller.close();
        }
      },
    });

    return new Response(streamResponse, {
      headers: {
        'Content-Type': 'text/plain; charset=utf-8',
        'Transfer-Encoding': 'chunked',
        'Cache-Control': 'no-cache',
        'Connection': 'keep-alive',
      },
    });
  } catch (error) {
    console.error('Chat API error:', error);
    return NextResponse.json(
      { error: '处理请求失败' },
      { status: 500 }
    );
  }
}
