import { useEffect, useState } from "react";
import { ArrowLeftRight, Search, ArrowDownLeft, ArrowUpRight, Repeat, Clock, CheckCircle, XCircle, IndianRupee } from "lucide-react";
import { getAdminTransactions } from "../../services/api";

function Transactions() {
  const [search, setSearch] = useState("");
  const [typeFilter, setTypeFilter] = useState("ALL");
  const [statusFilter, setStatusFilter] = useState("ALL");
  const [transactions, setTransactions] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    getAdminTransactions()
      .then(setTransactions)
      .catch((err) => setError(
        `${err.message} Endpoint: ${err.path || "/admin/transactions"}`
      ))
      .finally(() => setLoading(false));
  }, []);

  const successCount = transactions.filter((txn) => txn.status === "SUCCESS").length;
  const failedCount = transactions.filter((txn) => txn.status === "FAILED").length;
  const pendingCount = transactions.filter((txn) => txn.status === "PENDING").length;
  const rejectedCount = transactions.filter((txn) => txn.status === "REJECTED").length;
  const totalAmount = transactions.filter((txn) => txn.status === "SUCCESS").reduce((total, txn) => total + Number(txn.amount || 0), 0);
  const filteredTransactions = transactions.filter((txn) => {
    const matchesSearch = `${txn.transactionId} ${txn.transactionReference} ${txn.customerName || ""}`.toLowerCase().includes(search.toLowerCase());
    const matchesType = typeFilter === "ALL" || txn.transactionType === typeFilter;
    const matchesStatus = statusFilter === "ALL" || txn.status === statusFilter;
    return matchesSearch && matchesType && matchesStatus;
  });
  const getTransactionIcon = (type) => type === "DEPOSIT" ? ArrowDownLeft : type === "WITHDRAWAL" ? ArrowUpRight : Repeat;

  return (
    <div className="transactions-page">
      <header className="transactions-page-header"><div><h1>Transaction Management</h1><p>Monitor and review all banking transactions.</p></div><div className="transactions-header-icon"><ArrowLeftRight size={25} /></div></header>
      {error && <div className="customer-alert error">{error}</div>}
      <section className="transaction-stats">
        <div className="transaction-stat-card"><ArrowLeftRight size={22} /><div><span>Total Transactions</span><strong>{loading ? "Loading..." : error ? "Unavailable" : transactions.length}</strong></div></div>
        <div className="transaction-stat-card"><CheckCircle size={22} /><div><span>Successful</span><strong>{loading ? "Loading..." : error ? "Unavailable" : successCount}</strong></div></div>
        <div className="transaction-stat-card"><XCircle size={22} /><div><span>Failed</span><strong>{loading ? "Loading..." : error ? "Unavailable" : failedCount}</strong></div></div>
        <div className="transaction-stat-card"><Clock size={22} /><div><span>Pending</span><strong>{loading ? "Loading..." : error ? "Unavailable" : pendingCount}</strong></div></div>
        <div className="transaction-stat-card"><XCircle size={22} /><div><span>Rejected</span><strong>{loading ? "Loading..." : error ? "Unavailable" : rejectedCount}</strong></div></div>
      </section>
      <section className="transaction-total-panel"><div className="transaction-total-icon"><IndianRupee size={23} /></div><div><span>Total Successful Transaction Amount</span><strong>{loading ? "Loading..." : error ? "Unavailable" : `₹${totalAmount.toLocaleString("en-IN")}`}</strong></div></section>
      <section className="admin-panel transactions-table-panel">
        <div className="transactions-toolbar"><div><h3>All Transactions</h3><p>Transaction history and processing status.</p></div><div className="transaction-search"><Search size={18} /><input placeholder="Search transaction or customer..." value={search} onChange={(event) => setSearch(event.target.value)} /></div></div>
        <div className="transaction-filters"><select value={typeFilter} onChange={(event) => setTypeFilter(event.target.value)}><option value="ALL">All Types</option><option value="DEPOSIT">Deposit</option><option value="WITHDRAWAL">Withdrawal</option><option value="TRANSFER">Transfer</option></select><select value={statusFilter} onChange={(event) => setStatusFilter(event.target.value)}><option value="ALL">All Statuses</option><option value="SUCCESS">Success</option><option value="FAILED">Failed</option><option value="REJECTED">Rejected</option><option value="PENDING">Pending</option></select></div>
        {loading ? <div className="no-applications">Loading transactions...</div> : error ? (
          <div className="no-applications" role="alert">Transaction records are unavailable.</div>
        ) : (
          <div className="transactions-list">
            {filteredTransactions.map((txn) => {
              const Icon = getTransactionIcon(txn.transactionType);
              return (
                <article className="transaction-card" key={txn.transactionId}>
                  <div className="transaction-card-main"><div className={`transaction-type-icon ${txn.transactionType.toLowerCase()}`}><Icon size={22} /></div><div className="transaction-main-details"><h4>{txn.customerName || "Customer"}</h4><span>TXN-{txn.transactionId}</span></div><span className={`transaction-status ${txn.status.toLowerCase()}`}>{txn.status}</span></div>
                  <div className="transaction-card-details"><div><span>Reference</span><strong>{txn.transactionReference}</strong></div><div><span>Transaction Type</span><strong>{txn.transactionType}</strong></div><div><span>Amount</span><strong>₹{Number(txn.amount).toLocaleString("en-IN")}</strong></div><div><span>Date</span><strong>{txn.createdAt ? new Date(txn.createdAt).toLocaleString() : "Not available"}</strong></div></div>
                </article>
              );
            })}
            {filteredTransactions.length === 0 && <div className="no-applications">No matching transactions found.</div>}
          </div>
        )}
      </section>
    </div>
  );
}

export default Transactions;
