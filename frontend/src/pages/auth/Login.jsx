
import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import {
  Landmark,
  Mail,
  LockKeyhole,
  Eye,
  EyeOff,
  ArrowRight,
  ShieldCheck,
} from "lucide-react";

import { loginUser } from "../../services/api";

function Login() {
  const [showPassword, setShowPassword] = useState(false);
  const [email, setEmail] = useState("");
  const [password, setPassword] = useState("");
  const [error, setError] = useState("");
  const [loading, setLoading] = useState(false);

  const navigate = useNavigate();

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError("");

    if (!email.trim() || !password) {
      setError("Please enter your email and password.");
      return;
    }

    try {
      setLoading(true);

      const data = await loginUser(email, password);

      if (!data.token || !data.role) {
        throw new Error("Invalid response received from server.");
      }

      // Save authentication details for subsequent API requests.
      localStorage.setItem("token", data.token);
      localStorage.setItem("role", data.role);
      localStorage.setItem("email", data.email);

      if (data.customerId != null) {
        localStorage.setItem("customerId", String(data.customerId));
      } else {
        localStorage.removeItem("customerId");
      }

      if (data.role === "ADMIN") {
        navigate("/admin/dashboard", { replace: true });
      } else if (data.role === "CUSTOMER") {
        navigate("/customer/dashboard", { replace: true });
      } else {
        localStorage.clear();
        throw new Error("Unrecognized user role.");
      }
    } catch (err) {
      setError(
        err.message === "Failed to fetch"
          ? "Cannot connect to server. Please check if backend is running."
          : err.message
      );
    } finally {
      setLoading(false);
    }
  };

  return (
    <main className="login-page">
      <section className="login-brand">
        <div className="brand-logo">
          <Landmark size={32} />
        </div>

        <h1>Banking System</h1>
        <p className="brand-tagline">
          Secure banking. Smarter transactions.
        </p>

        <div className="brand-message">
          <ShieldCheck size={21} />
          <span>Secure and reliable banking experience</span>
        </div>
      </section>

      <section className="login-content">
        <div className="login-card">
          <div className="mobile-logo">
            <Landmark size={28} />
          </div>

          <h2>Sign in to your account</h2>
          <p className="login-description">
            Enter your credentials to access your banking dashboard.
          </p>

          <form onSubmit={handleSubmit}>
            <label htmlFor="email">Email Address</label>

            <div className="input-wrapper">
              <Mail size={19} />
              <input
                id="email"
                type="email"
                placeholder="Enter your email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                required
              />
            </div>

            <label htmlFor="password">Password</label>

            <div className="input-wrapper">
              <LockKeyhole size={19} />
              <input
                id="password"
                type={showPassword ? "text" : "password"}
                placeholder="Enter your password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                required
              />

              <button
                type="button"
                className="password-toggle"
                onClick={() => setShowPassword(!showPassword)}
                aria-label={showPassword ? "Hide password" : "Show password"}
              >
                {showPassword ? <EyeOff size={19} /> : <Eye size={19} />}
              </button>
            </div>

            {error && <p className="login-error">{error}</p>}

            <button
              type="submit"
              className="login-button"
              disabled={loading}
            >
              {loading ? "Signing In..." : "Sign In"}
              {!loading && <ArrowRight size={19} />}
            </button>
          </form>

          <div className="signup-prompt">
            Don't have an account?
            <Link to="/signup"> Create Account</Link>
          </div>

          <div className="security-note">
            <ShieldCheck size={16} />
            Your banking information is protected.
          </div>
        </div>
      </section>
    </main>
  );
}

export default Login;
