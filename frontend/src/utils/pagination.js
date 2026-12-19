export const DEFAULT_PAGE_SIZE = 10;
export const PAGE_SIZE_OPTIONS = [10, 20, 50];

/**
 * Computes compact 0-based page numbers (with "..." ellipsis markers) for
 * server-side pagination controls.
 */
export function buildPageNumbers(currentPage, totalPages) {
  const safeTotal = Math.max(0, Number(totalPages) || 0);
  if (safeTotal <= 1) {
    return safeTotal === 1 ? [0] : [];
  }

  if (safeTotal <= 7) {
    return Array.from({ length: safeTotal }, (_, index) => index);
  }

  const safeCurrent = Math.min(Math.max(0, Number(currentPage) || 0), safeTotal - 1);
  const pages = new Set([0, safeTotal - 1]);

  for (let page = safeCurrent - 1; page <= safeCurrent + 1; page += 1) {
    if (page > 0 && page < safeTotal - 1) {
      pages.add(page);
    }
  }

  const sorted = [...pages].sort((left, right) => left - right);
  const result = [];
  for (let index = 0; index < sorted.length; index += 1) {
    const page = sorted[index];
    if (index > 0 && page - sorted[index - 1] > 1) {
      result.push("...");
    }
    result.push(page);
  }
  return result;
}

/**
 * Derives normalized UI pagination metadata and item range from a Spring Data
 * Page JSON payload, handling empty and out-of-range page numbers safely.
 */
export function getPaginationSummary(pageData, fallbackSize = DEFAULT_PAGE_SIZE) {
  if (!pageData) {
    return {
      currentPage: 0,
      pageSize: fallbackSize,
      totalElements: 0,
      totalPages: 0,
      hasPrevious: false,
      hasNext: false,
      startItem: 0,
      endItem: 0,
      isOutOfRange: false,
    };
  }

  const totalElements = Math.max(0, Number(pageData.totalElements) || 0);
  const totalPages = Math.max(0, Number(pageData.totalPages) || 0);
  const pageSize = Math.max(1, Number(pageData.size) || fallbackSize);
  const currentPage = Math.max(0, Number(pageData.number) || 0);
  const contentLength = Array.isArray(pageData.content) ? pageData.content.length : 0;
  const isOutOfRange = totalPages > 0 && currentPage >= totalPages;

  const startItem = contentLength > 0 ? currentPage * pageSize + 1 : 0;
  const endItem = contentLength > 0 ? startItem + contentLength - 1 : 0;

  return {
    currentPage,
    pageSize,
    totalElements,
    totalPages,
    hasPrevious: currentPage > 0 && pageData.first !== true,
    hasNext:
      totalPages > 0
      && currentPage + 1 < totalPages
      && pageData.last !== true,
    startItem,
    endItem,
    isOutOfRange,
  };
}
