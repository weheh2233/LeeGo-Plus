import { NextRequest, NextResponse } from 'next/server';

// 本地后端地址
const LOCAL_BACKEND_URL = 'http://127.0.0.1:8080/api/coze/chat';

export async function POST(request: NextRequest) {
  try {
    const { messages } = await request.json();

    // 直接转发消息列表，不再添加系统提示词（后端会从文件读取）
    const chatMessages = messages.map((m: { role: string; content: string }) => ({
      role: m.role,
      content: m.content,
    }));

    // 调用本地后端
    const response = await fetch(LOCAL_BACKEND_URL, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({
        messages: chatMessages,
        temperature: 0.7,
      }),
    });

    if (!response.ok) {
      throw new Error(`Local backend error: ${response.status}`);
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
