import { useEffect, useState } from "react";
import { Wallet, Search, UserRound, CreditCard, CircleDollarSign } from "lucide-react";
import { getAdminAccounts } from "../../services/api";

function AllAccounts() {
  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState("ALL");
  const [accounts, setAccounts] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    getAdminAccounts()
      .then(setAccounts)
      .catch((err) => setError(
        `${err.message} Endpoint: ${err.path || "/admin/accounts"}`
      ))
      .finally(() => setLoading(false));
  }, []);

  const activeCount = accounts.filter((account) => account.status === "ACTIVE").length;
  const inactiveCount = accounts.filter((account) => account.status !== "ACTIVE").length;
  const totalBalance = accounts.reduce((total, account) => total + Number(account.balance || 0), 0);
  const filteredAccounts = accounts.filter((account) => {
    const matchesSearch = `${account.accountNumber} ${account.customerName} ${account.accountId}`
      .toLowerCase().includes(search.toLowerCase());
    const matchesStatus = statusFilter === "ALL" || account.status === statusFilter;
    return matchesSearch && matchesStatus;
  });
  const displayValue = (value) => (
    loading ? "Loading..." : error ? "Unavailable" : value
  );

  return (
    <div className="accounts-page">
      <header className="accounts-page-header"><div><h1>All Bank Accounts</h1><p>Monitor customer bank accounts.</p></div><div className="accounts-header-icon"><Wallet size={25} /></div></header>
      {error && <div className="customer-alert error">{error}</div>}
      <section className="accounts-stats">
        <div className="account-stat-card"><Wallet size={23} /><div><span>Total Accounts</span><strong>{displayValue(accounts.length)}</strong></div></div>
        <div className="account-stat-card"><CircleDollarSign size={23} /><div><span>Total Account Balance</span><strong>{displayValue(`₹${totalBalance.toLocaleString("en-IN")}`)}</strong></div></div>
        <div className="account-stat-card"><CreditCard size={23} /><div><span>Active Accounts</span><strong>{displayValue(activeCount)}</strong></div></div>
        <div className="account-stat-card"><Wallet size={23} /><div><span>Inactive Accounts</span><strong>{displayValue(inactiveCount)}</strong></div></div>
      </section>
      <section className="admin-panel accounts-table-panel">
        <div className="accounts-toolbar"><div><h3>Account Directory</h3><p>View account details, balances and statuses.</p></div><div className="account-search"><Search size={18} /><input placeholder="Search account or customer..." value={search} onChange={(event) => setSearch(event.target.value)} /></div></div>
        <div className="account-filter">{["ALL", "ACTIVE", "INACTIVE"].map((status) => <button key={status} className={statusFilter === status ? "selected" : ""} onClick={() => setStatusFilter(status)} type="button">{status === "ALL" ? "All Accounts" : status}</button>)}</div>
        {loading ? <div className="no-applications">Loading accounts...</div> : error ? (
          <div className="no-applications" role="alert">Account records are unavailable.</div>
        ) : (
          <div className="accounts-list">
            {filteredAccounts.map((account) => (
              <article className="account-card" key={account.accountId}>
                <div className="account-card-top"><div className="account-avatar"><Wallet size={22} /></div><div className="account-main-details"><h4>{account.customerName}</h4><span>ACC-{account.accountId}</span></div><span className={`account-status ${account.status.toLowerCase()}`}>{account.status}</span></div>
                <div className="account-details-grid"><div><CreditCard size={16} />Account No: {account.accountNumber}</div><div><UserRound size={16} />{account.accountType} Account</div><div><CircleDollarSign size={16} />Balance: ₹{Number(account.balance).toLocaleString("en-IN")}</div><div>Opened: {account.createdAt ? new Date(account.createdAt).toLocaleDateString() : "Not available"}</div></div>
              </article>
            ))}
            {filteredAccounts.length === 0 && <div className="no-applications">No matching accounts found.</div>}
          </div>
        )}
      </section>
    </div>
  );
}

export default AllAccounts;
