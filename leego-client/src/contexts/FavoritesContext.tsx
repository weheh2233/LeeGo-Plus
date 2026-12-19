'use client';

import React, { createContext, useCallback, useContext, useEffect, useMemo, useState } from 'react';
import { getFavoriteIds } from '@/lib/api';
import { RESULT_CODE } from '@/config/api';
import { useAuth } from '@/contexts/AuthContext';

interface FavoritesContextType {
  ids: Set<number>;
  isFavorite: (productId: number) => boolean;
  markFavorite: (productId: number) => void;
  unmarkFavorite: (productId: number) => void;
  refresh: () => Promise<void>;
}

const FavoritesContext = createContext<FavoritesContextType | undefined>(undefined);

/**
 * 收藏状态挂在根布局上，页面之间切换不会重新请求；
 * 只有登录用户变化时才拉一次 ID 集合。
 */
export function FavoritesProvider({ children }: { children: React.ReactNode }) {
  const { user } = useAuth();
  const [ids, setIds] = useState<Set<number>>(new Set());

  const refresh = useCallback(async () => {
    if (!user?.userId) {
      setIds(new Set());
      return;
    }
    try {
      const response = await getFavoriteIds();
      if (response.code === RESULT_CODE.SUCCESS && response.data) {
        setIds(new Set(response.data));
      }
    } catch {
      // 收藏状态加载失败不影响页面主体
    }
  }, [user?.userId]);

  useEffect(() => {
    void refresh();
  }, [refresh]);

  const value = useMemo<FavoritesContextType>(() => ({
    ids,
    isFavorite: (productId) => ids.has(productId),
    markFavorite: (productId) => setIds((prev) => new Set(prev).add(productId)),
    unmarkFavorite: (productId) => setIds((prev) => {
      const next = new Set(prev);
      next.delete(productId);
      return next;
    }),
    refresh,
  }), [ids, refresh]);

  return <FavoritesContext.Provider value={value}>{children}</FavoritesContext.Provider>;
}

export function useFavorites() {
  const context = useContext(FavoritesContext);
  if (context === undefined) {
    throw new Error('useFavorites must be used within a FavoritesProvider');
  }
  return context;
}
