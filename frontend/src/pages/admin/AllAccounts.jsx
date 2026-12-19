import { useCallback, useEffect, useRef, useState } from "react";
import {
  Wallet,
  Search,
  UserRound,
  CreditCard,
  CircleDollarSign,
  Lock,
  Unlock,
  X,
} from "lucide-react";
import { useNavigate } from "react-router-dom";
import PaginationBar from "../../components/PaginationBar";
import {
  formatApiError,
  freezeAccount,
  getAdminAccountsPaged,
  getAdminAccountsSummary,
  logoutUser,
  unfreezeAccount,
} from "../../services/api";
import {
  DEFAULT_PAGE_SIZE,
  getPaginationSummary,
  PAGE_SIZE_OPTIONS,
} from "../../utils/pagination";

const SORT_OPTIONS = [
  { value: "createdAt:DESC", label: "Newest First", sortBy: "createdAt", sortDir: "DESC" },
  { value: "createdAt:ASC", label: "Oldest First", sortBy: "createdAt", sortDir: "ASC" },
  { value: "balance:DESC", label: "Highest Balance", sortBy: "balance", sortDir: "DESC" },
  { value: "balance:ASC", label: "Lowest Balance", sortBy: "balance", sortDir: "ASC" },
  { value: "accountNumber:ASC", label: "Account Number (A-Z)", sortBy: "accountNumber", sortDir: "ASC" },
];

function AllAccounts() {
  const navigate = useNavigate();
  const requestIdRef = useRef(0);
  const summaryRequestIdRef = useRef(0);
  const mountedRef = useRef(true);
  const isInitialMountRef = useRef(true);

  const [searchInput, setSearchInput] = useState("");
  const [appliedSearch, setAppliedSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState("ALL");
  const [sortOption, setSortOption] = useState("createdAt:DESC");
  const [pageSize, setPageSize] = useState(DEFAULT_PAGE_SIZE);
  const [currentPage, setCurrentPage] = useState(0);

  const [accountsPage, setAccountsPage] = useState(null);
  const [summary, setSummary] = useState(null);
  const [loading, setLoading] = useState(true);
  const [summaryLoading, setSummaryLoading] = useState(true);
  const [error, setError] = useState("");
  const [summaryError, setSummaryError] = useState("");
  const [actionError, setActionError] = useState("");
  const [message, setMessage] = useState("");
  const [processingId, setProcessingId] = useState(null);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  const resolveSort = (optionValue) =>
    SORT_OPTIONS.find((item) => item.value === optionValue) || SORT_OPTIONS[0];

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
      const data = await getAdminAccountsSummary();
      if (!mountedRef.current || requestId !== summaryRequestIdRef.current) {
        return;
      }
      setSummary(data);
    } catch (err) {
      if (!mountedRef.current || requestId !== summaryRequestIdRef.current) {
        return;
      }
      setSummary(null);
      setSummaryError(formatApiError(err, "/admin/accounts/summary"));
      handleAuthError(err);
    } finally {
      if (mountedRef.current && requestId === summaryRequestIdRef.current) {
        setSummaryLoading(false);
      }
    }
  }, [handleAuthError]);

  const loadAccounts = useCallback(async (
    page = currentPage,
    {
      status = statusFilter,
      search = appliedSearch,
      sort = sortOption,
      size = pageSize,
    } = {}
  ) => {
    const requestId = ++requestIdRef.current;
    const { sortBy, sortDir } = resolveSort(sort);
    const targetPage = Math.max(0, page);
    setLoading(true);
    setError("");
    try {
      const data = await getAdminAccountsPaged({
        page: targetPage,
        size,
        status,
        search,
        sortBy,
        sortDir,
      });
      if (!mountedRef.current || requestId !== requestIdRef.current) {
        return;
      }
      setAccountsPage(data);
      setCurrentPage(targetPage);
    } catch (err) {
      if (!mountedRef.current || requestId !== requestIdRef.current) {
        return;
      }
      setAccountsPage(null);
      setError(formatApiError(err, "/admin/accounts/paged"));
      handleAuthError(err);
    } finally {
      if (mountedRef.current && requestId === requestIdRef.current) {
        setLoading(false);
      }
    }
  }, [appliedSearch, currentPage, handleAuthError, pageSize, sortOption, statusFilter]);

  useEffect(() => {
    const summaryReqId = ++summaryRequestIdRef.current;
    const accountsReqId = ++requestIdRef.current;

    getAdminAccountsSummary()
      .then((data) => {
        if (mountedRef.current && summaryReqId === summaryRequestIdRef.current) {
          setSummary(data);
          setSummaryError("");
        }
      })
      .catch((err) => {
        if (mountedRef.current && summaryReqId === summaryRequestIdRef.current) {
          setSummary(null);
          setSummaryError(formatApiError(err, "/admin/accounts/summary"));
          handleAuthError(err);
        }
      })
      .finally(() => {
        if (mountedRef.current && summaryReqId === summaryRequestIdRef.current) {
          setSummaryLoading(false);
        }
      });

    getAdminAccountsPaged({
      page: 0,
      size: DEFAULT_PAGE_SIZE,
      status: "ALL",
      search: "",
      sortBy: "createdAt",
      sortDir: "DESC",
    })
      .then((data) => {
        if (mountedRef.current && accountsReqId === requestIdRef.current) {
          setAccountsPage(data);
          setCurrentPage(0);
          setError("");
        }
      })
      .catch((err) => {
        if (mountedRef.current && accountsReqId === requestIdRef.current) {
          setAccountsPage(null);
          setError(formatApiError(err, "/admin/accounts/paged"));
          handleAuthError(err);
        }
      })
      .finally(() => {
        if (mountedRef.current && accountsReqId === requestIdRef.current) {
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
        void loadAccounts(0, { search: nextSearch });
      }
    }, 250);
    return () => window.clearTimeout(timer);
  }, [appliedSearch, loadAccounts, searchInput]);

  const handleStatusChange = (nextStatus) => {
    setStatusFilter(nextStatus);
    void loadAccounts(0, { status: nextStatus });
  };

  const handleSortChange = (event) => {
    const nextSort = event.target.value;
    setSortOption(nextSort);
    void loadAccounts(0, { sort: nextSort });
  };

  const handlePageSizeChange = (event) => {
    const nextSize = Number(event.target.value) || DEFAULT_PAGE_SIZE;
    setPageSize(nextSize);
    void loadAccounts(0, { size: nextSize });
  };

  const handleSearchSubmit = (event) => {
    event.preventDefault();
    const nextSearch = searchInput.trim();
    setAppliedSearch(nextSearch);
    void loadAccounts(0, { search: nextSearch });
  };

  const handleClearSearch = () => {
    setSearchInput("");
    setAppliedSearch("");
    void loadAccounts(0, { search: "" });
  };

  const handleRetry = () => {
    if (summaryError || !summary) {
      void loadSummary();
    }
    void loadAccounts(currentPage);
  };

  const handleToggleFreeze = async (account, shouldFreeze) => {
    const actionLabel = shouldFreeze ? "freeze" : "unfreeze";
    const confirmationMessage = shouldFreeze
      ? `Freeze account ${account.accountNumber} (${account.customerName})? Frozen accounts cannot deposit, withdraw, or transfer.`
      : `Unfreeze account ${account.accountNumber} (${account.customerName}) and restore it to ACTIVE status?`;

    if (!window.confirm(confirmationMessage)) {
      return;
    }

    setMessage("");
    setActionError("");
    setProcessingId(account.accountId);

    const endpoint = `/admin/accounts/${account.accountId}/${actionLabel}`;
    try {
      const updatedAccount = shouldFreeze
        ? await freezeAccount(account.accountId)
        : await unfreezeAccount(account.accountId);

      setMessage(
        shouldFreeze
          ? `Account ${updatedAccount.accountNumber} has been frozen.`
          : `Account ${updatedAccount.accountNumber} has been unfrozen and restored to ACTIVE.`
      );

      if (statusFilter !== "ALL" && statusFilter !== updatedAccount.status) {
        await Promise.all([loadSummary(), loadAccounts(currentPage)]);
      } else {
        setAccountsPage((prev) =>
          prev
            ? {
                ...prev,
                content: prev.content.map((item) =>
                  item.accountId === updatedAccount.accountId ? updatedAccount : item
                ),
              }
            : prev
        );
        void loadSummary();
      }
    } catch (err) {
      setActionError(formatApiError(err, endpoint));
      handleAuthError(err);
    } finally {
      setProcessingId(null);
    }
  };

  const accounts = accountsPage?.content || [];
  const pagination = getPaginationSummary(accountsPage, pageSize);

  const summaryValue = (value) =>
    summaryLoading ? "Loading..." : summaryError ? "Unavailable" : value;

  return (
    <div className="accounts-page">
      <header className="accounts-page-header">
        <div>
          <h1>All Bank Accounts</h1>
          <p>Monitor and manage customer bank accounts.</p>
        </div>
        <div className="accounts-header-icon">
          <Wallet size={25} />
        </div>
      </header>

      {message && <div className="customer-alert success">{message}</div>}
      {(error || summaryError || actionError) && (
        <div className="customer-alert error admin-alert-with-action" role="alert">
          <span>{error || summaryError || actionError}</span>
          {(error || summaryError) && (
            <button
              type="button"
              className="admin-retry-button"
              onClick={handleRetry}
              disabled={loading || summaryLoading}
            >
              Retry
            </button>
          )}
        </div>
      )}

      <section className="accounts-stats">
        <div className="account-stat-card">
          <Wallet size={23} />
          <div>
            <span>Total Accounts</span>
            <strong>{summaryValue(summary?.totalAccounts ?? 0)}</strong>
          </div>
        </div>
        <div className="account-stat-card">
          <CircleDollarSign size={23} />
          <div>
            <span>Total Account Balance</span>
            <strong>
              {summaryValue(
                `₹${Number(summary?.totalBalance || 0).toLocaleString("en-IN")}`
              )}
            </strong>
          </div>
        </div>
        <div className="account-stat-card">
          <CreditCard size={23} />
          <div>
            <span>Active Accounts</span>
            <strong>{summaryValue(summary?.activeAccounts ?? 0)}</strong>
          </div>
        </div>
        <div className="account-stat-card">
          <Lock size={23} />
          <div>
            <span>Frozen Accounts</span>
            <strong>{summaryValue(summary?.frozenAccounts ?? 0)}</strong>
          </div>
        </div>
      </section>

      <section className="admin-panel accounts-table-panel">
        <div className="accounts-toolbar">
          <div>
            <h3>Account Directory</h3>
            <p>View account details, balances, and manage freeze status.</p>
          </div>
          <form className="account-search" onSubmit={handleSearchSubmit}>
            <Search size={18} />
            <input
              placeholder="Search account or customer..."
              value={searchInput}
              onChange={(event) => setSearchInput(event.target.value)}
            />
            {searchInput && (
              <button
                type="button"
                className="admin-clear-icon"
                aria-label="Clear account search"
                onClick={handleClearSearch}
              >
                <X size={15} />
              </button>
            )}
          </form>
        </div>

        <div className="account-filter">
          {["ALL", "ACTIVE", "FROZEN", "INACTIVE"].map((status) => (
            <button
              key={status}
              className={statusFilter === status ? "selected" : ""}
              onClick={() => handleStatusChange(status)}
              type="button"
              disabled={loading}
            >
              {status === "ALL" ? "All Accounts" : status}
            </button>
          ))}

          <select
            className="account-filter-select"
            aria-label="Sort accounts"
            value={sortOption}
            onChange={handleSortChange}
            disabled={loading}
          >
            {SORT_OPTIONS.map((option) => (
              <option key={option.value} value={option.value}>
                {option.label}
              </option>
            ))}
          </select>

          <select
            className="account-filter-select"
            aria-label="Accounts per page"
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
            Loading accounts...
          </div>
        ) : error ? (
          <div className="no-applications admin-error-state" role="alert">
            <span>Account records are unavailable.</span>
            <button
              type="button"
              className="admin-retry-button"
              onClick={handleRetry}
            >
              Retry
            </button>
          </div>
        ) : accounts.length === 0 ? (
          pagination.isOutOfRange ? (
            <div className="no-applications admin-error-state">
              <span>No accounts on page {pagination.currentPage + 1}.</span>
              <button
                type="button"
                className="admin-retry-button"
                onClick={() => loadAccounts(0)}
              >
                Go to page 1
              </button>
            </div>
          ) : (
            <div className="no-applications">No matching accounts found.</div>
          )
        ) : (
          <>
            <p className="customer-history-result-count">
              Showing {pagination.startItem}–{pagination.endItem} of{" "}
              {pagination.totalElements} account(s)
            </p>
            <div className="accounts-list">
              {accounts.map((account) => {
                const isProcessing = processingId === account.accountId;
                return (
                  <article className="account-card" key={account.accountId}>
                    <div className="account-card-top">
                      <div className="account-avatar">
                        <Wallet size={22} />
                      </div>
                      <div className="account-main-details">
                        <h4>{account.customerName}</h4>
                        <span>ACC-{account.accountId}</span>
                      </div>
                      <span className={`account-status ${account.status.toLowerCase()}`}>
                        {account.status}
                      </span>
                    </div>
                    <div className="account-details-grid">
                      <div>
                        <CreditCard size={16} />
                        Account No: {account.accountNumber}
                      </div>
                      <div>
                        <UserRound size={16} />
                        {account.accountType} Account
                      </div>
                      <div>
                        <CircleDollarSign size={16} />
                        Balance: ₹{Number(account.balance).toLocaleString("en-IN")}
                      </div>
                      <div>
                        Opened:{" "}
                        {account.createdAt
                          ? new Date(account.createdAt).toLocaleDateString()
                          : "Not available"}
                      </div>
                    </div>
                    {(account.status === "ACTIVE" || account.status === "FROZEN") && (
                      <div className="account-actions">
                        {account.status === "ACTIVE" ? (
                          <button
                            type="button"
                            className="freeze-button"
                            disabled={processingId !== null}
                            onClick={() => handleToggleFreeze(account, true)}
                          >
                            <Lock size={15} />
                            {isProcessing ? "Freezing..." : "Freeze Account"}
                          </button>
                        ) : (
                          <button
                            type="button"
                            className="unfreeze-button"
                            disabled={processingId !== null}
                            onClick={() => handleToggleFreeze(account, false)}
                          >
                            <Unlock size={15} />
                            {isProcessing ? "Unfreezing..." : "Unfreeze Account"}
                          </button>
                        )}
                      </div>
                    )}
                  </article>
                );
              })}
            </div>
            <PaginationBar
              pageData={accountsPage}
              pageSize={pageSize}
              loading={loading}
              onPageChange={(nextPage) => loadAccounts(nextPage)}
            />
          </>
        )}
      </section>
    </div>
  );
}

export default AllAccounts;
