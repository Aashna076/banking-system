import { useCallback, useEffect, useRef, useState } from "react";
import {
  AlertTriangle,
  BarChart3,
  CalendarRange,
  Filter,
  History,
  RefreshCw,
  Search,
  SlidersHorizontal,
  Trophy,
  UserRound,
  X,
} from "lucide-react";
import { useNavigate } from "react-router-dom";
import AdminLayout from "../../components/AdminLayout";
import PaginationBar from "../../components/PaginationBar";
import {
  formatApiError,
  getAccountsAboveThresholdReport,
  getAdminReportCustomerTransactions,
  getDailyTransactionSummaryReport,
  getFailedTransactionsReport,
  getTopAccountsReport,
  logoutUser,
  searchAdminReportCustomers,
} from "../../services/api";
import {
  DEFAULT_PAGE_SIZE,
  getPaginationSummary,
  PAGE_SIZE_OPTIONS,
} from "../../utils/pagination";
import {
  applyCustomerHistoryError,
  applyCustomerHistorySuccess,
  applyCustomerSearchError,
  applyCustomerSearchSuccess,
  beginCustomerHistoryLoadState,
  beginCustomerSearchState,
  beginSelectCustomerState,
  clearCustomerSearchState,
  createInitialCustomerReportState,
  getDefaultDateRange,
  isCustomerEmailOnlyMatch,
  isPaginatedReportResponse,
  MAX_THRESHOLD_VALUE,
  normalizeReportPageSize,
  validateDateRange,
  validateThresholdInput,
} from "../../utils/reports";

const REPORT_TABS = [
  { id: "top-accounts", label: "Top 10 Accounts", icon: Trophy },
  { id: "failed-transactions", label: "Failed & Rejected", icon: AlertTriangle },
  { id: "daily-summary", label: "Daily Summary", icon: CalendarRange },
  { id: "above-threshold", label: "Above Threshold (N)", icon: SlidersHorizontal },
  { id: "customer-history", label: "Customer History", icon: History },
];

function formatCurrency(value) {
  const numeric = Number(value || 0);
  return `₹${(Number.isFinite(numeric) ? numeric : 0).toLocaleString("en-IN", {
    minimumFractionDigits: 2,
    maximumFractionDigits: 2,
  })}`;
}

function Reports() {
  const navigate = useNavigate();
  const mountedRef = useRef(true);

  const [activeTab, setActiveTab] = useState("top-accounts");

  // Each report maintains an incrementing request ID ref so slower out-of-order
  // HTTP responses cannot overwrite newer pagination or filter state.
  // Report 1: Top 10 accounts
  const topReqRef = useRef(0);
  const [topAccounts, setTopAccounts] = useState([]);
  const [topLoading, setTopLoading] = useState(true);
  const [topError, setTopError] = useState("");

  // Report 2: Failed & Rejected grouped by reason (server-paginated)
  const failedReqRef = useRef(0);
  const [failedPageData, setFailedPageData] = useState(null);
  const [failedPage, setFailedPage] = useState(0);
  const [failedPageSize, setFailedPageSize] = useState(DEFAULT_PAGE_SIZE);
  const [failedLoading, setFailedLoading] = useState(false);
  const [failedError, setFailedError] = useState("");
  const failedLoadedRef = useRef(false);

  // Report 3: Daily transaction summary (server-paginated)
  const dailyReqRef = useRef(0);
  const defaultRange = getDefaultDateRange();
  const [startDateInput, setStartDateInput] = useState(defaultRange.startDate);
  const [endDateInput, setEndDateInput] = useState(defaultRange.endDate);
  const [dailyTypeInput, setDailyTypeInput] = useState("ALL");
  // Track applied filter values separately from draft inputs so clicking Next/Previous
  // preserves the active query parameters until the user explicitly clicks Generate Report.
  const [appliedDailyParams, setAppliedDailyParams] = useState({
    startDate: defaultRange.startDate,
    endDate: defaultRange.endDate,
    type: "ALL",
  });
  const [dailyValidationError, setDailyValidationError] = useState("");
  const [dailyPageData, setDailyPageData] = useState(null);
  const [dailyPage, setDailyPage] = useState(0);
  const [dailyPageSize, setDailyPageSize] = useState(DEFAULT_PAGE_SIZE);
  const [dailyLoading, setDailyLoading] = useState(false);
  const [dailyError, setDailyError] = useState("");
  const dailyLoadedRef = useRef(false);

  // Report 4: Accounts above N transactions (server-paginated)
  const thresholdReqRef = useRef(0);
  const [thresholdInput, setThresholdInput] = useState("10");
  const [appliedThreshold, setAppliedThreshold] = useState(10);
  const [thresholdValidationError, setThresholdValidationError] = useState("");
  const [thresholdPageData, setThresholdPageData] = useState(null);
  const [thresholdPage, setThresholdPage] = useState(0);
  const [thresholdPageSize, setThresholdPageSize] = useState(DEFAULT_PAGE_SIZE);
  const [thresholdLoading, setThresholdLoading] = useState(false);
  const [thresholdError, setThresholdError] = useState("");
  const thresholdLoadedRef = useRef(false);

  // Report 5: Selected customer transaction history (centralized session state prevents stale results)
  const initialCustomerState = createInitialCustomerReportState(DEFAULT_PAGE_SIZE);
  const customerStateRef = useRef(initialCustomerState);
  const [customerState, setCustomerState] = useState(initialCustomerState);
  const customerSearchLoadedRef = useRef(false);

  const commitCustomerState = useCallback((updater) => {
    const nextState =
      typeof updater === "function"
        ? updater(customerStateRef.current)
        : updater;
    customerStateRef.current = nextState;
    setCustomerState(nextState);
    return nextState;
  }, []);

  useEffect(() => {
    mountedRef.current = true;
    return () => {
      mountedRef.current = false;
    };
  }, []);

  const handleAuthError = useCallback(
    (err) => {
      if (err?.status === 401) {
        logoutUser();
        navigate("/login", { replace: true });
      }
    },
    [navigate]
  );

  const loadTopAccounts = useCallback(async () => {
    const reqId = ++topReqRef.current;
    setTopLoading(true);
    setTopError("");
    try {
      const data = await getTopAccountsReport(10);
      if (!mountedRef.current || reqId !== topReqRef.current) {
        return;
      }
      if (!Array.isArray(data)) {
        throw new Error("Unexpected response format from /admin/reports/top-accounts.");
      }
      setTopAccounts(data);
    } catch (err) {
      if (!mountedRef.current || reqId !== topReqRef.current) {
        return;
      }
      setTopAccounts([]);
      setTopError(formatApiError(err, "/admin/reports/top-accounts"));
      handleAuthError(err);
    } finally {
      if (mountedRef.current && reqId === topReqRef.current) {
        setTopLoading(false);
      }
    }
  }, [handleAuthError]);

  const loadFailedTransactions = useCallback(
    async (page = failedPage, size = failedPageSize) => {
      const reqId = ++failedReqRef.current;
      const targetPage = Math.max(0, page);
      setFailedLoading(true);
      setFailedError("");
      try {
        const data = await getFailedTransactionsReport({
          page: targetPage,
          size,
        });
        if (!mountedRef.current || reqId !== failedReqRef.current) {
          return;
        }
        if (!isPaginatedReportResponse(data)) {
          throw new Error(
            "Unexpected response format from /admin/reports/failed-transactions. Please verify the backend server is up to date."
          );
        }
        failedLoadedRef.current = true;
        setFailedPageData(data);
        setFailedPage(targetPage);
      } catch (err) {
        if (!mountedRef.current || reqId !== failedReqRef.current) {
          return;
        }
        setFailedPageData(null);
        setFailedError(
          formatApiError(err, "/admin/reports/failed-transactions")
        );
        handleAuthError(err);
      } finally {
        if (mountedRef.current && reqId === failedReqRef.current) {
          setFailedLoading(false);
        }
      }
    },
    [failedPage, failedPageSize, handleAuthError]
  );

  const loadDailySummary = useCallback(
    async (
      page = dailyPage,
      {
        startDate = appliedDailyParams.startDate,
        endDate = appliedDailyParams.endDate,
        type = appliedDailyParams.type,
        size = dailyPageSize,
      } = {}
    ) => {
      const validationMessage = validateDateRange(startDate, endDate);
      if (validationMessage) {
        setDailyValidationError(validationMessage);
        return;
      }
      setDailyValidationError("");
      const reqId = ++dailyReqRef.current;
      const targetPage = Math.max(0, page);
      setDailyLoading(true);
      setDailyError("");
      try {
        const data = await getDailyTransactionSummaryReport({
          startDate,
          endDate,
          type,
          page: targetPage,
          size,
        });
        if (!mountedRef.current || reqId !== dailyReqRef.current) {
          return;
        }
        if (!isPaginatedReportResponse(data)) {
          throw new Error(
            "Unexpected response format from /admin/reports/daily-transaction-summary. Please verify the backend server is up to date."
          );
        }
        dailyLoadedRef.current = true;
        setAppliedDailyParams({ startDate, endDate, type });
        setDailyPageData(data);
        setDailyPage(targetPage);
      } catch (err) {
        if (!mountedRef.current || reqId !== dailyReqRef.current) {
          return;
        }
        setDailyPageData(null);
        setDailyError(
          formatApiError(err, "/admin/reports/daily-transaction-summary")
        );
        handleAuthError(err);
      } finally {
        if (mountedRef.current && reqId === dailyReqRef.current) {
          setDailyLoading(false);
        }
      }
    },
    [appliedDailyParams, dailyPage, dailyPageSize, handleAuthError]
  );

  const loadThresholdReport = useCallback(
    async (
      page = thresholdPage,
      {
        rawThreshold = appliedThreshold,
        size = thresholdPageSize,
      } = {}
    ) => {
      const validationMessage = validateThresholdInput(rawThreshold);
      if (validationMessage) {
        setThresholdValidationError(validationMessage);
        return;
      }
      setThresholdValidationError("");
      const numericThreshold = Number(String(rawThreshold).trim());
      const reqId = ++thresholdReqRef.current;
      const targetPage = Math.max(0, page);
      setThresholdLoading(true);
      setThresholdError("");
      try {
        const data = await getAccountsAboveThresholdReport({
          minTransactions: numericThreshold,
          page: targetPage,
          size,
        });
        if (!mountedRef.current || reqId !== thresholdReqRef.current) {
          return;
        }
        if (!isPaginatedReportResponse(data)) {
          throw new Error(
            "Unexpected response format from /admin/reports/accounts-above-threshold. Please verify the backend server is up to date."
          );
        }
        thresholdLoadedRef.current = true;
        setAppliedThreshold(numericThreshold);
        setThresholdPageData(data);
        setThresholdPage(targetPage);
      } catch (err) {
        if (!mountedRef.current || reqId !== thresholdReqRef.current) {
          return;
        }
        setThresholdPageData(null);
        setThresholdError(
          formatApiError(err, "/admin/reports/accounts-above-threshold")
        );
        handleAuthError(err);
      } finally {
        if (mountedRef.current && reqId === thresholdReqRef.current) {
          setThresholdLoading(false);
        }
      }
    },
    [appliedThreshold, handleAuthError, thresholdPage, thresholdPageSize]
  );

  const loadCustomerSearch = useCallback(
    async (rawQuery = customerStateRef.current.searchInput) => {
      const normalizedQuery = String(rawQuery ?? "").trim();
      const beganState = commitCustomerState((prev) =>
        beginCustomerSearchState(prev, rawQuery)
      );
      const reqId = beganState.searchReqId;
      try {
        const data = await searchAdminReportCustomers(normalizedQuery, 20);
        if (
          !mountedRef.current ||
          reqId !== customerStateRef.current.searchReqId
        ) {
          return;
        }
        customerSearchLoadedRef.current = true;
        commitCustomerState((prev) =>
          applyCustomerSearchSuccess(
            prev,
            reqId,
            Array.isArray(data) ? data : []
          )
        );
      } catch (err) {
        if (
          !mountedRef.current ||
          reqId !== customerStateRef.current.searchReqId
        ) {
          return;
        }
        customerSearchLoadedRef.current = true;
        commitCustomerState((prev) =>
          applyCustomerSearchError(
            prev,
            reqId,
            formatApiError(err, "/admin/reports/customers/search")
          )
        );
        handleAuthError(err);
      }
    },
    [commitCustomerState, handleAuthError]
  );

  const loadCustomerTransactions = useCallback(
    async (customerId, page = customerStateRef.current.historyPage, overrides = {}) => {
      if (!customerId) {
        return;
      }
      const snapshot = customerStateRef.current;
      const type = overrides.type ?? snapshot.historyTypeFilter;
      const status = overrides.status ?? snapshot.historyStatusFilter;
      const reference = overrides.reference ?? snapshot.historyAppliedReference;
      const sortDir = overrides.sortDir ?? snapshot.historySortDir;
      const size = overrides.size ?? snapshot.historyPageSize;
      const targetPage = Math.max(0, page);

      const beganState = commitCustomerState((prev) =>
        beginCustomerHistoryLoadState(prev)
      );
      const reqId = beganState.historyReqId;
      try {
        const data = await getAdminReportCustomerTransactions(customerId, {
          page: targetPage,
          size,
          type,
          status,
          reference,
          sortDir,
        });
        if (
          !mountedRef.current ||
          reqId !== customerStateRef.current.historyReqId
        ) {
          return;
        }
        if (!isPaginatedReportResponse(data)) {
          throw new Error(
            `Unexpected response format from /admin/reports/customers/${customerId}/transactions.`
          );
        }
        commitCustomerState((prev) =>
          applyCustomerHistorySuccess(prev, reqId, targetPage, data)
        );
      } catch (err) {
        if (
          !mountedRef.current ||
          reqId !== customerStateRef.current.historyReqId
        ) {
          return;
        }
        commitCustomerState((prev) =>
          applyCustomerHistoryError(
            prev,
            reqId,
            formatApiError(
              err,
              `/admin/reports/customers/${customerId}/transactions`
            )
          )
        );
        handleAuthError(err);
      }
    },
    [commitCustomerState, handleAuthError]
  );

  useEffect(() => {
    const reqId = ++topReqRef.current;
    getTopAccountsReport(10)
      .then((data) => {
        if (mountedRef.current && reqId === topReqRef.current) {
          if (!Array.isArray(data)) {
            setTopAccounts([]);
            setTopError(
              "Unexpected response format from /admin/reports/top-accounts. Please verify the backend server is up to date."
            );
            return;
          }
          setTopAccounts(data);
          setTopError("");
        }
      })
      .catch((err) => {
        if (mountedRef.current && reqId === topReqRef.current) {
          setTopAccounts([]);
          setTopError(formatApiError(err, "/admin/reports/top-accounts"));
          handleAuthError(err);
        }
      })
      .finally(() => {
        if (mountedRef.current && reqId === topReqRef.current) {
          setTopLoading(false);
        }
      });
  }, [handleAuthError]);

  const handleSelectTab = (tabId) => {
    setActiveTab(tabId);
    if (tabId === "failed-transactions" && !failedLoadedRef.current) {
      void loadFailedTransactions(0, failedPageSize);
    } else if (tabId === "daily-summary" && !dailyLoadedRef.current) {
      void loadDailySummary(0, {
        startDate: startDateInput,
        endDate: endDateInput,
        type: dailyTypeInput,
        size: dailyPageSize,
      });
    } else if (tabId === "above-threshold" && !thresholdLoadedRef.current) {
      void loadThresholdReport(0, {
        rawThreshold: thresholdInput,
        size: thresholdPageSize,
      });
    } else if (tabId === "customer-history" && !customerSearchLoadedRef.current) {
      void loadCustomerSearch("");
    }
  };

  const handleFailedPageSizeChange = (event) => {
    const nextSize = normalizeReportPageSize(event.target.value, DEFAULT_PAGE_SIZE);
    setFailedPageSize(nextSize);
    void loadFailedTransactions(0, nextSize);
  };

  const handleDailySubmit = (event) => {
    event.preventDefault();
    void loadDailySummary(0, {
      startDate: startDateInput,
      endDate: endDateInput,
      type: dailyTypeInput,
      size: dailyPageSize,
    });
  };

  const handleDailyTypeChange = (event) => {
    const nextType = event.target.value;
    setDailyTypeInput(nextType);
    void loadDailySummary(0, {
      startDate: startDateInput,
      endDate: endDateInput,
      type: nextType,
      size: dailyPageSize,
    });
  };

  const handleDailyPageSizeChange = (event) => {
    const nextSize = normalizeReportPageSize(event.target.value, DEFAULT_PAGE_SIZE);
    setDailyPageSize(nextSize);
    void loadDailySummary(0, {
      ...appliedDailyParams,
      size: nextSize,
    });
  };

  const handleDailyReset = () => {
    const resetRange = getDefaultDateRange();
    setStartDateInput(resetRange.startDate);
    setEndDateInput(resetRange.endDate);
    setDailyTypeInput("ALL");
    void loadDailySummary(0, {
      startDate: resetRange.startDate,
      endDate: resetRange.endDate,
      type: "ALL",
      size: dailyPageSize,
    });
  };

  const handleThresholdSubmit = (event) => {
    event.preventDefault();
    void loadThresholdReport(0, {
      rawThreshold: thresholdInput,
      size: thresholdPageSize,
    });
  };

  const handleThresholdPageSizeChange = (event) => {
    const nextSize = normalizeReportPageSize(event.target.value, DEFAULT_PAGE_SIZE);
    setThresholdPageSize(nextSize);
    void loadThresholdReport(0, {
      rawThreshold: appliedThreshold,
      size: nextSize,
    });
  };

  const handleCustomerSearchSubmit = (event) => {
    event.preventDefault();
    void loadCustomerSearch(customerStateRef.current.searchInput);
  };

  const handleClearCustomerSearch = () => {
    customerSearchLoadedRef.current = false;
    commitCustomerState((prev) => clearCustomerSearchState(prev));
  };

  const handleSelectCustomer = (customer) => {
    const currentPageSize = customerStateRef.current.historyPageSize;
    commitCustomerState((prev) => beginSelectCustomerState(prev, customer));
    void loadCustomerTransactions(customer.customerId, 0, {
      type: "ALL",
      status: "ALL",
      reference: "",
      sortDir: "DESC",
      size: currentPageSize,
    });
  };

  const handleHistoryTypeChange = (event) => {
    const nextType = event.target.value;
    const activeCustomer = customerStateRef.current.selectedCustomer;
    commitCustomerState((prev) => ({
      ...prev,
      historyTypeFilter: nextType,
    }));
    if (activeCustomer) {
      void loadCustomerTransactions(activeCustomer.customerId, 0, {
        type: nextType,
      });
    }
  };

  const handleHistoryStatusChange = (event) => {
    const nextStatus = event.target.value;
    const activeCustomer = customerStateRef.current.selectedCustomer;
    commitCustomerState((prev) => ({
      ...prev,
      historyStatusFilter: nextStatus,
    }));
    if (activeCustomer) {
      void loadCustomerTransactions(activeCustomer.customerId, 0, {
        status: nextStatus,
      });
    }
  };

  const handleHistorySortChange = (event) => {
    const nextDir = event.target.value;
    const activeCustomer = customerStateRef.current.selectedCustomer;
    commitCustomerState((prev) => ({
      ...prev,
      historySortDir: nextDir,
    }));
    if (activeCustomer) {
      void loadCustomerTransactions(activeCustomer.customerId, 0, {
        sortDir: nextDir,
      });
    }
  };

  const handleHistoryPageSizeChange = (event) => {
    const nextSize = normalizeReportPageSize(event.target.value, DEFAULT_PAGE_SIZE);
    const activeCustomer = customerStateRef.current.selectedCustomer;
    commitCustomerState((prev) => ({
      ...prev,
      historyPageSize: nextSize,
    }));
    if (activeCustomer) {
      void loadCustomerTransactions(activeCustomer.customerId, 0, {
        size: nextSize,
      });
    }
  };

  const handleHistoryReferenceSubmit = (event) => {
    event.preventDefault();
    const nextReference = customerStateRef.current.historyReferenceInput.trim();
    const activeCustomer = customerStateRef.current.selectedCustomer;
    commitCustomerState((prev) => ({
      ...prev,
      historyAppliedReference: nextReference,
    }));
    if (activeCustomer) {
      void loadCustomerTransactions(activeCustomer.customerId, 0, {
        reference: nextReference,
      });
    }
  };

  const handleHistoryResetFilters = () => {
    const activeCustomer = customerStateRef.current.selectedCustomer;
    commitCustomerState((prev) => ({
      ...prev,
      historyTypeFilter: "ALL",
      historyStatusFilter: "ALL",
      historyReferenceInput: "",
      historyAppliedReference: "",
      historySortDir: "DESC",
      historyPageSize: DEFAULT_PAGE_SIZE,
    }));
    if (activeCustomer) {
      void loadCustomerTransactions(activeCustomer.customerId, 0, {
        type: "ALL",
        status: "ALL",
        reference: "",
        sortDir: "DESC",
        size: DEFAULT_PAGE_SIZE,
      });
    }
  };

  // Aggregated display metrics derived from returned paginated report slices
  const failedReport = failedPageData?.content || [];
  const failedPagination = getPaginationSummary(failedPageData, failedPageSize);
  const failedPageCountSum = failedReport.reduce(
    (sum, item) => sum + Number(item.transactionCount || 0),
    0
  );
  const failedPageAmountSum = failedReport.reduce(
    (sum, item) => sum + Number(item.totalAmount || 0),
    0
  );
  const rejectedPageCount = failedReport
    .filter((item) => item.status === "REJECTED")
    .reduce((sum, item) => sum + Number(item.transactionCount || 0), 0);
  const processingPageFailureCount = failedReport
    .filter((item) => item.status === "FAILED")
    .reduce((sum, item) => sum + Number(item.transactionCount || 0), 0);

  const dailyRows = dailyPageData?.content || [];
  const dailyPagination = getPaginationSummary(dailyPageData, dailyPageSize);
  const dailyPageCountSum = dailyRows.reduce(
    (sum, item) => sum + Number(item.transactionCount || 0),
    0
  );
  const dailyPageAmountSum = dailyRows.reduce(
    (sum, item) => sum + Number(item.totalAmount || 0),
    0
  );

  const thresholdRows = thresholdPageData?.content || [];
  const thresholdPagination = getPaginationSummary(
    thresholdPageData,
    thresholdPageSize
  );

  const {
    searchInput: customerSearchInput,
    appliedSearchQuery,
    customerResults,
    customerSearchLoading,
    customerSearchError,
    hasSearched: hasCustomerSearched,
    selectedCustomer,
    historyTypeFilter,
    historyStatusFilter,
    historyReferenceInput,
    historySortDir,
    historyPageSize,
    historyPage,
    historyPageData,
    historyLoading,
    historyError,
  } = customerState;

  const historyRows = historyPageData?.content || [];
  const historyPagination = getPaginationSummary(historyPageData, historyPageSize);

  return (
    <AdminLayout
      activePath="/admin/reports"
      title="SQL Analytical Reports"
      subtitle="Read-only operational reports backed by banking_system."
      headerActions={
        <div className="reports-header-badge" title="Read-Only Analytics">
          <BarChart3 size={19} />
        </div>
      }
    >
      <div className="reports-tabs" role="tablist" aria-label="Assignment SQL Reports">
        {REPORT_TABS.map((tab) => {
          const Icon = tab.icon;
          const isActive = activeTab === tab.id;
          return (
            <button
              key={tab.id}
              type="button"
              role="tab"
              aria-selected={isActive}
              className={`reports-tab-button ${isActive ? "active" : ""}`}
              onClick={() => handleSelectTab(tab.id)}
            >
              <Icon size={16} />
              <span>{tab.label}</span>
            </button>
          );
        })}
      </div>

      {/* REPORT 1: TOP 10 ACCOUNTS */}
      {activeTab === "top-accounts" && (
        <section className="admin-panel reports-section" aria-label="Report 1: Top 10 Accounts">
          <div className="reports-section-header">
            <div>
              <h2>Report 1 — Top 10 Accounts by Transaction Volume</h2>
              <p>
                Ranks accounts by settled <strong>SUCCESS</strong> transaction count across
                sender and receiver participation. Transfers between distinct accounts count once
                per participating account; self-transfers count once; FAILED, REJECTED, and PENDING
                attempts are excluded.
              </p>
            </div>
            <button
              type="button"
              className="reports-secondary-button"
              onClick={loadTopAccounts}
              disabled={topLoading}
            >
              <RefreshCw size={15} />
              Refresh
            </button>
          </div>

          {topError && (
            <div className="customer-alert error admin-alert-with-action" role="alert">
              <span>{topError}</span>
              <button
                type="button"
                className="admin-retry-button"
                onClick={loadTopAccounts}
                disabled={topLoading}
              >
                Retry
              </button>
            </div>
          )}

          {topLoading ? (
            <div className="no-applications" aria-live="polite">
              Loading Top 10 Accounts report...
            </div>
          ) : topError ? null : topAccounts.length === 0 ? (
            <div className="no-applications">
              No settled transactions recorded yet.
            </div>
          ) : (
            <div className="reports-table-wrap">
              <table className="reports-table">
                <thead>
                  <tr>
                    <th>Rank</th>
                    <th>Account</th>
                    <th>Customer</th>
                    <th>Type</th>
                    <th>Status</th>
                    <th className="numeric">Transaction Count</th>
                    <th className="numeric">Total Amount</th>
                  </tr>
                </thead>
                <tbody>
                  {topAccounts.map((row) => (
                    <tr key={row.accountId}>
                      <td>
                        <span className="reports-rank-pill">#{row.rank}</span>
                      </td>
                      <td>
                        <strong>{row.accountNumber}</strong>
                        <span className="reports-subtext">ACC-{row.accountId}</span>
                      </td>
                      <td>{row.customerName || "—"}</td>
                      <td>{row.accountType}</td>
                      <td>
                        <span
                          className={`account-status ${(row.accountStatus || "active").toLowerCase()}`}
                        >
                          {row.accountStatus}
                        </span>
                      </td>
                      <td className="numeric">
                        {Number(row.transactionCount).toLocaleString("en-IN")}
                      </td>
                      <td className="numeric">{formatCurrency(row.totalAmount)}</td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
          )}
        </section>
      )}

      {/* REPORT 2: FAILED & REJECTED TRANSACTIONS GROUPED BY REASON */}
      {activeTab === "failed-transactions" && (
        <section
          className="admin-panel reports-section"
          aria-label="Report 2: Failed Transactions Grouped by Reason"
        >
          <div className="reports-section-header">
            <div>
              <h2>Report 2 — Failed &amp; Rejected Transactions Grouped by Reason</h2>
              <p>
                Groups canonical <strong>FAILED</strong> and <strong>REJECTED</strong>{" "}
                transactions by status, error category, and reason. Joins{" "}
                <code>failed_transactions</code> 1:1 without multiplying audit-log rows.
              </p>
            </div>
            <div className="reports-filter-actions">
              <select
                className="account-filter-select"
                aria-label="Failed report rows per page"
                value={failedPageSize}
                onChange={handleFailedPageSizeChange}
                disabled={failedLoading}
              >
                {PAGE_SIZE_OPTIONS.map((option) => (
                  <option key={option} value={option}>
                    {option} / page
                  </option>
                ))}
              </select>
              <button
                type="button"
                className="reports-secondary-button"
                onClick={() => loadFailedTransactions(failedPage, failedPageSize)}
                disabled={failedLoading}
              >
                <RefreshCw size={15} />
                Refresh
              </button>
            </div>
          </div>

          <div className="reports-kpi-grid">
            <div className="reports-kpi-card">
              <span>Distinct Reason Groups</span>
              <strong>
                {failedLoading
                  ? "Loading..."
                  : failedPagination.totalElements.toLocaleString("en-IN")}
              </strong>
            </div>
            <div className="reports-kpi-card">
              <span>Page Transactions</span>
              <strong>
                {failedLoading ? "Loading..." : failedPageCountSum.toLocaleString("en-IN")}
              </strong>
            </div>
            <div className="reports-kpi-card">
              <span>Page FAILED / REJECTED</span>
              <strong>
                {failedLoading
                  ? "Loading..."
                  : `${processingPageFailureCount.toLocaleString("en-IN")} / ${rejectedPageCount.toLocaleString("en-IN")}`}
              </strong>
            </div>
            <div className="reports-kpi-card">
              <span>Page Unsettled Amount</span>
              <strong>
                {failedLoading ? "Loading..." : formatCurrency(failedPageAmountSum)}
              </strong>
            </div>
          </div>

          {failedError && (
            <div className="customer-alert error admin-alert-with-action" role="alert">
              <span>{failedError}</span>
              <button
                type="button"
                className="admin-retry-button"
                onClick={() => loadFailedTransactions(failedPage, failedPageSize)}
                disabled={failedLoading}
              >
                Retry
              </button>
            </div>
          )}

          {failedLoading ? (
            <div className="no-applications" aria-live="polite">
              Loading failed and rejected transaction breakdown...
            </div>
          ) : failedError ? null : failedReport.length === 0 ? (
            failedPagination.isOutOfRange ? (
              <div className="no-applications admin-error-state">
                <span>
                  No reason groups on page {failedPagination.currentPage + 1}.
                </span>
                <button
                  type="button"
                  className="admin-retry-button"
                  onClick={() => loadFailedTransactions(0, failedPageSize)}
                >
                  Go to page 1
                </button>
              </div>
            ) : (
              <div className="no-applications">
                No failed or rejected transactions recorded.
              </div>
            )
          ) : (
            <>
              <p className="customer-history-result-count">
                Showing {failedPagination.startItem}–{failedPagination.endItem} of{" "}
                {failedPagination.totalElements.toLocaleString("en-IN")} reason group(s)
              </p>
              <div className="reports-table-wrap">
                <table className="reports-table">
                  <thead>
                    <tr>
                      <th>Status</th>
                      <th>Error Category</th>
                      <th>Failure / Rejection Reason</th>
                      <th className="numeric">Transaction Count</th>
                      <th className="numeric">Total Amount</th>
                    </tr>
                  </thead>
                  <tbody>
                    {failedReport.map((row, index) => (
                      <tr
                        key={`${row.status}-${row.errorCategory}-${row.failureReason}-${index}`}
                      >
                        <td>
                          <span
                            className={`transaction-status ${(row.status || "failed").toLowerCase()}`}
                          >
                            {row.status}
                          </span>
                        </td>
                        <td>{row.errorCategory}</td>
                        <td>{row.failureReason}</td>
                        <td className="numeric">
                          {Number(row.transactionCount).toLocaleString("en-IN")}
                        </td>
                        <td className="numeric">{formatCurrency(row.totalAmount)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <PaginationBar
                pageData={failedPageData}
                pageSize={failedPageSize}
                loading={failedLoading}
                onPageChange={(nextPage) =>
                  loadFailedTransactions(nextPage, failedPageSize)
                }
              />
            </>
          )}
        </section>
      )}

      {/* REPORT 3: DAILY TRANSACTION AMOUNT BY TYPE */}
      {activeTab === "daily-summary" && (
        <section
          className="admin-panel reports-section"
          aria-label="Report 3: Daily Transaction Amount by Type"
        >
          <div className="reports-section-header">
            <div>
              <h2>Report 3 — Daily Transaction Amount by Transaction Type</h2>
              <p>
                Aggregates settled <strong>SUCCESS</strong> transaction count and total amount per
                calendar date and transaction type. Transfers are counted once per transaction row.
              </p>
            </div>
          </div>

          <form className="reports-filter-bar" onSubmit={handleDailySubmit}>
            <label>
              Start Date
              <input
                type="date"
                value={startDateInput}
                onChange={(event) => {
                  setStartDateInput(event.target.value);
                  setDailyValidationError("");
                }}
              />
            </label>
            <label>
              End Date
              <input
                type="date"
                value={endDateInput}
                onChange={(event) => {
                  setEndDateInput(event.target.value);
                  setDailyValidationError("");
                }}
              />
            </label>
            <label>
              Transaction Type
              <select
                value={dailyTypeInput}
                onChange={handleDailyTypeChange}
                disabled={dailyLoading}
              >
                <option value="ALL">All Types</option>
                <option value="DEPOSIT">Deposit</option>
                <option value="WITHDRAWAL">Withdrawal</option>
                <option value="TRANSFER">Transfer</option>
              </select>
            </label>
            <label>
              Rows per page
              <select
                aria-label="Daily summary rows per page"
                value={dailyPageSize}
                onChange={handleDailyPageSizeChange}
                disabled={dailyLoading}
              >
                {PAGE_SIZE_OPTIONS.map((option) => (
                  <option key={option} value={option}>
                    {option} / page
                  </option>
                ))}
              </select>
            </label>
            <div className="reports-filter-actions">
              <button
                type="submit"
                className="reports-primary-button"
                disabled={dailyLoading}
              >
                <Filter size={15} />
                Generate Report
              </button>
              <button
                type="button"
                className="reports-secondary-button"
                onClick={handleDailyReset}
                disabled={dailyLoading}
              >
                Last 30 Days
              </button>
            </div>
          </form>

          {dailyValidationError && (
            <div className="customer-alert error" role="alert">
              {dailyValidationError}
            </div>
          )}

          {dailyError && (
            <div className="customer-alert error admin-alert-with-action" role="alert">
              <span>{dailyError}</span>
              <button
                type="button"
                className="admin-retry-button"
                onClick={() =>
                  loadDailySummary(dailyPage, {
                    ...appliedDailyParams,
                    size: dailyPageSize,
                  })
                }
                disabled={dailyLoading}
              >
                Retry
              </button>
            </div>
          )}

          <div className="reports-kpi-grid three-col">
            <div className="reports-kpi-card">
              <span>Total Date × Type Groups</span>
              <strong>
                {dailyLoading
                  ? "Loading..."
                  : dailyPagination.totalElements.toLocaleString("en-IN")}
              </strong>
            </div>
            <div className="reports-kpi-card">
              <span>Page Settled Count</span>
              <strong>
                {dailyLoading ? "Loading..." : dailyPageCountSum.toLocaleString("en-IN")}
              </strong>
            </div>
            <div className="reports-kpi-card">
              <span>Page Settled Amount</span>
              <strong>
                {dailyLoading ? "Loading..." : formatCurrency(dailyPageAmountSum)}
              </strong>
            </div>
          </div>

          {dailyLoading ? (
            <div className="no-applications" aria-live="polite">
              Loading daily transaction summary...
            </div>
          ) : dailyError ? null : dailyRows.length === 0 ? (
            dailyPagination.isOutOfRange ? (
              <div className="no-applications admin-error-state">
                <span>
                  No daily summary rows on page {dailyPagination.currentPage + 1}.
                </span>
                <button
                  type="button"
                  className="admin-retry-button"
                  onClick={() =>
                    loadDailySummary(0, {
                      ...appliedDailyParams,
                      size: dailyPageSize,
                    })
                  }
                >
                  Go to page 1
                </button>
              </div>
            ) : (
              <div className="no-applications">
                No settled transactions found in the selected date range.
              </div>
            )
          ) : (
            <>
              <p className="customer-history-result-count">
                Showing {dailyPagination.startItem}–{dailyPagination.endItem} of{" "}
                {dailyPagination.totalElements.toLocaleString("en-IN")} group(s)
              </p>
              <div className="reports-table-wrap">
                <table className="reports-table">
                  <thead>
                    <tr>
                      <th>Transaction Date</th>
                      <th>Transaction Type</th>
                      <th className="numeric">Transaction Count</th>
                      <th className="numeric">Total Amount</th>
                    </tr>
                  </thead>
                  <tbody>
                    {dailyRows.map((row) => (
                      <tr key={`${row.transactionDate}-${row.transactionType}`}>
                        <td>{row.transactionDate}</td>
                        <td>
                          <strong>{row.transactionType}</strong>
                        </td>
                        <td className="numeric">
                          {Number(row.transactionCount).toLocaleString("en-IN")}
                        </td>
                        <td className="numeric">{formatCurrency(row.totalAmount)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <PaginationBar
                pageData={dailyPageData}
                pageSize={dailyPageSize}
                loading={dailyLoading}
                onPageChange={(nextPage) =>
                  loadDailySummary(nextPage, {
                    ...appliedDailyParams,
                    size: dailyPageSize,
                  })
                }
              />
            </>
          )}
        </section>
      )}

      {/* REPORT 4: ACCOUNTS WITH MORE THAN N TRANSACTIONS */}
      {activeTab === "above-threshold" && (
        <section
          className="admin-panel reports-section"
          aria-label="Report 4: Accounts With More Than N Transactions"
        >
          <div className="reports-section-header">
            <div>
              <h2>Report 4 — Accounts With More Than N Transactions</h2>
              <p>
                Finds accounts with strictly more than <strong>N</strong> unique transaction
                participations (sender or receiver; self-transfers counted once). Currently showing{" "}
                <strong>count &gt; {appliedThreshold.toLocaleString("en-IN")}</strong>.
              </p>
            </div>
          </div>

          <form className="reports-filter-bar" onSubmit={handleThresholdSubmit}>
            <label>
              Minimum Transactions Threshold (N)
              <input
                type="number"
                min={0}
                max={MAX_THRESHOLD_VALUE}
                step={1}
                value={thresholdInput}
                onChange={(event) => {
                  setThresholdInput(event.target.value);
                  setThresholdValidationError("");
                }}
              />
            </label>
            <label>
              Rows per page
              <select
                aria-label="Threshold report rows per page"
                value={thresholdPageSize}
                onChange={handleThresholdPageSizeChange}
                disabled={thresholdLoading}
              >
                {PAGE_SIZE_OPTIONS.map((option) => (
                  <option key={option} value={option}>
                    {option} / page
                  </option>
                ))}
              </select>
            </label>
            <div className="reports-filter-actions">
              <button
                type="submit"
                className="reports-primary-button"
                disabled={thresholdLoading}
              >
                <SlidersHorizontal size={15} />
                Generate Report
              </button>
            </div>
          </form>

          {thresholdValidationError && (
            <div className="customer-alert error" role="alert">
              {thresholdValidationError}
            </div>
          )}

          {thresholdError && (
            <div className="customer-alert error admin-alert-with-action" role="alert">
              <span>{thresholdError}</span>
              <button
                type="button"
                className="admin-retry-button"
                onClick={() =>
                  loadThresholdReport(thresholdPage, {
                    rawThreshold: appliedThreshold,
                    size: thresholdPageSize,
                  })
                }
                disabled={thresholdLoading}
              >
                Retry
              </button>
            </div>
          )}

          {thresholdLoading ? (
            <div className="no-applications" aria-live="polite">
              Evaluating account transaction thresholds...
            </div>
          ) : thresholdError ? null : thresholdRows.length === 0 ? (
            thresholdPagination.isOutOfRange ? (
              <div className="no-applications admin-error-state">
                <span>
                  No qualifying accounts on page{" "}
                  {thresholdPagination.currentPage + 1}.
                </span>
                <button
                  type="button"
                  className="admin-retry-button"
                  onClick={() =>
                    loadThresholdReport(0, {
                      rawThreshold: appliedThreshold,
                      size: thresholdPageSize,
                    })
                  }
                >
                  Go to page 1
                </button>
              </div>
            ) : (
              <div className="no-applications">
                No accounts have more than{" "}
                {appliedThreshold.toLocaleString("en-IN")} transactions.
              </div>
            )
          ) : (
            <>
              <p className="customer-history-result-count">
                Showing {thresholdPagination.startItem}–
                {thresholdPagination.endItem} of{" "}
                {thresholdPagination.totalElements.toLocaleString("en-IN")}{" "}
                qualifying account(s)
              </p>
              <div className="reports-table-wrap">
                <table className="reports-table">
                  <thead>
                    <tr>
                      <th>Account</th>
                      <th>Customer</th>
                      <th>Account Type</th>
                      <th>Status</th>
                      <th className="numeric">Transaction Count</th>
                      <th className="numeric">Total Amount</th>
                    </tr>
                  </thead>
                  <tbody>
                    {thresholdRows.map((row) => (
                      <tr key={row.accountId}>
                        <td>
                          <strong>{row.accountNumber}</strong>
                          <span className="reports-subtext">ACC-{row.accountId}</span>
                        </td>
                        <td>{row.customerName || "—"}</td>
                        <td>{row.accountType}</td>
                        <td>
                          <span
                            className={`account-status ${(row.accountStatus || "active").toLowerCase()}`}
                          >
                            {row.accountStatus}
                          </span>
                        </td>
                        <td className="numeric">
                          {Number(row.transactionCount).toLocaleString("en-IN")}
                        </td>
                        <td className="numeric">{formatCurrency(row.totalAmount)}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
              <PaginationBar
                pageData={thresholdPageData}
                pageSize={thresholdPageSize}
                loading={thresholdLoading}
                onPageChange={(nextPage) =>
                  loadThresholdReport(nextPage, {
                    rawThreshold: appliedThreshold,
                    size: thresholdPageSize,
                  })
                }
              />
            </>
          )}
        </section>
      )}

      {/* REPORT 5: COMPLETE TRANSACTION HISTORY OF SELECTED CUSTOMER */}
      {activeTab === "customer-history" && (
        <section
          className="admin-panel reports-section"
          aria-label="Report 5: Complete Transaction History of Selected Customer"
        >
          <div className="reports-section-header">
            <div>
              <h2>Report 5 — Complete Transaction History of Selected Customer</h2>
              <p>
                Search for a customer by name, email, or customer ID, then inspect server-paginated
                transaction history following the established customer visibility and self-transfer
                deduplication rules.
              </p>
            </div>
          </div>

          <form
            className="reports-customer-search-form"
            onSubmit={handleCustomerSearchSubmit}
          >
            <div className="reports-search-input-wrap">
              <Search size={17} />
              <input
                type="text"
                aria-label="Search customers for report"
                placeholder="Search customer by name, email, or ID (e.g. CUS-1)..."
                value={customerSearchInput}
                onChange={(event) =>
                  commitCustomerState((prev) => ({
                    ...prev,
                    searchInput: event.target.value,
                  }))
                }
              />
              {customerSearchInput && (
                <button
                  type="button"
                  className="admin-clear-icon"
                  aria-label="Clear customer search"
                  onClick={handleClearCustomerSearch}
                >
                  <X size={15} />
                </button>
              )}
            </div>
            <button
              type="submit"
              className="reports-primary-button"
              disabled={customerSearchLoading}
            >
              Search Customers
            </button>
          </form>

          {customerSearchError && (
            <div className="customer-alert error admin-alert-with-action" role="alert">
              <span>{customerSearchError}</span>
              <button
                type="button"
                className="admin-retry-button"
                onClick={() => loadCustomerSearch(customerSearchInput)}
                disabled={customerSearchLoading}
              >
                Retry
              </button>
            </div>
          )}

          {customerSearchLoading ? (
            <div className="no-applications" aria-live="polite">
              Searching customers...
            </div>
          ) : customerResults.length === 0 ? (
            <div className="no-applications">
              {hasCustomerSearched
                ? "No customers matched your search criteria."
                : "Enter a customer name, email, or ID and click Search Customers to view results."}
            </div>
          ) : (
            <div className="reports-customer-grid" role="list">
              {customerResults.map((customer) => {
                const isSelected =
                  selectedCustomer?.customerId === customer.customerId;
                const matchedByEmailOnly = isCustomerEmailOnlyMatch(
                  customer,
                  appliedSearchQuery
                );
                return (
                  <button
                    key={customer.customerId}
                    type="button"
                    role="listitem"
                    aria-pressed={isSelected}
                    className={`reports-customer-chip ${isSelected ? "selected" : ""}`}
                    onClick={() => handleSelectCustomer(customer)}
                  >
                    <div className="reports-customer-chip-top">
                      <span className="reports-customer-avatar">
                        <UserRound size={16} />
                      </span>
                      <div>
                        <strong>{customer.fullName}</strong>
                        <span>
                          CUS-{customer.customerId} · {customer.accountCount} account(s)
                        </span>
                      </div>
                      <span
                        className={`customer-status ${(customer.status || "active").toLowerCase()}`}
                      >
                        {customer.status}
                      </span>
                    </div>
                    <p className="reports-customer-email">
                      {customer.email}
                      {matchedByEmailOnly && (
                        <span className="reports-subtext"> (matched by email)</span>
                      )}
                    </p>
                  </button>
                );
              })}
            </div>
          )}

          {selectedCustomer ? (
            <div className="reports-selected-customer-section">
              <div className="reports-selected-banner">
                <div>
                  <h3>
                    {selectedCustomer.fullName} (CUS-{selectedCustomer.customerId})
                  </h3>
                  <p>
                    {selectedCustomer.email} · {selectedCustomer.accountCount} account(s) ·
                    Status: {selectedCustomer.status}
                  </p>
                </div>
                <span className="panel-period">10 rows / page default</span>
              </div>

              <div className="reports-history-controls">
                <select
                  aria-label="Filter customer report by type"
                  value={historyTypeFilter}
                  onChange={handleHistoryTypeChange}
                  disabled={historyLoading}
                >
                  <option value="ALL">All Types</option>
                  <option value="DEPOSIT">Deposit</option>
                  <option value="WITHDRAWAL">Withdrawal</option>
                  <option value="TRANSFER">Transfer</option>
                </select>

                <select
                  aria-label="Filter customer report by status"
                  value={historyStatusFilter}
                  onChange={handleHistoryStatusChange}
                  disabled={historyLoading}
                >
                  <option value="ALL">All Statuses</option>
                  <option value="SUCCESS">Success</option>
                  <option value="FAILED">Failed</option>
                  <option value="REJECTED">Rejected</option>
                  <option value="PENDING">Pending</option>
                </select>

                <select
                  aria-label="Sort customer report"
                  value={historySortDir}
                  onChange={handleHistorySortChange}
                  disabled={historyLoading}
                >
                  <option value="DESC">Newest First</option>
                  <option value="ASC">Oldest First</option>
                </select>

                <select
                  aria-label="Customer report rows per page"
                  value={historyPageSize}
                  onChange={handleHistoryPageSizeChange}
                  disabled={historyLoading}
                >
                  {PAGE_SIZE_OPTIONS.map((option) => (
                    <option key={option} value={option}>
                      {option} / page
                    </option>
                  ))}
                </select>

                <form
                  className="reports-ref-search"
                  onSubmit={handleHistoryReferenceSubmit}
                >
                  <input
                    type="text"
                    aria-label="Filter by transaction reference"
                    placeholder="Reference (e.g. TXN-...)"
                    value={historyReferenceInput}
                    onChange={(event) =>
                      commitCustomerState((prev) => ({
                        ...prev,
                        historyReferenceInput: event.target.value,
                      }))
                    }
                  />
                  <button
                    type="submit"
                    className="reports-secondary-button"
                    disabled={historyLoading}
                  >
                    Filter
                  </button>
                </form>

                <button
                  type="button"
                  className="reports-secondary-button"
                  onClick={handleHistoryResetFilters}
                  disabled={historyLoading}
                >
                  Reset Filters
                </button>
              </div>

              {historyError && (
                <div className="customer-alert error admin-alert-with-action" role="alert">
                  <span>{historyError}</span>
                  <button
                    type="button"
                    className="admin-retry-button"
                    onClick={() =>
                      loadCustomerTransactions(
                        selectedCustomer.customerId,
                        historyPage
                      )
                    }
                    disabled={historyLoading}
                  >
                    Retry
                  </button>
                </div>
              )}

              {historyLoading ? (
                <div className="no-applications" aria-live="polite">
                  Loading customer transaction history...
                </div>
              ) : historyError ? null : historyRows.length === 0 ? (
                historyPagination.isOutOfRange ? (
                  <div className="no-applications admin-error-state">
                    <span>No transactions on page {historyPagination.currentPage + 1}.</span>
                    <button
                      type="button"
                      className="admin-retry-button"
                      onClick={() =>
                        loadCustomerTransactions(selectedCustomer.customerId, 0)
                      }
                    >
                      Go to page 1
                    </button>
                  </div>
                ) : (
                  <div className="no-applications">
                    No matching transactions found for this customer.
                  </div>
                )
              ) : (
                <>
                  <p className="customer-history-result-count">
                    Showing {historyPagination.startItem}–{historyPagination.endItem} of{" "}
                    {historyPagination.totalElements.toLocaleString("en-IN")} transaction(s)
                  </p>
                  <div className="reports-table-wrap">
                    <table className="reports-table">
                      <thead>
                        <tr>
                          <th>Transaction</th>
                          <th>Type</th>
                          <th>From Account</th>
                          <th>To Account</th>
                          <th className="numeric">Amount</th>
                          <th>Status</th>
                          <th>Failure / Rejection Reason</th>
                          <th>Date &amp; Time</th>
                        </tr>
                      </thead>
                      <tbody>
                        {historyRows.map((txn) => (
                          <tr key={txn.transactionId}>
                            <td>
                              <strong>{txn.transactionReference}</strong>
                              <span className="reports-subtext">TXN-{txn.transactionId}</span>
                            </td>
                            <td>{txn.transactionType}</td>
                            <td>{txn.fromAccountNumber || "—"}</td>
                            <td>{txn.toAccountNumber || "—"}</td>
                            <td className="numeric">{formatCurrency(txn.amount)}</td>
                            <td>
                              <span
                                className={`transaction-status ${(txn.status || "pending").toLowerCase()}`}
                              >
                                {txn.status}
                              </span>
                            </td>
                            <td>{txn.failureReason || "—"}</td>
                            <td>
                              {txn.createdAt
                                ? new Date(txn.createdAt).toLocaleString()
                                : "Not available"}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                  <PaginationBar
                    pageData={historyPageData}
                    pageSize={historyPageSize}
                    loading={historyLoading}
                    onPageChange={(nextPage) =>
                      loadCustomerTransactions(
                        selectedCustomer.customerId,
                        nextPage
                      )
                    }
                  />
                </>
              )}
            </div>
          ) : (
            <div className="admin-empty-state reports-select-prompt">
              <p>Select a customer above to inspect their paginated transaction history.</p>
            </div>
          )}
        </section>
      )}
    </AdminLayout>
  );
}

export default Reports;
