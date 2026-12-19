
const API_BASE_URL =
  (import.meta.env.VITE_API_BASE_URL || "http://localhost:8080/api")
    .replace(/\/$/, "");

export class ApiError extends Error {
  constructor(message, status, path = null) {
    super(message);
    this.name = "ApiError";
    this.status = status;
    this.path = path;
  }
}

export function formatApiError(error, fallbackPath) {
  const status = error?.status ? `HTTP ${error.status}: ` : "";
  const endpoint = error?.path || fallbackPath;
  return `${status}${error?.message || "Request failed"} Endpoint: ${endpoint}`;
}

export function getRequestErrorMessage(error) {
  return error?.message === "Failed to fetch"
    ? "Cannot connect to server. Please check if backend is running."
    : error?.message || "Request failed";
}

export function logoutUser() {
  localStorage.removeItem("token");
  localStorage.removeItem("role");
  localStorage.removeItem("email");
  localStorage.removeItem("customerId");
}

/**
 * Centralized HTTP client wrapping fetch with Bearer JWT injection (excluding public
 * /auth/* endpoints), consistent error normalization, and 401 session-expiry broadcast.
 */
async function apiFetch(path, options = {}) {
  const token = localStorage.getItem("token");
  const isPublicAuthRequest = path.startsWith("/auth/");
  const headers = {
    Accept: "application/json",
    ...(options.body ? { "Content-Type": "application/json" } : {}),
    ...(options.headers || {}),
  };

  if (token && !isPublicAuthRequest) {
    headers.Authorization = `Bearer ${token}`;
  }

  const response = await fetch(`${API_BASE_URL}${path}`, {
    ...options,
    headers,
  });

  const data = await response.json().catch(() => ({}));

  if (response.status === 401) {
    logoutUser();
    window.dispatchEvent(new Event("banking:session-expired"));
  }

  if (!response.ok) {
    throw new ApiError(
      data.message ||
        data.error ||
        `The server rejected the request (HTTP ${response.status}).`,
      response.status,
      path
    );
  }

  return data;
}

export async function loginUser(email, password) {
  try {
    return await apiFetch("/auth/login", {
      method: "POST",
      body: JSON.stringify({
        email: email.trim().toLowerCase(),
        password,
      }),
    });
  } catch (error) {
    if (error instanceof ApiError && [401, 403].includes(error.status)) {
      throw new ApiError(
        "Invalid email or password.",
        error.status,
        error.path
      );
    }
    throw error;
  }
}

export async function registerUser(formData) {
  return apiFetch("/auth/register", {
    method: "POST",
    body: JSON.stringify({
      firstName: formData.firstName.trim(),
      lastName: formData.lastName.trim(),
      email: formData.email.trim().toLowerCase(),
      phone: formData.phone.trim(),
      password: formData.password,
    }),
  });
}

export function getCustomerDashboard() {
  return apiFetch("/customer/dashboard");
}

export function getCustomerApplications() {
  return apiFetch("/customer/applications");
}

export function submitAccountApplication(accountType) {
  return apiFetch("/customer/applications", {
    method: "POST",
    body: JSON.stringify({ accountType }),
  });
}

export function getCustomerTransactions(page = 0, size = 10, filters = {}) {
  const params = new URLSearchParams({ page, size });
  if (filters.type && filters.type !== "ALL") {
    params.set("type", filters.type);
  }
  if (filters.status && filters.status !== "ALL") {
    params.set("status", filters.status);
  }
  if (filters.reference?.trim()) {
    params.set("reference", filters.reference.trim());
  }
  return apiFetch(`/customer/transactions?${params.toString()}`);
}

export function depositToAccount(accountId, idempotencyKey, amount) {
  return apiFetch("/customer/transactions/deposit", {
    method: "POST",
    body: JSON.stringify({
      accountId,
      idempotencyKey,
      amount,
    }),
  });
}

export function withdrawFromAccount(accountId, idempotencyKey, amount) {
  return apiFetch("/customer/transactions/withdraw", {
    method: "POST",
    body: JSON.stringify({
      accountId,
      idempotencyKey,
      amount,
    }),
  });
}

export function transferToAccount(
  fromAccountId,
  toAccountNumber,
  idempotencyKey,
  amount
) {
  return apiFetch("/customer/transactions/transfer", {
    method: "POST",
    body: JSON.stringify({
      fromAccountId,
      toAccountNumber,
      idempotencyKey,
      amount,
    }),
  });
}

export function getAdminDashboard() {
  return apiFetch("/admin/dashboard");
}

export function getAdminCustomers() {
  return apiFetch("/admin/customers");
}

export function getAdminAccounts() {
  return apiFetch("/admin/accounts");
}

export function getAdminAccountsPaged({
  page = 0,
  size = 10,
  status = "ALL",
  search = "",
  sortBy = "createdAt",
  sortDir = "DESC",
} = {}) {
  const params = new URLSearchParams({
    page,
    size,
    sortBy,
    sortDir,
  });
  if (status && status !== "ALL") {
    params.set("status", status);
  }
  if (search?.trim()) {
    params.set("search", search.trim());
  }
  return apiFetch(`/admin/accounts/paged?${params.toString()}`);
}

export function getAdminAccountsSummary() {
  return apiFetch("/admin/accounts/summary");
}

export function freezeAccount(accountId) {
  return apiFetch(`/admin/accounts/${accountId}/freeze`, {
    method: "PATCH",
  });
}

export function unfreezeAccount(accountId) {
  return apiFetch(`/admin/accounts/${accountId}/unfreeze`, {
    method: "PATCH",
  });
}

export function getAdminTransactions() {
  return apiFetch("/admin/transactions");
}

export function getAdminTransactionsPaged({
  page = 0,
  size = 10,
  type = "ALL",
  status = "ALL",
  search = "",
  sortDir = "DESC",
} = {}) {
  const params = new URLSearchParams({
    page,
    size,
    sortDir,
  });
  if (type && type !== "ALL") {
    params.set("type", type);
  }
  if (status && status !== "ALL") {
    params.set("status", status);
  }
  if (search?.trim()) {
    params.set("search", search.trim());
  }
  return apiFetch(`/admin/transactions/paged?${params.toString()}`);
}

export function getAdminTransactionsSummary() {
  return apiFetch("/admin/transactions/summary");
}

export function getPendingApplications() {
  return apiFetch("/admin/applications/pending");
}

export function approveApplication(applicationId) {
  return apiFetch(`/admin/applications/${applicationId}/approve`, {
    method: "PATCH",
  });
}

export function rejectApplication(applicationId, reason) {
  return apiFetch(`/admin/applications/${applicationId}/reject`, {
    method: "PATCH",
    body: JSON.stringify({ reason }),
  });
}

export function getTopAccountsReport(limit = 10) {
  const params = new URLSearchParams({ limit });
  return apiFetch(`/admin/reports/top-accounts?${params.toString()}`);
}

export function getFailedTransactionsReport({ page = 0, size = 10 } = {}) {
  const params = new URLSearchParams({ page, size });
  return apiFetch(`/admin/reports/failed-transactions?${params.toString()}`);
}

export function getDailyTransactionSummaryReport({
  startDate,
  endDate,
  type = "ALL",
  page = 0,
  size = 10,
} = {}) {
  const params = new URLSearchParams({ page, size });
  if (startDate) {
    params.set("startDate", startDate);
  }
  if (endDate) {
    params.set("endDate", endDate);
  }
  if (type && type !== "ALL") {
    params.set("type", type);
  }
  return apiFetch(`/admin/reports/daily-transaction-summary?${params.toString()}`);
}

export function getAccountsAboveThresholdReport({
  minTransactions = 10,
  page = 0,
  size = 10,
} = {}) {
  const params = new URLSearchParams({ minTransactions, page, size });
  return apiFetch(`/admin/reports/accounts-above-threshold?${params.toString()}`);
}

export function searchAdminReportCustomers(query = "", limit = 20) {
  const params = new URLSearchParams({ limit });
  if (query?.trim()) {
    params.set("query", query.trim());
  }
  return apiFetch(`/admin/reports/customers/search?${params.toString()}`);
}

export function getAdminReportCustomerTransactions(
  customerId,
  {
    page = 0,
    size = 10,
    type = "ALL",
    status = "ALL",
    reference = "",
    sortDir = "DESC",
  } = {}
) {
  const params = new URLSearchParams({
    page,
    size,
    sortDir,
  });
  if (type && type !== "ALL") {
    params.set("type", type);
  }
  if (status && status !== "ALL") {
    params.set("status", status);
  }
  if (reference?.trim()) {
    params.set("reference", reference.trim());
  }
  return apiFetch(
    `/admin/reports/customers/${customerId}/transactions?${params.toString()}`
  );
}
