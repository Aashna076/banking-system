
import { useEffect } from "react";
import {
  BrowserRouter,
  Routes,
  Route,
  Navigate,
  useNavigate,
} from "react-router-dom";

import Login from "./pages/auth/Login";
import Signup from "./pages/auth/Signup";

import AdminDashboard from "./pages/admin/AdminDashboard";
import AccountApprovals from "./pages/admin/AccountApprovals";
import Customers from "./pages/admin/Customers";
import AllAccounts from "./pages/admin/AllAccounts";
import Transactions from "./pages/admin/Transactions";
import Performance from "./pages/admin/Performance";

import CustomerDashboard from "./pages/customer/CustomerDashboard";
import CustomerTransactionHistory from "./pages/customer/CustomerTransactionHistory";
import ProtectedRoute from "./components/ProtectedRoute";

import "./App.css";

function SessionExpiryRedirect() {
  const navigate = useNavigate();

  useEffect(() => {
    const handleSessionExpired = () => {
      navigate("/login", { replace: true });
    };

    window.addEventListener("banking:session-expired", handleSessionExpired);
    return () => {
      window.removeEventListener(
        "banking:session-expired",
        handleSessionExpired
      );
    };
  }, [navigate]);

  return null;
}

function App() {
  return (
    <BrowserRouter>
      <SessionExpiryRedirect />
      <Routes>
        <Route path="/" element={<Navigate to="/login" replace />} />

        <Route path="/login" element={<Login />} />
        <Route path="/signup" element={<Signup />} />

        {/* Admin Routes */}
        <Route path="/admin/dashboard" element={<ProtectedRoute requiredRole="ADMIN"><AdminDashboard /></ProtectedRoute>} />
        <Route path="/admin/approvals" element={<ProtectedRoute requiredRole="ADMIN"><AccountApprovals /></ProtectedRoute>} />
        <Route path="/admin/customers" element={<ProtectedRoute requiredRole="ADMIN"><Customers /></ProtectedRoute>} />
        <Route path="/admin/accounts" element={<ProtectedRoute requiredRole="ADMIN"><AllAccounts /></ProtectedRoute>} />
        <Route path="/admin/transactions" element={<ProtectedRoute requiredRole="ADMIN"><Transactions /></ProtectedRoute>} />
        <Route path="/admin/performance" element={<ProtectedRoute requiredRole="ADMIN"><Performance /></ProtectedRoute>} />

        {/* Customer Routes */}
        <Route path="/customer/dashboard" element={<ProtectedRoute requiredRole="CUSTOMER"><CustomerDashboard key="customer-dashboard" /></ProtectedRoute>} />
        <Route path="/customer/transactions" element={<ProtectedRoute requiredRole="CUSTOMER"><CustomerDashboard key="customer-transactions" /></ProtectedRoute>} />
        <Route path="/customer/transaction-history" element={<ProtectedRoute requiredRole="CUSTOMER"><CustomerTransactionHistory /></ProtectedRoute>} />

        <Route path="*" element={<Navigate to="/login" replace />} />
      </Routes>
    </BrowserRouter>
  );
}

export default App;
