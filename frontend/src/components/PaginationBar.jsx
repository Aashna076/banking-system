import { buildPageNumbers, getPaginationSummary } from "../utils/pagination";

function PaginationBar({ pageData, pageSize, loading, onPageChange }) {
  const pagination = getPaginationSummary(pageData, pageSize);
  const pageNumbers = buildPageNumbers(
    pagination.currentPage,
    pagination.totalPages
  );

  if (pagination.totalElements === 0) {
    return null;
  }

  return (
    <div className="customer-history-pagination" aria-label="Pagination">
      <button
        type="button"
        onClick={() => onPageChange(pagination.currentPage - 1)}
        disabled={loading || !pagination.hasPrevious}
      >
        Previous
      </button>

      <div className="customer-history-page-numbers">
        {pageNumbers.map((item, index) =>
          item === "..." ? (
            <span key={`ellipsis-${index}`} className="customer-history-ellipsis">
              …
            </span>
          ) : (
            <button
              key={item}
              type="button"
              className={
                item === pagination.currentPage
                  ? "customer-history-page-btn active"
                  : "customer-history-page-btn"
              }
              aria-current={item === pagination.currentPage ? "page" : undefined}
              onClick={() => onPageChange(item)}
              disabled={loading || item === pagination.currentPage}
            >
              {item + 1}
            </button>
          )
        )}
      </div>

      <span className="customer-history-page-meta">
        Page {pagination.currentPage + 1} of {Math.max(pagination.totalPages, 1)} (
        {pagination.totalElements.toLocaleString("en-IN")} total)
      </span>

      <button
        type="button"
        onClick={() => onPageChange(pagination.currentPage + 1)}
        disabled={loading || !pagination.hasNext}
      >
        Next
      </button>
    </div>
  );
}

export default PaginationBar;
