import {
  ArrowLeftRight,
  BarChart3,
  ClipboardCheck,
  Landmark,
  LayoutDashboard,
  LogOut,
  Users,
  Wallet,
} from "lucide-react";
import { useNavigate } from "react-router-dom";
import { logoutUser } from "../services/api";

const ADMIN_MENU_ITEMS = [
  { label: "Overview", icon: LayoutDashboard, path: "/admin/dashboard" },
  { label: "Customers", icon: Users, path: "/admin/customers" },
  { label: "Account Approvals", icon: ClipboardCheck, path: "/admin/approvals" },
  { label: "All Accounts", icon: Wallet, path: "/admin/accounts" },
  { label: "Transactions", icon: ArrowLeftRight, path: "/admin/transactions" },
  { label: "Reports", icon: BarChart3, path: "/admin/reports" },
];

function AdminLayout({
  activePath,
  title,
  subtitle,
  headerActions = null,
  children,
}) {
  const navigate = useNavigate();
  const adminEmail = localStorage.getItem("email") || "Admin";
  const adminInitial = adminEmail.charAt(0).toUpperCase();

  const handleLogout = () => {
    logoutUser();
    navigate("/login", { replace: true });
  };

  return (
    <div className="admin-layout">
      <aside className="admin-sidebar">
        <div className="admin-brand">
          <div className="admin-brand-icon">
            <Landmark size={25} />
          </div>
          <div>
            <h2>Banking System</h2>
            <span>ADMIN PORTAL</span>
          </div>
        </div>
        <p className="sidebar-heading">MAIN MENU</p>
        <nav className="admin-nav">
          {ADMIN_MENU_ITEMS.map((item) => {
            const Icon = item.icon;
            return (
              <button
                key={item.label}
                className={`admin-nav-item ${
                  activePath === item.path ? "active" : ""
                }`}
                type="button"
                onClick={() => navigate(item.path)}
              >
                <Icon size={19} />
                <span>{item.label}</span>
              </button>
            );
          })}
        </nav>
        <div className="sidebar-bottom">
          <div className="admin-profile">
            <div className="admin-avatar">{adminInitial}</div>
            <div>
              <strong>{adminEmail}</strong>
              <span>System Admin</span>
            </div>
          </div>
          <button
            type="button"
            className="admin-logout"
            onClick={handleLogout}
          >
            <LogOut size={18} />
            Logout
          </button>
        </div>
      </aside>

      <main className="admin-main">
        <header className="admin-topbar">
          <div>
            <h1>{title}</h1>
            <p>{subtitle}</p>
          </div>
          <div className="admin-top-actions">
            {headerActions}
            <div className="topbar-avatar">{adminInitial}</div>
          </div>
        </header>

        {children}

        <footer className="admin-footer">
          Banking System Admin Portal · Secure Banking Management
        </footer>
      </main>
    </div>
  );
}

export default AdminLayout;
