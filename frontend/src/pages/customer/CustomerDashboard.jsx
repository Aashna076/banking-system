import { useCallback, useEffect, useState } from "react";
import {
  Wallet,
  ArrowDownLeft,
  ArrowUpRight,
  ArrowLeftRight,
  History,
  CreditCard,
  Plus,
} from "lucide-react";
import {
  useLocation,
  useNavigate,
  useSearchParams,
} from "react-router-dom";
import CustomerLayout from "../../components/CustomerLayout";
import CustomerTransactionRow from "../../components/CustomerTransactionRow";
import {
  formatApiError,
  getCustomerDashboard,
  getCustomerApplications,
  submitAccountApplication,
  depositToAccount,
  withdrawFromAccount,
  transferToAccount,
} from "../../services/api";

function CustomerDashboard() {
  const navigate = useNavigate();
  const location = useLocation();
  const [searchParams] = useSearchParams();
  const requestedTab = searchParams.get("tab");
  const activeTab = location.pathname === "/customer/transactions"
    ? "Transactions"
    : ["My Account", "Open New Account"].includes(requestedTab)
      ? requestedTab
      : "Overview";
  const [transactionAction, setTransactionAction] = useState(() => {
    const requestedAction = searchParams.get("action");
    return ["DEPOSIT", "WITHDRAW", "TRANSFER"].includes(requestedAction)
      ? requestedAction
      : "DEPOSIT";
  });
  const [dashboard, setDashboard] = useState(null);
  const [applications, setApplications] = useState([]);
  const [applicationsError, setApplicationsError] = useState("");
  const [loading, setLoading] = useState(true);
  const [isSubmittingTransaction, setIsSubmittingTransaction] = useState(false);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [transactionIdempotencyKey, setTransactionIdempotencyKey] = useState("");

  const [accountType, setAccountType] = useState("SAVINGS");
  const [transactionForm, setTransactionForm] = useState({
    accountId: "",
    toAccountNumber: "",
    amount: "",
  });

  const applyLoadedData = useCallback((dashboardResult, applicationsResult) => {
    if (dashboardResult.status === "fulfilled") {
      setDashboard(dashboardResult.value);
    } else {
      setDashboard(null);
      setError(formatApiError(dashboardResult.reason, "/customer/dashboard"));
      if (dashboardResult.reason.status === 401) {
        navigate("/login", { replace: true });
      }
    }
    if (applicationsResult.status === "fulfilled") {
      setApplications(applicationsResult.value);
    } else {
      setApplications([]);
      setApplicationsError(
        formatApiError(applicationsResult.reason, "/customer/applications")
      );
    }
  }, [navigate]);

  const loadData = useCallback(async () => {
    setLoading(true);
    setError("");
    setApplicationsError("");
    const [dashboardResult, applicationsResult] = await Promise.allSettled([
      getCustomerDashboard(),
      getCustomerApplications(),
    ]);
    applyLoadedData(dashboardResult, applicationsResult);
    setLoading(false);
  }, [applyLoadedData]);

  useEffect(() => {
    let cancelled = false;

    Promise.allSettled([
      getCustomerDashboard(),
      getCustomerApplications(),
    ])
      .then(([dashboardResult, applicationsResult]) => {
        if (!cancelled) {
          setError("");
          setApplicationsError("");
          applyLoadedData(dashboardResult, applicationsResult);
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, [applyLoadedData]);

  const customerName = dashboard?.fullName || "Customer";
  const accounts = dashboard?.accounts || [];
  // Preserve backend created_at DESC, transaction_id DESC ordering and display only the latest transaction.
  const latestTransactions = (dashboard?.recentTransactions || []).slice(0, 1);
  const customerAccountNumbers = new Set(
    accounts.map((account) => account.accountNumber)
  );
  const totalBalance = accounts.reduce(
    (total, account) => total + Number(account.availableBalance || 0),
    0
  );

  const openTransactions = (action) => {
    navigate(`/customer/transactions?action=${action}`);
  };

  const openAllTransactions = () => {
    navigate("/customer/transaction-history");
  };

  const openDashboardTab = (tab) => {
    navigate(`/customer/dashboard?tab=${encodeURIComponent(tab)}`);
  };

  const handleAccountApplication = async (event) => {
    event.preventDefault();
    setMessage("");
    setError("");
    try {
      const application = await submitAccountApplication(accountType);
      setMessage(
        `Application ${application.applicationReference} submitted successfully.`
      );
      await loadData();
    } catch (err) {
      setError(formatApiError(err, "/customer/applications"));
      if (err.status === 401) {
        navigate("/login", { replace: true });
      }
    }
  };

  const handleTransactionSubmit = async (event) => {
    event.preventDefault();
    setMessage("");
    setError("");

    const rawAmount = String(transactionForm.amount || "").trim();
    const amount = Number(rawAmount);
    if (!transactionForm.accountId) {
      setError("Select an account.");
      return;
    }
    if (!Number.isFinite(amount) || amount <= 0) {
      setError("Enter a positive transaction amount.");
      return;
    }
    if (!/^\d{1,13}(\.\d{1,2})?$/.test(rawAmount)) {
      setError("Amount must have at most 13 integer digits and 2 decimal places.");
      return;
    }
    if (transactionAction === "TRANSFER") {
      const destinationNumber = transactionForm.toAccountNumber.trim();
      if (!destinationNumber) {
        setError("Enter the destination account number.");
        return;
      }
      const selectedAccount = accounts.find(
        (account) => String(account.accountId) === String(transactionForm.accountId)
      );
      if (selectedAccount && selectedAccount.accountNumber === destinationNumber) {
        setError("Source and destination accounts must be different.");
        return;
      }
    }

    const idempotencyKey =
      transactionIdempotencyKey || window.crypto.randomUUID();
    setTransactionIdempotencyKey(idempotencyKey);
    setIsSubmittingTransaction(true);

    try {
      let transaction;
      if (transactionAction === "DEPOSIT") {
        transaction = await depositToAccount(
          Number(transactionForm.accountId),
          idempotencyKey,
          amount
        );
      } else if (transactionAction === "WITHDRAW") {
        transaction = await withdrawFromAccount(
          Number(transactionForm.accountId),
          idempotencyKey,
          amount
        );
      } else {
        transaction = await transferToAccount(
          Number(transactionForm.accountId),
          transactionForm.toAccountNumber.trim(),
          idempotencyKey,
          amount
        );
      }
      setMessage(
        `${transactionAction.toLowerCase()} completed successfully. ` +
        `Reference: ${transaction.transactionReference}`
      );
      setTransactionForm({
        accountId: "",
        toAccountNumber: "",
        amount: "",
      });
      setTransactionIdempotencyKey("");
      await loadData();
    } catch (err) {
      setError(formatApiError(
        err,
        `/customer/transactions/${transactionAction.toLowerCase()}`
      ));
      if (err.status === 401) {
        navigate("/login", { replace: true });
      } else {
        getCustomerDashboard()
          .then((updatedDashboard) => setDashboard(updatedDashboard))
          .catch(() => {});
      }
    } finally {
      setIsSubmittingTransaction(false);
    }
  };

  const updateTransactionForm = (field, value) => {
    setTransactionForm((current) => ({ ...current, [field]: value }));
    setTransactionIdempotencyKey("");
  };

  return (
    <CustomerLayout
      activeTab={activeTab}
      customerName={customerName}
      loading={loading}
    >
        {(message || error) && (
          <div className={error ? "customer-alert error" : "customer-alert success"}>
            {error || message}
          </div>
        )}

        {!dashboard ? (
          loading ? (
          <section className="admin-panel customer-placeholder-panel">
            Loading customer information...
          </section>
          ) : (
            <section className="admin-panel customer-placeholder-panel" role="alert">
              Customer profile and account data are unavailable.
            </section>
          )
        ) : (
          <>
            {activeTab === "Overview" && (
              <>
                <section className="customer-welcome-panel">
                  <div>
                    <span>YOUR AVAILABLE BALANCE</span>
                    <h2>₹{totalBalance.toLocaleString("en-IN")}</h2>
                    <p>Your money, your control. Banking made simple.</p>
                  </div>
                  <Wallet size={42} />
                </section>

                {accounts.length === 0 ? (
                  <section className="admin-panel customer-placeholder-panel">
                    <CreditCard size={35} />
                    <h3>No bank account yet</h3>
                    <p>Submit an account application to open a banking account.</p>
                    <button type="button" onClick={() => openDashboardTab("Open New Account")}>
                      Apply for an Account
                    </button>
                  </section>
                ) : (
                  <section className="customer-account-summary">
                    {accounts.map((account) => (
                      <article className="customer-info-card" key={account.accountId}>
                        <CreditCard size={22} />
                        <span>{account.accountNumber}</span>
                        <strong>{account.accountType}</strong>
                        <strong className={`customer-active-status ${account.accountStatus.toLowerCase()}`}>
                          ₹{Number(account.availableBalance).toLocaleString("en-IN")} · {account.accountStatus}
                        </strong>
                      </article>
                    ))}
                  </section>
                )}

                <section className="customer-quick-actions">
                  <h3>Quick Actions</h3>
                  <div className="customer-action-grid">
                    <button type="button" onClick={() => openTransactions("DEPOSIT")}
                      disabled={accounts.length === 0}>
                      <ArrowDownLeft size={22} /><span>Deposit</span>
                    </button>
                    <button type="button" onClick={() => openTransactions("WITHDRAW")}
                      disabled={accounts.length === 0}>
                      <ArrowUpRight size={22} /><span>Withdraw</span>
                    </button>
                    <button type="button" onClick={() => openTransactions("TRANSFER")}
                      disabled={accounts.length === 0}>
                      <ArrowLeftRight size={22} /><span>Transfer</span>
                    </button>
                    <button type="button" onClick={() => openDashboardTab("Open New Account")}>
                      <Plus size={22} /><span>New Account</span>
                    </button>
                  </div>
                </section>

                <section className="admin-panel customer-recent-panel">
                  <div className="customer-section-heading">
                    <div><h3>Latest Transaction</h3><p>Your most recent account activity.</p></div>
                    <button type="button" onClick={openAllTransactions}>View All</button>
                  </div>
                  {loading && latestTransactions.length === 0 ? (
                    <p>Loading latest transaction...</p>
                  ) : error && latestTransactions.length === 0 ? (
                    <p className="customer-transaction-error">{error}</p>
                  ) : latestTransactions.length === 0 ? (
                    <p>No transactions yet.</p>
                  ) : (
                    <div className="customer-transaction-list">
                      {latestTransactions.map((transaction) => (
                        <CustomerTransactionRow
                          key={transaction.transactionId}
                          transaction={transaction}
                          customerAccountNumbers={customerAccountNumbers}
                        />
                      ))}
                    </div>
                  )}
                </section>
              </>
            )}

            {activeTab === "My Account" && (
              <section className="admin-panel customer-placeholder-panel">
                <CreditCard size={35} />
                <h3>My Bank Accounts</h3>
                {accounts.length === 0 ? (
                  <p>No approved bank account exists yet.</p>
                ) : (
                  accounts.map((account) => (
                    <div className="customer-account-detail" key={account.accountId}>
                      <p>Account Number: {account.accountNumber}</p>
                      <p>Account Type: {account.accountType}</p>
                      <p>Available Balance: ₹{Number(account.availableBalance).toLocaleString("en-IN")}</p>
                      <p>Account Status: {account.accountStatus}</p>
                    </div>
                  ))
                )}
              </section>
            )}

            {activeTab === "Transactions" && (
              <section className="admin-panel customer-placeholder-panel">
                <History size={35} />
                <h3>Transactions</h3>

                {accounts.length > 0 && (
                  <div className="customer-transaction-actions">
                    {["DEPOSIT", "WITHDRAW", "TRANSFER"].map((action) => (
                      <button
                        key={action}
                        type="button"
                        className={transactionAction === action ? "selected" : ""}
                        onClick={() => {
                          setTransactionAction(action);
                          setTransactionIdempotencyKey("");
                        }}
                        disabled={isSubmittingTransaction}
                      >
                        {action}
                      </button>
                    ))}
                  </div>
                )}

                {accounts.length === 0 ? (
                  <p>Apply for a bank account before creating transactions.</p>
                ) : (
                  <form className="customer-form" onSubmit={handleTransactionSubmit}>
                    <label>
                      Account
                      <select
                        value={transactionForm.accountId}
                        onChange={(event) => updateTransactionForm(
                          "accountId", event.target.value
                        )}
                        disabled={isSubmittingTransaction}
                        required
                      >
                        <option value="">Select account</option>
                        {accounts.map((account) => (
                          <option key={account.accountId} value={account.accountId}>
                            {account.accountNumber} ({account.accountStatus}) - ₹{Number(account.availableBalance).toLocaleString("en-IN")}
                          </option>
                        ))}
                      </select>
                    </label>

                    {accounts.some(
                      (account) =>
                        String(account.accountId) === String(transactionForm.accountId)
                        && account.accountStatus !== "ACTIVE"
                    ) && (
                      <p className="customer-transaction-error" role="status">
                        Selected account is not active; transactions on this account will be rejected.
                      </p>
                    )}

                    {transactionAction === "TRANSFER" && (
                      <label>
                        Destination Account Number
                        <input
                          value={transactionForm.toAccountNumber}
                          onChange={(event) => updateTransactionForm(
                            "toAccountNumber", event.target.value
                          )}
                          disabled={isSubmittingTransaction}
                          required
                        />
                      </label>
                    )}

                    <label>
                      Amount
                      <input
                        type="number"
                        min="0.01"
                        step="0.01"
                        value={transactionForm.amount}
                        onChange={(event) => updateTransactionForm(
                          "amount", event.target.value
                        )}
                        disabled={isSubmittingTransaction}
                        required
                      />
                    </label>

                    <button type="submit" disabled={isSubmittingTransaction}>
                      {transactionAction === "DEPOSIT"
                        ? "Deposit"
                        : transactionAction === "WITHDRAW"
                          ? "Withdraw"
                          : "Transfer"}
                    </button>
                  </form>
                )}

              </section>
            )}

            {activeTab === "Open New Account" && (
              <section className="admin-panel customer-placeholder-panel">
                <Plus size={35} />
                <h3>Open a New Bank Account</h3>
                {applicationsError && (
                  <p className="customer-transaction-error" role="alert">
                    Applications unavailable: {applicationsError}
                  </p>
                )}

                {applications.map((application) => (
                  <div className="customer-account-detail" key={application.applicationId}>
                    <p>
                      {application.accountType} — <strong>{application.status}</strong>
                    </p>
                    {application.applicationReference && (
                      <p>Application Reference: {application.applicationReference}</p>
                    )}
                    {application.accountNumber && (
                      <p>Account Number: {application.accountNumber}</p>
                    )}
                    {application.status === "REJECTED" && (
                      <p>Reason: {application.rejectionReason}</p>
                    )}
                  </div>
                ))}

                {!applicationsError &&
                  !applications.some((application) => application.status === "PENDING") && (
                  <form className="customer-form" onSubmit={handleAccountApplication}>
                    <label>
                      Account Type
                      <select
                        value={accountType}
                        onChange={(event) => setAccountType(event.target.value)}
                      >
                        <option value="SAVINGS">SAVINGS</option>
                        <option value="CURRENT">CURRENT</option>
                      </select>
                    </label>
                    <button type="submit">Submit Application</button>
                  </form>
                )}
              </section>
            )}
          </>
        )}

    </CustomerLayout>
  );
}

export default CustomerDashboard;
