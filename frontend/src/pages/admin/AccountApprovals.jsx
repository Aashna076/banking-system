import { useEffect, useState } from "react";
import {
  ClipboardCheck,
  Search,
  CheckCircle,
  XCircle,
  Clock,
  UserRound,
  Mail,
  Phone,
} from "lucide-react";
import {
  formatApiError,
  getAdminDashboard,
  getPendingApplications,
  approveApplication,
  rejectApplication,
} from "../../services/api";

function AccountApprovals() {
  const [search, setSearch] = useState("");
  const [applications, setApplications] = useState([]);
  const [applicationCounts, setApplicationCounts] = useState(null);
  const [loading, setLoading] = useState(true);
  const [countsLoading, setCountsLoading] = useState(true);
  const [message, setMessage] = useState("");
  const [error, setError] = useState("");
  const [applicationsError, setApplicationsError] = useState("");
  const [countsError, setCountsError] = useState("");
  const [rejectingId, setRejectingId] = useState(null);
  const [processingId, setProcessingId] = useState(null);
  const [reason, setReason] = useState("");

  const fetchApplicationData = async () => {
    const [applicationsResult, dashboardResult] = await Promise.allSettled([
      getPendingApplications(),
      getAdminDashboard(),
    ]);
    return { applicationsResult, dashboardResult };
  };

  const applyApplicationData = ({ applicationsResult, dashboardResult }) => {
    if (applicationsResult.status === "fulfilled") {
      setApplications(applicationsResult.value);
      setApplicationsError("");
    } else {
      setApplications([]);
      setApplicationsError(
        formatApiError(applicationsResult.reason, "/admin/applications/pending")
      );
    }
    if (dashboardResult.status === "fulfilled") {
      setApplicationCounts({
        pending: dashboardResult.value.pendingApplications,
        approved: dashboardResult.value.approvedApplications,
        rejected: dashboardResult.value.rejectedApplications,
      });
      setCountsError("");
    } else {
      setApplicationCounts(null);
      setCountsError(
        formatApiError(dashboardResult.reason, "/admin/dashboard")
      );
    }
  };

  const loadApplications = async () => {
    setLoading(true);
    setCountsLoading(true);
    try {
      applyApplicationData(await fetchApplicationData());
    } finally {
      setLoading(false);
      setCountsLoading(false);
    }
  };

  useEffect(() => {
    let cancelled = false;

    fetchApplicationData()
      .then((result) => {
        if (!cancelled) {
          applyApplicationData(result);
        }
      })
      .finally(() => {
        if (!cancelled) {
          setLoading(false);
          setCountsLoading(false);
        }
      });

    return () => {
      cancelled = true;
    };
  }, []);

  const handleApprove = async (id) => {
    if (!window.confirm("Approve this account application?")) return;
    setMessage("");
    setError("");
    setProcessingId(id);
    try {
      await approveApplication(id);
      setMessage("Application approved.");
      await loadApplications();
    } catch (err) {
      setError(formatApiError(err, `/admin/applications/${id}/approve`));
    } finally {
      setProcessingId(null);
    }
  };

  const handleReject = async (id) => {
    if (!reason.trim()) {
      setError("A rejection reason is required.");
      return;
    }
    setMessage("");
    setError("");
    setProcessingId(id);
    try {
      await rejectApplication(id, reason.trim());
      setMessage("Application rejected.");
      setRejectingId(null);
      setReason("");
      await loadApplications();
    } catch (err) {
      setError(formatApiError(err, `/admin/applications/${id}/reject`));
    } finally {
      setProcessingId(null);
    }
  };

  const filteredApplications = applications.filter((application) =>
    `${application.customerName} ${application.applicationId} ${application.email}`
      .toLowerCase()
      .includes(search.toLowerCase())
  );

  return (
    <div className="approval-page">
      <header className="approval-page-header">
        <div><h1>Account Applications</h1><p>Review and manage customer account requests.</p></div>
        <div className="approval-header-icon"><ClipboardCheck size={25} /></div>
      </header>

      {message && <div className="customer-alert success">{message}</div>}
      {error && <div className="customer-alert error">{error}</div>}

      <section className="approval-stats">
        <div className="approval-stat-card"><Clock size={22} /><div><span>Pending Applications</span><strong>{countsLoading ? "Loading..." : countsError ? "Unavailable" : applicationCounts?.pending ?? "—"}</strong></div></div>
        <div className="approval-stat-card"><CheckCircle size={22} /><div><span>Approved</span><strong>{countsLoading ? "Loading..." : countsError ? "Unavailable" : applicationCounts?.approved ?? "—"}</strong></div></div>
        <div className="approval-stat-card"><XCircle size={22} /><div><span>Rejected</span><strong>{countsLoading ? "Loading..." : countsError ? "Unavailable" : applicationCounts?.rejected ?? "—"}</strong></div></div>
      </section>
      {countsError && <p className="customer-transaction-error" role="alert">Application counts unavailable: {countsError}</p>}

      <section className="admin-panel applications-table-panel">
        <div className="applications-toolbar">
          <div><h3>Customer Requests</h3><p>Review customer details before approval.</p></div>
          <div className="approval-search"><Search size={18} /><input type="text" placeholder="Search by name, email or ID..." value={search} onChange={(event) => setSearch(event.target.value)} /></div>
        </div>

        {loading ? (
          <div className="no-applications">Loading applications...</div>
        ) : applicationsError ? (
          <div className="no-applications customer-transaction-error" role="alert">
            Applications unavailable: {applicationsError}
          </div>
        ) : (
          <div className="applications-list">
            {filteredApplications.map((application) => (
              <article className="application-card" key={application.applicationId}>
                <div className="application-top">
                  <div className="applicant-avatar"><UserRound size={22} /></div>
                  <div className="applicant-details"><h4>{application.customerName}</h4><span>APP-{application.applicationId}</span></div>
                  <span className="application-status pending">{application.status}</span>
                </div>
                <div className="application-info">
                  <div><Mail size={16} />{application.email}</div>
                  <div><Phone size={16} />{application.phone}</div>
                  <div><ClipboardCheck size={16} />{application.accountType} Account</div>
                  <div><Clock size={16} />{application.createdAt ? new Date(application.createdAt).toLocaleString() : "Not available"}</div>
                </div>
                {rejectingId === application.applicationId ? (
                  <div className="customer-form">
                    <label>
                      Rejection reason
                      <input value={reason} onChange={(event) => setReason(event.target.value)} maxLength={255} />
                    </label>
                    <div className="application-actions">
                      <button type="button" className="reject-button" disabled={processingId === application.applicationId} onClick={() => handleReject(application.applicationId)}>Confirm Reject</button>
                      <button type="button" disabled={processingId === application.applicationId} onClick={() => { setRejectingId(null); setReason(""); }}>Cancel</button>
                    </div>
                  </div>
                ) : (
                  <div className="application-actions">
                    <button className="approve-button" type="button" disabled={processingId === application.applicationId} onClick={() => handleApprove(application.applicationId)}><CheckCircle size={16} />Approve</button>
                    <button className="reject-button" type="button" disabled={processingId === application.applicationId} onClick={() => setRejectingId(application.applicationId)}><XCircle size={16} />Reject</button>
                  </div>
                )}
              </article>
            ))}
            {filteredApplications.length === 0 && <div className="no-applications">No pending applications found.</div>}
          </div>
        )}
      </section>
    </div>
  );
}

export default AccountApprovals;
