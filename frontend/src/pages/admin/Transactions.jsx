import { useCallback, useEffect, useRef, useState } from "react";
import {
  ArrowLeftRight,
  Search,
  ArrowDownLeft,
  ArrowUpRight,
  Repeat,
  Clock,
  CheckCircle,
  XCircle,
  IndianRupee,
  X,
} from "lucide-react";
import { useNavigate } from "react-router-dom";
import PaginationBar from "../../components/PaginationBar";
import {
  formatApiError,
  getAdminTransactionsPaged,
  getAdminTransactionsSummary,
  logoutUser,
} from "../../services/api";
import {
  DEFAULT_PAGE_SIZE,
  getPaginationSummary,
  PAGE_SIZE_OPTIONS,
} from "../../utils/pagination";

function Transactions() {
  const navigate = useNavigate();
  const requestIdRef = useRef(0);
  const summaryRequestIdRef = useRef(0);
  const mountedRef = useRef(true);
  const isInitialMountRef = useRef(true);

  const [searchInput, setSearchInput] = useState("");
  const [appliedSearch, setAppliedSearch] = useState("");
  const [typeFilter, setTypeFilter] = useState("ALL");
  const [statusFilter, setStatusFilter] = useState("ALL");
  const [sortDir, setSortDir] = useState("DESC");
  const [pageSize, setPageSize] = useState(DEFAULT_PAGE_SIZE);
  const [currentPage, setCurrentPage] = useState(0);

  const [transactionsPage, setTransactionsPage] = useState(null);
  const [summary, setSummary] = useState(null);
  const [loading, setLoading] = useState(true);
  const [summaryLoading, setSummaryLoading] = useState(true);
  const [error, setError] = useState("");
  const [summaryError, setSummaryError] = useState("");

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  const handleAuthError = useCallback((err) => {
    if (err?.status === 401) {
      logoutUser();
      navigate("/login", { replace: true });
    }
  }, [navigate]);

  const loadSummary = useCallback(async () => {
    const requestId = ++summaryRequestIdRef.current;
    setSummaryLoading(true);
    setSummaryError("");
    try {
      const data = await getAdminTransactionsSummary();
      if (!mountedRef.current || requestId !== summaryRequestIdRef.current) {
        return;
      }
      setSummary(data);
    } catch (err) {
      if (!mountedRef.current || requestId !== summaryRequestIdRef.current) {
        return;
      }
      setSummary(null);
      setSummaryError(formatApiError(err, "/admin/transactions/summary"));
      handleAuthError(err);
    } finally {
      if (mountedRef.current && requestId === summaryRequestIdRef.current) {
        setSummaryLoading(false);
      }
    }
  }, [handleAuthError]);

  const loadTransactions = useCallback(async (
    page = currentPage,
    {
      type = typeFilter,
      status = statusFilter,
      search = appliedSearch,
      dir = sortDir,
      size = pageSize,
    } = {}
  ) => {
    const requestId = ++requestIdRef.current;
    const targetPage = Math.max(0, page);
    setLoading(true);
    setError("");
    try {
      const data = await getAdminTransactionsPaged({
        page: targetPage,
        size,
        type,
        status,
        search,
        sortDir: dir,
      });
      if (!mountedRef.current || requestId !== requestIdRef.current) {
        return;
      }
      setTransactionsPage(data);
      setCurrentPage(targetPage);
    } catch (err) {
      if (!mountedRef.current || requestId !== requestIdRef.current) {
        return;
      }
      setTransactionsPage(null);
      setError(formatApiError(err, "/admin/transactions/paged"));
      handleAuthError(err);
    } finally {
      if (mountedRef.current && requestId === requestIdRef.current) {
        setLoading(false);
      }
    }
  }, [appliedSearch, currentPage, handleAuthError, pageSize, sortDir, statusFilter, typeFilter]);

  useEffect(() => {
    const summaryReqId = ++summaryRequestIdRef.current;
    const txReqId = ++requestIdRef.current;

    getAdminTransactionsSummary()
      .then((data) => {
        if (mountedRef.current && summaryReqId === summaryRequestIdRef.current) {
          setSummary(data);
          setSummaryError("");
        }
      })
      .catch((err) => {
        if (mountedRef.current && summaryReqId === summaryRequestIdRef.current) {
          setSummary(null);
          setSummaryError(formatApiError(err, "/admin/transactions/summary"));
          handleAuthError(err);
        }
      })
      .finally(() => {
        if (mountedRef.current && summaryReqId === summaryRequestIdRef.current) {
          setSummaryLoading(false);
        }
      });

    getAdminTransactionsPaged({
      page: 0,
      size: DEFAULT_PAGE_SIZE,
      type: "ALL",
      status: "ALL",
      search: "",
      sortDir: "DESC",
    })
      .then((data) => {
        if (mountedRef.current && txReqId === requestIdRef.current) {
          setTransactionsPage(data);
          setCurrentPage(0);
          setError("");
        }
      })
      .catch((err) => {
        if (mountedRef.current && txReqId === requestIdRef.current) {
          setTransactionsPage(null);
          setError(formatApiError(err, "/admin/transactions/paged"));
          handleAuthError(err);
        }
      })
      .finally(() => {
        if (mountedRef.current && txReqId === requestIdRef.current) {
          setLoading(false);
        }
      });
  }, [handleAuthError]);

  useEffect(() => {
    if (isInitialMountRef.current) {
      isInitialMountRef.current = false;
      return undefined;
    }
    const timer = window.setTimeout(() => {
      const nextSearch = searchInput.trim();
      if (nextSearch !== appliedSearch) {
        setAppliedSearch(nextSearch);
        void loadTransactions(0, { search: nextSearch });
      }
    }, 250);
    return () => window.clearTimeout(timer);
  }, [appliedSearch, loadTransactions, searchInput]);

  const handleTypeChange = (event) => {
    const nextType = event.target.value;
    setTypeFilter(nextType);
    void loadTransactions(0, { type: nextType });
  };

  const handleStatusChange = (event) => {
    const nextStatus = event.target.value;
    setStatusFilter(nextStatus);
    void loadTransactions(0, { status: nextStatus });
  };

  const handleSortChange = (event) => {
    const nextDir = event.target.value;
    setSortDir(nextDir);
    void loadTransactions(0, { dir: nextDir });
  };

  const handlePageSizeChange = (event) => {
    const nextSize = Number(event.target.value) || DEFAULT_PAGE_SIZE;
    setPageSize(nextSize);
    void loadTransactions(0, { size: nextSize });
  };

  const handleSearchSubmit = (event) => {
    event.preventDefault();
    const nextSearch = searchInput.trim();
    setAppliedSearch(nextSearch);
    void loadTransactions(0, { search: nextSearch });
  };

  const handleClearSearch = () => {
    setSearchInput("");
    setAppliedSearch("");
    void loadTransactions(0, { search: "" });
  };

  const handleRetry = () => {
    if (summaryError || !summary) {
      void loadSummary();
    }
    void loadTransactions(currentPage);
  };

  const transactions = transactionsPage?.content || [];
  const pagination = getPaginationSummary(transactionsPage, pageSize);
  const getTransactionIcon = (type) =>
    type === "DEPOSIT"
      ? ArrowDownLeft
      : type === "WITHDRAWAL"
        ? ArrowUpRight
        : Repeat;

  const summaryValue = (value) =>
    summaryLoading ? "Loading..." : summaryError ? "Unavailable" : value;

  return (
    <div className="transactions-page">
      <header className="transactions-page-header">
        <div>
          <h1>Transaction Management</h1>
          <p>Monitor and review all banking transactions.</p>
        </div>
        <div className="transactions-header-icon">
          <ArrowLeftRight size={25} />
        </div>
      </header>

      {(error || summaryError) && (
        <div className="customer-alert error admin-alert-with-action" role="alert">
          <span>{error || summaryError}</span>
          <button
            type="button"
            className="admin-retry-button"
            onClick={handleRetry}
            disabled={loading || summaryLoading}
          >
            Retry
          </button>
        </div>
      )}

      <section className="transaction-stats">
        <div className="transaction-stat-card">
          <ArrowLeftRight size={22} />
          <div>
            <span>Total Transactions</span>
            <strong>{summaryValue(summary?.totalTransactions ?? 0)}</strong>
          </div>
        </div>
        <div className="transaction-stat-card">
          <CheckCircle size={22} />
          <div>
            <span>Successful</span>
            <strong>{summaryValue(summary?.successfulTransactions ?? 0)}</strong>
          </div>
        </div>
        <div className="transaction-stat-card">
          <XCircle size={22} />
          <div>
            <span>Failed</span>
            <strong>{summaryValue(summary?.failedTransactions ?? 0)}</strong>
          </div>
        </div>
        <div className="transaction-stat-card">
          <Clock size={22} />
          <div>
            <span>Pending</span>
            <strong>{summaryValue(summary?.pendingTransactions ?? 0)}</strong>
          </div>
        </div>
        <div className="transaction-stat-card">
          <XCircle size={22} />
          <div>
            <span>Rejected</span>
            <strong>{summaryValue(summary?.rejectedTransactions ?? 0)}</strong>
          </div>
        </div>
      </section>

      <section className="transaction-total-panel">
        <div className="transaction-total-icon">
          <IndianRupee size={23} />
        </div>
        <div>
          <span>Total Successful Transaction Amount</span>
          <strong>
            {summaryValue(
              `₹${Number(summary?.totalSuccessfulAmount || 0).toLocaleString("en-IN")}`
            )}
          </strong>
        </div>
      </section>

      <section className="admin-panel transactions-table-panel">
        <div className="transactions-toolbar">
          <div>
            <h3>All Transactions</h3>
            <p>Transaction history and processing status.</p>
          </div>
          <form className="transaction-search" onSubmit={handleSearchSubmit}>
            <Search size={18} />
            <input
              placeholder="Search reference, account, customer, ID..."
              value={searchInput}
              onChange={(event) => setSearchInput(event.target.value)}
            />
            {searchInput && (
              <button
                type="button"
                className="admin-clear-icon"
                aria-label="Clear transaction search"
                onClick={handleClearSearch}
              >
                <X size={15} />
              </button>
            )}
          </form>
        </div>

        <div className="transaction-filters">
          <select
            aria-label="Filter by transaction type"
            value={typeFilter}
            onChange={handleTypeChange}
            disabled={loading}
          >
            <option value="ALL">All Types</option>
            <option value="DEPOSIT">Deposit</option>
            <option value="WITHDRAWAL">Withdrawal</option>
            <option value="TRANSFER">Transfer</option>
          </select>

          <select
            aria-label="Filter by transaction status"
            value={statusFilter}
            onChange={handleStatusChange}
            disabled={loading}
          >
            <option value="ALL">All Statuses</option>
            <option value="SUCCESS">Success</option>
            <option value="FAILED">Failed</option>
            <option value="REJECTED">Rejected</option>
            <option value="PENDING">Pending</option>
          </select>

          <select
            aria-label="Sort transactions"
            value={sortDir}
            onChange={handleSortChange}
            disabled={loading}
          >
            <option value="DESC">Newest First</option>
            <option value="ASC">Oldest First</option>
          </select>

          <select
            aria-label="Transactions per page"
            value={pageSize}
            onChange={handlePageSizeChange}
            disabled={loading}
          >
            {PAGE_SIZE_OPTIONS.map((option) => (
              <option key={option} value={option}>
                {option} / page
              </option>
            ))}
          </select>
        </div>

        {loading ? (
          <div className="no-applications" aria-live="polite">
            Loading transactions...
          </div>
        ) : error ? (
          <div className="no-applications admin-error-state" role="alert">
            <span>Transaction records are unavailable.</span>
            <button
              type="button"
              className="admin-retry-button"
              onClick={handleRetry}
            >
              Retry
            </button>
          </div>
        ) : transactions.length === 0 ? (
          pagination.isOutOfRange ? (
            <div className="no-applications admin-error-state">
              <span>No transactions on page {pagination.currentPage + 1}.</span>
              <button
                type="button"
                className="admin-retry-button"
                onClick={() => loadTransactions(0)}
              >
                Go to page 1
              </button>
            </div>
          ) : (
            <div className="no-applications">No matching transactions found.</div>
          )
        ) : (
          <>
            <p className="customer-history-result-count">
              Showing {pagination.startItem}–{pagination.endItem} of{" "}
              {pagination.totalElements.toLocaleString("en-IN")} transaction(s)
            </p>
            <div className="transactions-list">
              {transactions.map((txn) => {
                const Icon = getTransactionIcon(txn.transactionType);
                return (
                  <article className="transaction-card" key={txn.transactionId}>
                    <div className="transaction-card-main">
                      <div
                        className={`transaction-type-icon ${txn.transactionType.toLowerCase()}`}
                      >
                        <Icon size={22} />
                      </div>
                      <div className="transaction-main-details">
                        <h4>{txn.customerName || "Customer"}</h4>
                        <span>TXN-{txn.transactionId}</span>
                      </div>
                      <span
                        className={`transaction-status ${txn.status.toLowerCase()}`}
                      >
                        {txn.status}
                      </span>
                    </div>
                    <div className="transaction-card-details">
                      <div>
                        <span>Reference</span>
                        <strong>{txn.transactionReference}</strong>
                      </div>
                      <div>
                        <span>Transaction Type</span>
                        <strong>{txn.transactionType}</strong>
                      </div>
                      <div>
                        <span>Amount</span>
                        <strong>₹{Number(txn.amount).toLocaleString("en-IN")}</strong>
                      </div>
                      <div>
                        <span>Date</span>
                        <strong>
                          {txn.createdAt
                            ? new Date(txn.createdAt).toLocaleString()
                            : "Not available"}
                        </strong>
                      </div>
                      {(txn.fromAccountNumber || txn.toAccountNumber) && (
                        <div>
                          <span>Accounts</span>
                          <strong>
                            {txn.fromAccountNumber || "—"} → {txn.toAccountNumber || "—"}
                          </strong>
                        </div>
                      )}
                      {txn.failureReason && (
                        <div className="transaction-failure-reason">
                          <span>Reason</span>
                          <strong>{txn.failureReason}</strong>
                        </div>
                      )}
                    </div>
                  </article>
                );
              })}
            </div>
            <PaginationBar
              pageData={transactionsPage}
              pageSize={pageSize}
              loading={loading}
              onPageChange={(nextPage) => loadTransactions(nextPage)}
            />
          </>
        )}
      </section>
    </div>
  );
}

export default Transactions;
