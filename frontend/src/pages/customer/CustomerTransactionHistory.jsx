import { useEffect, useRef, useState } from "react";
import { History, Search, X } from "lucide-react";
import { useNavigate } from "react-router-dom";
import CustomerLayout from "../../components/CustomerLayout";
import CustomerTransactionRow from "../../components/CustomerTransactionRow";
import {
  formatApiError,
  getCustomerDashboard,
  getCustomerTransactions,
} from "../../services/api";
import {
  buildPageNumbers,
  DEFAULT_PAGE_SIZE,
  getPaginationSummary,
  PAGE_SIZE_OPTIONS,
} from "../../utils/pagination";

const TRANSACTION_REFERENCE_PATTERN = /^[A-Za-z0-9-]{1,50}$/;

const DEFAULT_FILTERS = {
  type: "ALL",
  status: "ALL",
  reference: "",
};

function CustomerTransactionHistory() {
  const navigate = useNavigate();
  const requestIdRef = useRef(0);
  const [dashboard, setDashboard] = useState(null);
  const [transactionPage, setTransactionPage] = useState(null);
  const [dashboardError, setDashboardError] = useState("");
  const [filters, setFilters] = useState(DEFAULT_FILTERS);
  const [pageSize, setPageSize] = useState(DEFAULT_PAGE_SIZE);
  const [referenceSearch, setReferenceSearch] = useState("");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const loadPage = async (page, activeFilters = filters, activeSize = pageSize) => {
    const requestId = ++requestIdRef.current;
    const targetPage = Math.max(0, page);
    setLoading(true);
    setError("");
    try {
      const historyPage = await getCustomerTransactions(
        targetPage,
        activeSize,
        activeFilters
      );
      if (requestId !== requestIdRef.current) {
        return;
      }
      setTransactionPage(historyPage);
    } catch (requestError) {
      if (requestId !== requestIdRef.current) {
        return;
      }
      setError(formatApiError(requestError, "/customer/transactions"));
      if (requestError.status === 401) {
        navigate("/login", { replace: true });
      }
    } finally {
      if (requestId === requestIdRef.current) {
        setLoading(false);
      }
    }
  };

  useEffect(() => {
    let cancelled = false;

    const loadHistoryPage = async () => {
      setLoading(true);
      setError("");
      try {
        const [dashboardResult, historyResult] = await Promise.allSettled([
          getCustomerDashboard(),
          getCustomerTransactions(0, DEFAULT_PAGE_SIZE, DEFAULT_FILTERS),
        ]);
        if (cancelled) {
          return;
        }
        if (dashboardResult.status === "fulfilled") {
          setDashboard(dashboardResult.value);
          setDashboardError("");
        } else {
          setDashboard(null);
          setDashboardError(
            formatApiError(dashboardResult.reason, "/customer/dashboard")
          );
          if (dashboardResult.reason.status === 401) {
            navigate("/login", { replace: true });
          }
        }
        if (historyResult.status === "fulfilled") {
          setTransactionPage(historyResult.value);
        } else {
          setTransactionPage(null);
          setError(
            formatApiError(historyResult.reason, "/customer/transactions")
          );
          if (historyResult.reason.status === 401) {
            navigate("/login", { replace: true });
          }
        }
      } finally {
        if (!cancelled) {
          setLoading(false);
        }
      }
    };

    loadHistoryPage();
    return () => {
      cancelled = true;
    };
  }, [navigate]);

  const accounts = dashboard?.accounts || [];
  const customerAccountNumbers = new Set(
    accounts.map((account) => account.accountNumber)
  );
  const pagination = getPaginationSummary(transactionPage, pageSize);
  const pageNumbers = buildPageNumbers(pagination.currentPage, pagination.totalPages);

  // Reset pagination to page 0 whenever any filter or page size changes.
  const updateFilter = (key, value) => {
    const nextFilters = { ...filters, [key]: value };
    setFilters(nextFilters);
    void loadPage(0, nextFilters, pageSize);
  };

  const handlePageSizeChange = (event) => {
    const nextSize = Number(event.target.value) || DEFAULT_PAGE_SIZE;
    setPageSize(nextSize);
    void loadPage(0, filters, nextSize);
  };

  const handleSearch = (event) => {
    event.preventDefault();
    const reference = referenceSearch.trim();
    if (!reference) {
      setError("Please enter a transaction reference.");
      return;
    }
    if (!TRANSACTION_REFERENCE_PATTERN.test(reference)) {
      setError("Use 1 to 50 letters, numbers, or hyphens.");
      return;
    }

    const nextFilters = { ...filters, reference };
    setFilters(nextFilters);
    void loadPage(0, nextFilters, pageSize);
  };

  const clearFilters = () => {
    setFilters(DEFAULT_FILTERS);
    setReferenceSearch("");
    void loadPage(0, DEFAULT_FILTERS, pageSize);
  };

  const handleReferenceChange = (event) => {
    const reference = event.target.value;
    setReferenceSearch(reference);
    if (!reference && filters.reference) {
      clearFilters();
    }
  };

  const handleReferenceKeyDown = (event) => {
    if (event.key === "Escape" && filters.reference) {
      clearFilters();
    }
  };

  const hasPrevious = pagination.hasPrevious;
  const hasNext = pagination.hasNext;
  const showPagination =
    !error
    && pagination.totalElements > 0
    && (pagination.totalPages > 1 || pagination.isOutOfRange);

  return (
    <CustomerLayout
      activeTab="Transaction History"
      customerName={dashboard?.fullName || "Customer"}
      loading={loading && !dashboard}
    >
      <section className="admin-panel customer-placeholder-panel customer-history-panel">
        {dashboardError && (
          <p className="customer-transaction-error" role="alert">
            Customer profile unavailable: {dashboardError}
          </p>
        )}
        <div className="customer-history-heading">
          <div>
            <History size={30} />
            <h2>Transaction History</h2>
            <p>Search and review all your account activity.</p>
          </div>
        </div>

        <div className="customer-history-filters">
          <label>
            Transaction type
            <select
              value={filters.type}
              onChange={(event) => updateFilter("type", event.target.value)}
              disabled={loading}
            >
              <option value="ALL">All types</option>
              <option value="DEPOSIT">Deposit</option>
              <option value="WITHDRAWAL">Withdrawal</option>
              <option value="TRANSFER">Transfer</option>
            </select>
          </label>

          <label>
            Status
            <select
              value={filters.status}
              onChange={(event) => updateFilter("status", event.target.value)}
              disabled={loading}
            >
              <option value="ALL">All statuses</option>
              <option value="SUCCESS">Success</option>
              <option value="FAILED">Failed</option>
              <option value="REJECTED">Rejected</option>
              <option value="PENDING">Pending</option>
            </select>
          </label>

          <label>
            Per page
            <select
              aria-label="Rows per page"
              value={pageSize}
              onChange={handlePageSizeChange}
              disabled={loading}
            >
              {PAGE_SIZE_OPTIONS.map((option) => (
                <option key={option} value={option}>
                  {option}
                </option>
              ))}
            </select>
          </label>

          <form className="customer-history-search" onSubmit={handleSearch}>
            <label htmlFor="transaction-reference-search">
              Transaction reference
            </label>
            <div>
              <input
                id="transaction-reference-search"
                type="search"
                value={referenceSearch}
                onChange={handleReferenceChange}
                onKeyDown={handleReferenceKeyDown}
                placeholder="Search reference"
                disabled={loading}
              />
              {referenceSearch && (
                <button
                  className="customer-history-search-clear"
                  type="button"
                  aria-label="Clear reference search"
                  onClick={clearFilters}
                  disabled={loading}
                >
                  <X size={16} />
                </button>
              )}
              <button type="submit" disabled={loading}>
                <Search size={16} />
                Search
              </button>
            </div>
          </form>

          <button
            className="customer-history-clear"
            type="button"
            onClick={clearFilters}
            disabled={loading}
          >
            Clear filters
          </button>
        </div>

        {error ? (
          <p className="customer-transaction-error" role="alert">{error}</p>
        ) : loading ? (
          <p aria-live="polite">Loading transaction history...</p>
        ) : transactionPage?.content?.length ? (
          <>
            <p className="customer-history-result-count">
              Showing {pagination.startItem}–{pagination.endItem} of{" "}
              {pagination.totalElements} transaction(s)
            </p>
            <div className="customer-transaction-list">
              {transactionPage.content.map((transaction) => (
                <CustomerTransactionRow
                  key={transaction.transactionId}
                  transaction={transaction}
                  customerAccountNumbers={customerAccountNumbers}
                />
              ))}
            </div>
          </>
        ) : pagination.isOutOfRange ? (
          <div className="customer-history-empty">
            <p>No transactions on page {pagination.currentPage + 1}.</p>
            <button
              type="button"
              className="customer-history-clear"
              onClick={() => loadPage(0)}
            >
              Go to page 1
            </button>
          </div>
        ) : filters.reference ? (
          <p>No transaction found for reference &ldquo;{filters.reference}&rdquo;.</p>
        ) : (
          <p>No transactions match your filters.</p>
        )}

        {showPagination && (
          <div className="customer-history-pagination" aria-label="Pagination">
            <button
              type="button"
              onClick={() => loadPage(pagination.currentPage - 1)}
              disabled={loading || !hasPrevious}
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
                    onClick={() => loadPage(item)}
                    disabled={loading || item === pagination.currentPage}
                  >
                    {item + 1}
                  </button>
                )
              )}
            </div>

            <span className="customer-history-page-meta">
              Page {pagination.currentPage + 1} of {pagination.totalPages} ({pagination.totalElements} total)
            </span>

            <button
              type="button"
              onClick={() => loadPage(pagination.currentPage + 1)}
              disabled={loading || !hasNext}
            >
              Next
            </button>
          </div>
        )}
      </section>
    </CustomerLayout>
  );
}

export default CustomerTransactionHistory;
