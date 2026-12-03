import { useEffect, useState } from "react";
import { Users, Search, UserRound, Mail, Phone, Wallet } from "lucide-react";
import { getAdminCustomers } from "../../services/api";

function Customers() {
  const [search, setSearch] = useState("");
  const [statusFilter, setStatusFilter] = useState("ALL");
  const [customers, setCustomers] = useState([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState("");

  useEffect(() => {
    getAdminCustomers()
      .then(setCustomers)
      .catch((err) => setError(
        `${err.message} Endpoint: ${err.path || "/admin/customers"}`
      ))
      .finally(() => setLoading(false));
  }, []);

  const activeCount = customers.filter((customer) => customer.status === "ACTIVE").length;
  const inactiveCount = customers.filter((customer) => customer.status !== "ACTIVE").length;
  const filteredCustomers = customers.filter((customer) => {
    const matchesSearch = `${customer.fullName} ${customer.email} ${customer.customerId}`
      .toLowerCase().includes(search.toLowerCase());
    const matchesStatus = statusFilter === "ALL" || customer.status === statusFilter;
    return matchesSearch && matchesStatus;
  });
  const displayValue = (value) => (
    loading ? "Loading..." : error ? "Unavailable" : value
  );

  return (
    <div className="customers-page">
      <header className="customers-page-header"><div><h1>Customer Management</h1><p>View registered banking customers.</p></div><div className="customers-header-icon"><Users size={25} /></div></header>
      {error && <div className="customer-alert error">{error}</div>}
      <section className="customer-stats">
        <div className="customer-stat-card"><Users size={23} /><div><span>Total Customers</span><strong>{displayValue(customers.length)}</strong></div></div>
        <div className="customer-stat-card"><UserRound size={23} /><div><span>Active Customers</span><strong>{displayValue(activeCount)}</strong></div></div>
        <div className="customer-stat-card"><Wallet size={23} /><div><span>Inactive Customers</span><strong>{displayValue(inactiveCount)}</strong></div></div>
      </section>
      <section className="admin-panel customers-table-panel">
        <div className="customers-toolbar"><div><h3>Registered Customers</h3><p>Customer information and account status.</p></div><div className="customer-search"><Search size={18} /><input type="text" placeholder="Search name, email or customer ID..." value={search} onChange={(event) => setSearch(event.target.value)} /></div></div>
        <div className="customer-filter">
          {["ALL", "ACTIVE", "INACTIVE"].map((status) => (
            <button key={status} className={statusFilter === status ? "selected" : ""} onClick={() => setStatusFilter(status)}>{status === "ALL" ? "All Customers" : status}</button>
          ))}
        </div>
        {loading ? <div className="no-applications">Loading customers...</div> : error ? (
          <div className="no-applications" role="alert">Customer records are unavailable.</div>
        ) : (
          <div className="customers-list">
            {filteredCustomers.map((customer) => (
              <article className="customer-card" key={customer.customerId}>
                <div className="customer-main-info"><div className="customer-avatar"><UserRound size={22} /></div><div className="customer-name"><h4>{customer.fullName}</h4><span>CUS-{customer.customerId}</span></div><span className={`customer-status ${customer.status.toLowerCase()}`}>{customer.status}</span></div>
                <div className="customer-details"><div><Mail size={16} />{customer.email}</div><div><Phone size={16} />{customer.phone}</div><div><Wallet size={16} />{customer.accountCount} Account(s)</div><div>Joined: {customer.createdAt ? new Date(customer.createdAt).toLocaleDateString() : "Not available"}</div></div>
              </article>
            ))}
            {filteredCustomers.length === 0 && <div className="no-applications">No customers found.</div>}
          </div>
        )}
      </section>
    </div>
  );
}

export default Customers;
