import {
  ArrowLeftRight,
  CreditCard,
  History,
  Landmark,
  LogOut,
  Plus,
  Wallet,
} from "lucide-react";
import { useNavigate } from "react-router-dom";
import { logoutUser } from "../services/api";

const menuItems = [
  "Overview",
  "My Account",
  "Transactions",
  "Transaction History",
  "Open New Account",
];

function CustomerLayout({
  activeTab,
  customerName,
  loading = false,
  children,
}) {
  const navigate = useNavigate();

  const navigateToItem = (item) => {
    if (item === "Transactions") {
      navigate("/customer/transactions");
    } else if (item === "Transaction History") {
      navigate("/customer/transaction-history");
    } else if (item === "Overview") {
      navigate("/customer/dashboard");
    } else {
      navigate(`/customer/dashboard?tab=${encodeURIComponent(item)}`);
    }
  };

  const handleLogout = () => {
    logoutUser();
    navigate("/login", { replace: true });
  };

  const title = activeTab === "Overview" ? "My Dashboard" : activeTab;

  return (
    <div className="customer-dashboard-layout">
      <aside className="customer-sidebar">
        <div className="customer-brand">
          <div className="customer-brand-icon"><Landmark size={25} /></div>
          <div>
            <h2>Banking System</h2>
            <span>CUSTOMER PORTAL</span>
          </div>
        </div>

        <p className="customer-menu-heading">MAIN MENU</p>
        <nav className="customer-nav">
          {menuItems.map((item) => (
            <button
              key={item}
              type="button"
              className={`customer-nav-item ${activeTab === item ? "active" : ""}`}
              onClick={() => navigateToItem(item)}
            >
              {item === "Overview" && <Wallet size={19} />}
              {item === "My Account" && <CreditCard size={19} />}
              {item === "Transactions" && <ArrowLeftRight size={19} />}
              {item === "Transaction History" && <History size={19} />}
              {item === "Open New Account" && <Plus size={19} />}
              <span>{item}</span>
            </button>
          ))}
        </nav>

        <div className="customer-sidebar-bottom">
          <div className="customer-profile">
            <div className="customer-profile-avatar">
              {customerName.charAt(0).toUpperCase()}
            </div>
            <div>
              <strong>{customerName}</strong>
              <span>Customer</span>
            </div>
          </div>
          <button type="button" className="customer-logout" onClick={handleLogout}>
            <LogOut size={18} />
            Logout
          </button>
        </div>
      </aside>

      <main className="customer-main">
        <header className="customer-topbar">
          <div>
            <h1>{title}</h1>
            <p>{loading ? "Loading..." : `Welcome back, ${customerName}!`}</p>
          </div>
          <div className="customer-top-avatar">
            {customerName.charAt(0).toUpperCase()}
          </div>
        </header>
        {children}
        <footer className="customer-footer">
          Banking System · Secure Customer Banking Portal
        </footer>
      </main>
    </div>
  );
}

export default CustomerLayout;
