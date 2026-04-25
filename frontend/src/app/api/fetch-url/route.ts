import { NextRequest } from 'next/server';

// 本地后端地址
const LOCAL_BACKEND_URL = 'http://127.0.0.1:8080/api/coze/chat';

export async function POST(request: NextRequest) {
  try {
    const { url } = await request.json();
    
    if (!url) {
      return Response.json({ error: 'URL is required' }, { status: 400 });
    }
    
    // 调用本地后端
    const response = await fetch(LOCAL_BACKEND_URL, {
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
