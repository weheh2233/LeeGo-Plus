'use client';

import { ChevronLeft, ChevronRight } from 'lucide-react';
import { Button } from '@/components/ui/button';

type Props = {
  pageNum: number;
  totalPages: number;
  onChange: (page: number) => void;
};

export function HistoryPagination({ pageNum, totalPages, onChange }: Props) {
  if (totalPages <= 1) return null;

  return (
    <div className="mt-8 flex items-center justify-center gap-4">
      <Button variant="outline" size="sm" onClick={() => onChange(pageNum - 1)} disabled={pageNum <= 1}>
        <ChevronLeft className="mr-1 h-4 w-4" />
        上一页
      </Button>
      <span className="text-sm text-gray-600">
        第 {pageNum} 页，共 {totalPages} 页
      </span>
      <Button variant="outline" size="sm" onClick={() => onChange(pageNum + 1)} disabled={pageNum >= totalPages}>
        下一页
        <ChevronRight className="ml-1 h-4 w-4" />
      </Button>
    </div>
  );
}
