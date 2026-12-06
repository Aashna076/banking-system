
import { useState } from "react";
import { Link, useNavigate } from "react-router-dom";
import {
  Landmark,
  UserRound,
  Mail,
  Phone,
  LockKeyhole,
  Eye,
  EyeOff,
  ArrowRight,
  ShieldCheck,
} from "lucide-react";

import { getRequestErrorMessage, registerUser } from "../../services/api";

function Signup() {
  const [showPassword, setShowPassword] = useState(false);
  const [formData, setFormData] = useState({
    firstName: "",
    lastName: "",
    email: "",
    phone: "",
    password: "",
    confirmPassword: "",
  });

  const [error, setError] = useState("");
  const [success, setSuccess] = useState("");
  const [loading, setLoading] = useState(false);

  const navigate = useNavigate();

  const handleChange = (e) => {
    setFormData({
      ...formData,
      [e.target.name]: e.target.value,
    });
  };

  const handleSubmit = async (e) => {
    e.preventDefault();
    setError("");
    setSuccess("");

    if (Object.values(formData).some((value) => !value.trim())) {
      setError("Please fill in all fields.");
      return;
    }

    if (formData.password.length < 8) {
      setError("Password must contain at least 8 characters.");
      return;
    }

    if (formData.password.length > 72) {
      setError("Password cannot exceed 72 characters.");
      return;
    }

    if (formData.password !== formData.confirmPassword) {
      setError("Passwords do not match.");
      return;
    }

    if (!/^[6-9][0-9]{9}$/.test(formData.phone.trim())) {
      setError("Please enter a valid 10-digit Indian mobile number.");
      return;
    }

    try {
      setLoading(true);

      await registerUser(formData);

      setSuccess("Account created successfully! Redirecting to login...");

      setTimeout(() => {
        navigate("/login", { replace: true });
      }, 1500);

    } catch (err) {
      setError(getRequestErrorMessage(err));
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
          Your financial journey starts here.
        </p>

        <div className="brand-message">
          <ShieldCheck size={21} />
          <span>Secure and reliable banking experience</span>
        </div>
      </section>

      <section className="login-content signup-content">
        <div className="login-card signup-card">
          <div className="mobile-logo">
            <Landmark size={28} />
          </div>

          <h2>Create your account</h2>
          <p className="login-description">
            Register to get started with secure digital banking.
          </p>

          <form onSubmit={handleSubmit}>
            <div className="signup-name-row">
              <div>
                <label htmlFor="firstName">First Name</label>
                <div className="input-wrapper">
                  <UserRound size={18} />
                  <input
                    id="firstName"
                    name="firstName"
                    placeholder="First name"
                    maxLength={50}
                    value={formData.firstName}
                    onChange={handleChange}
                    required
                  />
                </div>
              </div>

              <div>
                <label htmlFor="lastName">Last Name</label>
                <div className="input-wrapper">
                  <input
                    id="lastName"
                    name="lastName"
                    placeholder="Last name"
                    maxLength={50}
                    value={formData.lastName}
                    onChange={handleChange}
                    required
                  />
                </div>
              </div>
            </div>

            <label htmlFor="signupEmail">Email Address</label>
            <div className="input-wrapper">
              <Mail size={19} />
              <input
                id="signupEmail"
                type="email"
                name="email"
                placeholder="Enter your email"
                maxLength={100}
                value={formData.email}
                onChange={handleChange}
                required
              />
            </div>

            <label htmlFor="phone">Phone Number</label>
            <div className="input-wrapper">
              <Phone size={19} />
              <input
                id="phone"
                type="tel"
                name="phone"
                placeholder="Enter your phone number"
                maxLength={15}
                value={formData.phone}
                onChange={handleChange}
                required
              />
            </div>

            <label htmlFor="signupPassword">Password</label>
            <div className="input-wrapper">
              <LockKeyhole size={19} />
              <input
                id="signupPassword"
                type={showPassword ? "text" : "password"}
                name="password"
                placeholder="Minimum 8 characters"
                maxLength={72}
                value={formData.password}
                onChange={handleChange}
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

            <label htmlFor="confirmPassword">Confirm Password</label>
            <div className="input-wrapper">
              <LockKeyhole size={19} />
              <input
                id="confirmPassword"
                type="password"
                name="confirmPassword"
                placeholder="Re-enter your password"
                maxLength={72}
                value={formData.confirmPassword}
                onChange={handleChange}
                required
              />
            </div>

            {error && <p className="login-error">{error}</p>}

            {success && (
              <p style={{ color: "green" }}>{success}</p>
            )}

            <button
              type="submit"
              className="login-button"
              disabled={loading}
            >
              {loading ? "Creating Account..." : "Create Account"}
              {!loading && <ArrowRight size={19} />}
            </button>
          </form>

          <div className="signup-prompt">
            Already have an account?
            <Link to="/login"> Sign In</Link>
          </div>

          <div className="security-note">
            <ShieldCheck size={16} />
            Your information is protected.
          </div>
        </div>
      </section>
    </main>
  );
}

export default Signup;
