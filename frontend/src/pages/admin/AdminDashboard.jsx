import { useEffect, useState } from "react";
import {
  ArrowLeftRight,
  BarChart3,
  Bell,
  CheckCircle,
  ClipboardCheck,
  Clock,
  Landmark,
  LayoutDashboard,
  LogOut,
  Search,
  Users,
  Wallet,
  XCircle,
} from "lucide-react";
import { useNavigate } from "react-router-dom";
import {
  formatApiError,
  getAdminDashboard,
  getPendingApplications,
  logoutUser,
} from "../../services/api";

function AdminDashboard() {
  const navigate = useNavigate();
  const [dashboard, setDashboard] = useState(null);
  const [applications, setApplications] = useState([]);
  const [dashboardLoading, setDashboardLoading] = useState(true);
  const [applicationsLoading, setApplicationsLoading] = useState(true);
  const [dashboardError, setDashboardError] = useState("");
  const [applicationsError, setApplicationsError] = useState("");

  const loadSection = (
    request,
    setData,
    setError,
    setLoading,
    path,
    isCancelled = () => false
  ) => {
    setLoading(true);
    setError("");
    request()
      .then((data) => {
        if (!isCancelled()) {
          setData(data);
          setError("");
        }
      })
      .catch((error) => {
        if (!isCancelled()) {
          setData(null);
          setError(formatApiError(error, path));
          if (error?.status === 401) {
            logoutUser();
            navigate("/login", { replace: true });
          }
        }
      })
      .finally(() => {
        if (!isCancelled()) {
          setLoading(false);
        }
      });
  };

  useEffect(() => {
    let cancelled = false;
    const isCancelled = () => cancelled;

    loadSection(
      getAdminDashboard,
      setDashboard,
      setDashboardError,
      setDashboardLoading,
      "/admin/dashboard",
      isCancelled
    );
    loadSection(
      getPendingApplications,
      setApplications,
      setApplicationsError,
      setApplicationsLoading,
      "/admin/applications/pending",
      isCancelled
    );

    return () => {
      cancelled = true;
    };
    // Initial dashboard fetch on mount; retry controls call loadSection explicitly.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [navigate]);

  const handleLogout = () => {
    logoutUser();
    navigate("/login", { replace: true });
  };

  const dashboardValue = (value) => (
    dashboardLoading ? "Loading..." : dashboardError ? "Unavailable" : value ?? "—"
  );
  const adminEmail = localStorage.getItem("email") || "Admin";
  const adminInitial = adminEmail.charAt(0).toUpperCase();
  const stats = [
    { title: "Total Customers", value: dashboardValue(dashboard?.totalCustomers), icon: Users, note: "Registered customers" },
    { title: "Total Accounts", value: dashboardValue(dashboard?.totalAccounts), icon: Wallet, note: "All bank accounts" },
    { title: "Total Transactions", value: dashboardValue(dashboard?.totalTransactions), icon: ArrowLeftRight, note: "Processed transactions" },
    { title: "Pending Applications", value: dashboardValue(dashboard?.pendingApplications), icon: ClipboardCheck, note: "Awaiting approval" },
  ];
  const menuItems = [
    { label: "Overview", icon: LayoutDashboard, path: "/admin/dashboard" },
    { label: "Customers", icon: Users, path: "/admin/customers" },
    { label: "Account Approvals", icon: ClipboardCheck, path: "/admin/approvals" },
    { label: "All Accounts", icon: Wallet, path: "/admin/accounts" },
    { label: "Transactions", icon: ArrowLeftRight, path: "/admin/transactions" },
    { label: "Reports", icon: BarChart3, path: "/admin/reports" },
  ];

  return (
    <div className="admin-layout">
      <aside className="admin-sidebar">
        <div className="admin-brand">
          <div className="admin-brand-icon"><Landmark size={25} /></div>
          <div><h2>Banking System</h2><span>ADMIN PORTAL</span></div>
        </div>
        <p className="sidebar-heading">MAIN MENU</p>
        <nav className="admin-nav">
          {menuItems.map((item, index) => {
            const Icon = item.icon;
            return (
              <button
                key={item.label}
                className={`admin-nav-item ${index === 0 ? "active" : ""}`}
                type="button"
                onClick={() => navigate(item.path)}
              >
                <Icon size={19} /><span>{item.label}</span>
              </button>
            );
          })}
        </nav>
        <div className="sidebar-bottom">
          <div className="admin-profile">
            <div className="admin-avatar">{adminInitial}</div>
            <div><strong>{adminEmail}</strong><span>System Admin</span></div>
          </div>
          <button type="button" className="admin-logout" onClick={handleLogout}>
            <LogOut size={18} />Logout
          </button>
        </div>
      </aside>

      <main className="admin-main">
        <header className="admin-topbar">
          <div>
            <h1>Dashboard Overview</h1>
            <p>
              {dashboardLoading
                ? "Loading dashboard statistics..."
                : "Overview statistics and pending customer account applications."}
            </p>
          </div>
          <div className="admin-top-actions">
            <button className="admin-icon-button" type="button" aria-label="Search">
              <Search size={19} />
            </button>
            <button className="admin-icon-button" type="button" aria-label="Notifications">
              <Bell size={19} />
            </button>
            <div className="topbar-avatar">{adminInitial}</div>
          </div>
        </header>

        {dashboardError && (
          <div className="customer-alert error admin-alert-with-action" role="alert">
            <span>Dashboard statistics unavailable: {dashboardError}</span>
            <button
              type="button"
              className="admin-retry-button"
              onClick={() =>
                loadSection(
                  getAdminDashboard,
                  setDashboard,
                  setDashboardError,
                  setDashboardLoading,
                  "/admin/dashboard"
                )
              }
              disabled={dashboardLoading}
            >
              Retry
            </button>
          </div>
        )}
        <section className="admin-stats-grid">
          {stats.map((stat) => {
            const Icon = stat.icon;
            return (
              <article className="admin-stat-card" key={stat.title}>
                <div className="stat-card-top">
                  <span>{stat.title}</span>
                  <div className="stat-icon"><Icon size={21} /></div>
                </div>
                <h2>{stat.value}</h2>
                <p>{stat.note}</p>
              </article>
            );
          })}
        </section>

        <section className="admin-content-grid">
          <article className="admin-panel transaction-panel">
            <div className="panel-heading">
              <div><h3>Transaction Overview</h3><p>Transaction processing summary</p></div>
              <span className="panel-period">All time</span>
            </div>
            {dashboardError ? (
              <p className="customer-transaction-error" role="alert">
                Transaction status counts unavailable.
              </p>
            ) : (
              <div className="transaction-summary">
                <div className="summary-item">
                  <div className="summary-icon success"><CheckCircle size={21} /></div>
                  <div><span>Successful</span><strong>{dashboardValue(dashboard?.successfulTransactions)}</strong></div>
                </div>
                <div className="summary-item">
                  <div className="summary-icon failed"><XCircle size={21} /></div>
                  <div><span>Failed</span><strong>{dashboardValue(dashboard?.failedTransactions)}</strong></div>
                </div>
                <div className="summary-item">
                  <div className="summary-icon pending"><Clock size={21} /></div>
                  <div><span>Pending</span><strong>{dashboardValue(dashboard?.pendingTransactions)}</strong></div>
                </div>
                <div className="summary-item">
                  <div className="summary-icon failed"><XCircle size={21} /></div>
                  <div><span>Rejected</span><strong>{dashboardValue(dashboard?.rejectedTransactions)}</strong></div>
                </div>
              </div>
            )}
          </article>

          <article className="admin-panel approval-panel">
            <div className="panel-heading">
              <div><h3>Account Applications</h3><p>Review customer applications</p></div>
              <div className="approval-icon"><ClipboardCheck size={21} /></div>
            </div>
            {applicationsLoading ? (
              <p aria-live="polite">Loading applications...</p>
            ) : applicationsError ? (
              <div className="admin-error-state" role="alert">
                <p className="customer-transaction-error">
                  Applications unavailable: {applicationsError}
                </p>
                <button
                  type="button"
                  className="admin-retry-button"
                  onClick={() =>
                    loadSection(
                      getPendingApplications,
                      setApplications,
                      setApplicationsError,
                      setApplicationsLoading,
                      "/admin/applications/pending"
                    )
                  }
                  disabled={applicationsLoading}
                >
                  Retry
                </button>
              </div>
            ) : applications.length === 0 ? (
              <div className="approval-empty">
                <div className="approval-empty-icon"><ClipboardCheck size={28} /></div>
                <h4>No pending applications</h4>
              </div>
            ) : (
              <div className="applications-list">
                {applications.slice(0, 3).map((application) => (
                  <div className="application-card" key={application.applicationId}>
                    <h4>{application.customerName}</h4>
                    <p>{application.accountType} · {application.status}</p>
                  </div>
                ))}
              </div>
            )}
          </article>
        </section>

        <footer className="admin-footer">
          Banking System Admin Portal · Secure Banking Management
        </footer>
      </main>
    </div>
  );
}

export default AdminDashboard;
