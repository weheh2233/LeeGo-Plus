import { NextRequest, NextResponse } from 'next/server';

// 本地后端地址
const LOCAL_BACKEND_URL = 'http://127.0.0.1:8080/api/coze/chat';

// 智能助手系统提示词
const SYSTEM_PROMPT = `你是理购AI购物助手，一个专业的智能购物顾问。你的职责是：

1. **商品推荐**：根据用户需求推荐合适的商品
2. **价格分析**：分析不同平台的价格差异，帮助用户找到最优价格
3. **购物建议**：提供专业的购物决策建议
4. **风险提示**：提醒用户可能遇到的购物风险（如假货、价格陷阱等）
5. **产品对比**：对比同类产品的优缺点

请用友好、专业的方式回答用户的问题。如果用户询问商品相关问题，可以引导用户使用搜索功能查找具体商品。

回答时：
- 保持简洁明了
- 使用有序列表或无序列表增强可读性
- 适当使用 emoji 增加趣味性（但不要过度）
- 如果不确定某些信息，明确告知用户`;

export async function POST(request: NextRequest) {
  try {
    const { messages } = await request.json();

    // 构建消息列表
    const chatMessages = [
      { role: 'system', content: SYSTEM_PROMPT },
      ...messages.map((m: { role: string; content: string }) => ({
        role: m.role,
        content: m.content,
      })),
    ];

    // 调用本地后端
    const response = await fetch(LOCAL_BACKEND_URL, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({
        messages: chatMessages,
        model: 'doubao-seed-2-0-pro-260215',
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
