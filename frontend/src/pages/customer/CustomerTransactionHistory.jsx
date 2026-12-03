import { useEffect, useState } from "react";
import { History, Search, X } from "lucide-react";
import { useNavigate } from "react-router-dom";
import CustomerLayout from "../../components/CustomerLayout";
import CustomerTransactionRow from "../../components/CustomerTransactionRow";
import {
  getCustomerDashboard,
  getCustomerTransactions,
} from "../../services/api";

const PAGE_SIZE = 20;
const TRANSACTION_REFERENCE_PATTERN = /^[A-Za-z0-9-]{1,50}$/;

const DEFAULT_FILTERS = {
  type: "ALL",
  status: "ALL",
  reference: "",
};

function CustomerTransactionHistory() {
  const navigate = useNavigate();
  const [dashboard, setDashboard] = useState(null);
  const [transactionPage, setTransactionPage] = useState(null);
  const [dashboardError, setDashboardError] = useState("");
  const [filters, setFilters] = useState(DEFAULT_FILTERS);
  const [referenceSearch, setReferenceSearch] = useState("");
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  const loadPage = async (page, activeFilters = filters) => {
    setLoading(true);
    setError("");
    try {
      const historyPage = await getCustomerTransactions(
        page, PAGE_SIZE, activeFilters
      );
      setTransactionPage(historyPage);
      if (activeFilters.reference && historyPage.content.length === 0) {
        setError("No transaction found for this reference.");
      }
    } catch (requestError) {
      setError(
        `${requestError.message} Endpoint: ${
          requestError.path || "/customer/transactions"
        }`
      );
      if (requestError.status === 401) {
        navigate("/login", { replace: true });
      }
    } finally {
      setLoading(false);
    }
  };

  useEffect(() => {
    const loadHistoryPage = async () => {
      setLoading(true);
      setError("");
      try {
        const [dashboardResult, historyResult] = await Promise.allSettled([
          getCustomerDashboard(),
          getCustomerTransactions(0, PAGE_SIZE, DEFAULT_FILTERS),
        ]);
        if (dashboardResult.status === "fulfilled") {
          setDashboard(dashboardResult.value);
          setDashboardError("");
        } else {
          setDashboard(null);
          setDashboardError(
            `${dashboardResult.reason.message} Endpoint: ${
              dashboardResult.reason.path || "/customer/dashboard"
            }`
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
            `${historyResult.reason.message} Endpoint: ${
              historyResult.reason.path || "/customer/transactions"
            }`
          );
        }
        if (
          historyResult.status === "rejected"
          && historyResult.reason.status === 401
        ) {
          navigate("/login", { replace: true });
        }
      } finally {
        setLoading(false);
      }
    };

    loadHistoryPage();
  }, [navigate]);

  const accounts = dashboard?.accounts || [];
  const customerAccountNumbers = new Set(
    accounts.map((account) => account.accountNumber)
  );

  const updateFilter = (key, value) => {
    const nextFilters = { ...filters, [key]: value };
    setFilters(nextFilters);
    void loadPage(0, nextFilters);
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
    void loadPage(0, nextFilters);
  };

  const clearFilters = () => {
    setFilters(DEFAULT_FILTERS);
    setReferenceSearch("");
    void loadPage(0, DEFAULT_FILTERS);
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
              {transactionPage.totalElements} transaction(s)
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
        ) : (
          <p>No transactions match your filters.</p>
        )}

        {transactionPage?.totalPages > 1 && !error && (
          <div className="customer-history-pagination">
            <button
              type="button"
              onClick={() => loadPage(transactionPage.number - 1)}
              disabled={loading || transactionPage.first}
            >
              Previous
            </button>
            <span>
              Page {transactionPage.number + 1} of {transactionPage.totalPages}
            </span>
            <button
              type="button"
              onClick={() => loadPage(transactionPage.number + 1)}
              disabled={loading || transactionPage.last}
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
