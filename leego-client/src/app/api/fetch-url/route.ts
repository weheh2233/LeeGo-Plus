import { NextRequest } from 'next/server';

// 后端API地址 - 容器内使用服务名，本地开发使用 localhost
const BACKEND_API_BASE_URL = process.env.INTERNAL_API_BASE_URL || 'http://localhost:8080';
const FETCH_URL_ENDPOINT = `${BACKEND_API_BASE_URL}/api/coze/chat`;

export async function POST(request: NextRequest) {
  try {
    const { url } = await request.json();
    
    if (!url) {
      return Response.json({ error: 'URL is required' }, { status: 400 });
    }
    
    // 调用后端
    const response = await fetch(FETCH_URL_ENDPOINT, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
      },
      body: JSON.stringify({ url }),
    });
    
    if (!response.ok) {
      throw new Error(`Local backend error: ${response.status}`);
    }
    
    const data = await response.json();
    
    return Response.json({
      success: true,
      data: data
    });
  } catch (error) {
    console.error('Fetch error:', error);
    return Response.json({
      success: false,
      error: 'Failed to fetch URL'
    }, { status: 500 });
  }
}
